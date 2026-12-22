#!/usr/bin/env python3
"""Dequantize a local Qwen3 Q8_0/F32 GGUF into a HuggingFace Qwen3ForCausalLM checkpoint.

Preserves all existing fine-tuned weights (e.g. emerge-planner-v9) and builds the exact
ByteLevel BPE tokenizer directly from the GGUF metadata with zero remote downloads.
"""
import argparse
import json
from pathlib import Path
import struct

import numpy as np
import torch
from safetensors.torch import save_file
from tokenizers import AddedToken, Regex, Tokenizer, decoders, models, pre_tokenizers, processors
from transformers import AutoTokenizer, Qwen3Config


def read_gguf(path: Path):
    with path.open("rb") as f:
        magic = f.read(4)
        if magic != b"GGUF":
            raise ValueError(f"Not a GGUF file: {magic!r}")
        version, n_tensors, n_kv = struct.unpack("<IQQ", f.read(20))

        def read_str():
            n = struct.unpack("<Q", f.read(8))[0]
            return f.read(n).decode("utf-8", errors="surrogateescape")

        def read_val(vt):
            if vt == 0: return struct.unpack("<B", f.read(1))[0]
            if vt == 1: return struct.unpack("<b", f.read(1))[0]
            if vt == 2: return struct.unpack("<H", f.read(2))[0]
            if vt == 3: return struct.unpack("<h", f.read(2))[0]
            if vt == 4: return struct.unpack("<I", f.read(4))[0]
            if vt == 5: return struct.unpack("<i", f.read(4))[0]
            if vt == 6: return struct.unpack("<f", f.read(4))[0]
            if vt == 7: return bool(struct.unpack("<B", f.read(1))[0])
            if vt == 8: return read_str()
            if vt == 9:
                at, al = struct.unpack("<IQ", f.read(12))
                return [read_val(at) for _ in range(al)]
            if vt == 10: return struct.unpack("<Q", f.read(8))[0]
            if vt == 11: return struct.unpack("<q", f.read(8))[0]
            if vt == 12: return struct.unpack("<d", f.read(8))[0]
            raise ValueError(f"Unsupported GGUF value type: {vt}")

        kv = {}
        for _ in range(n_kv):
            k = read_str()
            vt = struct.unpack("<I", f.read(4))[0]
            kv[k] = read_val(vt)

        tensors = []
        for _ in range(n_tensors):
            name = read_str()
            nd = struct.unpack("<I", f.read(4))[0]
            dims = struct.unpack(f"<{nd}Q", f.read(8 * nd))
            ttype = struct.unpack("<I", f.read(4))[0]
            offset = struct.unpack("<Q", f.read(8))[0]
            tensors.append((name, dims, ttype, offset))

        align = int(kv.get("general.alignment", 32))
        pos = f.tell()
        data_start = ((pos + align - 1) // align) * align
    return kv, tensors, data_start


def dequant_q8_0(raw: bytes, shape_hf: tuple[int, ...]) -> torch.Tensor:
    n_elem = int(np.prod(shape_hf))
    if n_elem % 32 != 0:
        raise ValueError(f"Q8_0 element count not divisible by 32: {shape_hf}")
    n_blocks = n_elem // 32
    expected = n_blocks * 34
    if len(raw) != expected:
        raise ValueError(f"Q8_0 byte size mismatch: got {len(raw)}, expected {expected}")
    arr = np.frombuffer(raw, dtype=np.uint8).reshape(n_blocks, 34)
    scales = arr[:, :2].copy().view(np.float16).astype(np.float32)  # (n_blocks, 1)
    quants = arr[:, 2:].view(np.int8).astype(np.float32)            # (n_blocks, 32)
    out = (quants * scales).reshape(shape_hf)
    return torch.from_numpy(out).to(torch.bfloat16)


def map_tensor_name(name: str) -> str:
    if name == "token_embd.weight":
        return "model.embed_tokens.weight"
    if name == "output_norm.weight":
        return "model.norm.weight"
    if name == "output.weight":
        return "lm_head.weight"
    if name.startswith("blk."):
        parts = name.split(".", 2)
        idx, rest = parts[1], parts[2]
        table = {
            "attn_norm.weight": "input_layernorm.weight",
            "ffn_norm.weight": "post_attention_layernorm.weight",
            "attn_q.weight": "self_attn.q_proj.weight",
            "attn_k.weight": "self_attn.k_proj.weight",
            "attn_v.weight": "self_attn.v_proj.weight",
            "attn_output.weight": "self_attn.o_proj.weight",
            "attn_q_norm.weight": "self_attn.q_norm.weight",
            "attn_k_norm.weight": "self_attn.k_norm.weight",
            "ffn_gate.weight": "mlp.gate_proj.weight",
            "ffn_up.weight": "mlp.up_proj.weight",
            "ffn_down.weight": "mlp.down_proj.weight",
        }
        if rest not in table:
            raise KeyError(f"Unknown GGUF tensor name: {name}")
        return f"model.layers.{idx}.{table[rest]}"
    raise KeyError(f"Unknown GGUF tensor name: {name}")


def build_tokenizer(kv: dict, out_dir: Path):
    tokens = kv["tokenizer.ggml.tokens"]
    merges = kv["tokenizer.ggml.merges"]
    token_types = kv["tokenizer.ggml.token_type"]
    chat_template = kv.get("tokenizer.chat_template", "")

    vocab = {tok: idx for idx, tok in enumerate(tokens)}
    merge_pairs = [tuple(m.split(" ", 1)) for m in merges]

    # Separate normal BPE vocab vs special/added control tokens (type 3=CONTROL, 4=USER_DEFINED).
    # Keep full vocab inside BPE model for exact ID mapping.
    bpe = models.BPE(vocab=vocab, merges=merge_pairs, byte_fallback=False, ignore_merges=False)
    tok = Tokenizer(bpe)
    # Standard Qwen2/Qwen3 ByteLevel pre-tokenizer regex used by llama.cpp qwen2 pre-tokenizer.
    qwen2_pattern = (
        r"(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\r\n\p{L}\p{N}]?\p{L}+|\p{N}|"
        r" ?[^\s\p{L}\p{N}]+[\r\n]*|\s*[\r\n]+|\s+(?!\S)|\s+"
    )
    tok.pre_tokenizer = pre_tokenizers.Sequence([
        pre_tokenizers.Split(pattern=Regex(qwen2_pattern), behavior="isolated", invert=False),
        pre_tokenizers.ByteLevel(add_prefix_space=False, trim_offsets=True, use_regex=False),
    ])
    tok.decoder = decoders.ByteLevel(add_prefix_space=True, trim_offsets=True, use_regex=True)
    tok.post_processor = processors.ByteLevel(add_prefix_space=True, trim_offsets=False, use_regex=True)

    added = []
    for idx, (piece, ttype) in enumerate(zip(tokens, token_types)):
        if ttype in (3, 4) and piece:
            is_special = ttype == 3
            added.append(AddedToken(piece, single_word=False, lstrip=False, rstrip=False, normalized=False, special=is_special))
    if added:
        tok.add_special_tokens(added)

    tok.save(str(out_dir / "tokenizer.json"))

    eos_id = int(kv.get("tokenizer.ggml.eos_token_id", 151645))
    pad_id = int(kv.get("tokenizer.ggml.padding_token_id", 151643))
    eos_tok = tokens[eos_id]
    pad_tok = tokens[pad_id]
    tok_cfg = {
        "add_bos_token": False,
        "add_prefix_space": False,
        "bos_token": None,
        "clean_up_tokenization_spaces": False,
        "eos_token": eos_tok,
        "pad_token": pad_tok,
        "model_max_length": int(kv.get("qwen3.context_length", 40960)),
        "tokenizer_class": "Qwen2Tokenizer",
        "chat_template": chat_template,
    }
    (out_dir / "tokenizer_config.json").write_text(json.dumps(tok_cfg, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    # Sanity load via transformers
    AutoTokenizer.from_pretrained(str(out_dir))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gguf", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    args.out.mkdir(parents=True, exist_ok=True)
    kv, tensors, data_start = read_gguf(args.gguf)
    assert kv.get("general.architecture") == "qwen3", f"Expected qwen3, got {kv.get('general.architecture')}"

    n_vocab = len(kv["tokenizer.ggml.tokens"])
    has_lm_head = any(t[0] == "output.weight" for t in tensors)
    config = Qwen3Config(
        architectures=["Qwen3ForCausalLM"],
        vocab_size=n_vocab,
        hidden_size=int(kv["qwen3.embedding_length"]),
        intermediate_size=int(kv["qwen3.feed_forward_length"]),
        num_hidden_layers=int(kv["qwen3.block_count"]),
        num_attention_heads=int(kv["qwen3.attention.head_count"]),
        num_key_value_heads=int(kv["qwen3.attention.head_count_kv"]),
        head_dim=int(kv["qwen3.attention.key_length"]),
        rms_norm_eps=float(kv["qwen3.attention.layer_norm_rms_epsilon"]),
        rope_theta=float(kv["qwen3.rope.freq_base"]),
        max_position_embeddings=int(kv["qwen3.context_length"]),
        tie_word_embeddings=not has_lm_head,
        eos_token_id=int(kv.get("tokenizer.ggml.eos_token_id", 151645)),
        pad_token_id=int(kv.get("tokenizer.ggml.padding_token_id", 151643)),
        bos_token_id=int(kv.get("tokenizer.ggml.bos_token_id", 151643)),
        torch_dtype="bfloat16",
    )
    config.save_pretrained(str(args.out))

    state_dict = {}
    with args.gguf.open("rb") as f:
        for name, dims, ttype, offset in tensors:
            hf_name = map_tensor_name(name)
            # GGUF dims are reversed relative to PyTorch row-major shape.
            shape_hf = tuple(reversed(dims))
            n_elem = int(np.prod(shape_hf))
            f.seek(data_start + offset)
            if ttype == 8:  # Q8_0
                raw = f.read((n_elem // 32) * 34)
                tensor = dequant_q8_0(raw, shape_hf)
            elif ttype == 0:  # F32
                raw = f.read(n_elem * 4)
                tensor = torch.from_numpy(np.frombuffer(raw, dtype=np.float32).copy().reshape(shape_hf)).to(torch.bfloat16)
            elif ttype == 1:  # F16
                raw = f.read(n_elem * 2)
                tensor = torch.from_numpy(np.frombuffer(raw, dtype=np.float16).copy().reshape(shape_hf)).to(torch.bfloat16)
            else:
                raise ValueError(f"Unsupported tensor type {ttype} for {name}")
            state_dict[hf_name] = tensor.contiguous()

    save_file(state_dict, str(args.out / "model.safetensors"), metadata={"format": "pt"})
    build_tokenizer(kv, args.out)
    print(f"Converted {len(state_dict)} tensors to {args.out} (tie_word_embeddings={not has_lm_head})")


if __name__ == "__main__":
    main()
