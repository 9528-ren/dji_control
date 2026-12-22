#!/usr/bin/env python3
"""Fuse an MLX LoRA adapter directly into the unquantized BF16 HF Qwen3 checkpoint.

Avoids double-quantization error (base BF16 + (alpha/r) * lora_b^T @ lora_a^T).
"""
import argparse
import json
from pathlib import Path
import shutil

import numpy as np
import torch
from safetensors import safe_open
from safetensors.torch import load_file, save_file


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-hf", type=Path, required=True)
    parser.add_argument("--adapter-dir", type=Path, required=True)
    parser.add_argument("--out-hf", type=Path, required=True)
    args = parser.parse_args()

    cfg = json.loads((args.adapter_dir / "adapter_config.json").read_text(encoding="utf-8"))
    lora_cfg = cfg["lora_parameters"]
    scale = float(lora_cfg["scale"])
    print(f"Fusing LoRA adapter from {args.adapter_dir} with scale={scale}")

    adapter_tensors = {}
    with safe_open(str(args.adapter_dir / "adapters.safetensors"), framework="pt") as f:
        for key in f.keys():
            adapter_tensors[key] = f.get_tensor(key)

    # Group pairs: "<prefix>.lora_a", "<prefix>.lora_b"
    pairs = {}
    for key in adapter_tensors:
        if key.endswith(".lora_a"):
            prefix = key[: -len(".lora_a")]
            pairs[prefix] = (key, prefix + ".lora_b")
    print(f"Found {len(pairs)} LoRA layer pairs")

    base_state = load_file(str(args.base_hf / "model.safetensors"), device="cpu")
    fused = 0
    for prefix, (ka, kb) in sorted(pairs.items()):
        w_key = f"{prefix}.weight"
        if w_key not in base_state:
            raise KeyError(f"Base weight not found for LoRA prefix: {w_key}")
        # MLX LoRALinear: y = x @ W^T + scale * (x @ A) @ B
        # => delta(W^T) = scale * A @ B  => delta(W) = scale * B^T @ A^T
        a = adapter_tensors[ka].to(torch.float32)  # (in, rank)
        b = adapter_tensors[kb].to(torch.float32)  # (rank, out)
        delta = scale * (b.t() @ a.t())            # (out, in)
        w = base_state[w_key]
        if tuple(delta.shape) != tuple(w.shape):
            raise ValueError(f"Shape mismatch for {w_key}: base={tuple(w.shape)} delta={tuple(delta.shape)}")
        base_state[w_key] = (w.to(torch.float32) + delta).to(w.dtype).contiguous()
        fused += 1

    args.out_hf.mkdir(parents=True, exist_ok=True)
    save_file(base_state, str(args.out_hf / "model.safetensors"), metadata={"format": "pt"})
    for fname in ("config.json", "tokenizer.json", "tokenizer_config.json", "generation_config.json"):
        src = args.base_hf / fname
        if src.is_file():
            shutil.copy2(src, args.out_hf / fname)
    print(f"Fused {fused} LoRA layers into {args.out_hf}")


if __name__ == "__main__":
    main()
