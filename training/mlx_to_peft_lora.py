#!/usr/bin/env python3
"""Convert an MLX LoRA adapter (adapters.safetensors) to Hugging Face PEFT format.

The resulting directory can be passed directly to llama.cpp's convert_lora_to_gguf.py.
"""
import argparse
import json
from pathlib import Path

import torch
from safetensors import safe_open
from safetensors.torch import save_file


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adapter-dir", type=Path, required=True)
    parser.add_argument("--out-peft", type=Path, required=True)
    args = parser.parse_args()

    cfg = json.loads((args.adapter_dir / "adapter_config.json").read_text(encoding="utf-8"))
    lora_cfg = cfg["lora_parameters"]
    rank = int(lora_cfg["rank"])
    scale = float(lora_cfg["scale"])
    lora_alpha = scale * rank
    if abs(lora_alpha - round(lora_alpha)) < 1e-6:
        lora_alpha = int(round(lora_alpha))

    state = {}
    target_modules = set()
    with safe_open(str(args.adapter_dir / "adapters.safetensors"), framework="pt") as f:
        for key in sorted(f.keys()):
            t = f.get_tensor(key)
            if key.endswith(".lora_a"):
                prefix = key[: -len(".lora_a")]
                out_key = f"base_model.model.{prefix}.lora_A.weight"
                state[out_key] = t.t().contiguous()
                target_modules.add(prefix.rsplit(".", 1)[-1])
            elif key.endswith(".lora_b"):
                prefix = key[: -len(".lora_b")]
                out_key = f"base_model.model.{prefix}.lora_B.weight"
                state[out_key] = t.t().contiguous()
                target_modules.add(prefix.rsplit(".", 1)[-1])
            else:
                raise KeyError(f"Unexpected MLX LoRA tensor key: {key}")

    args.out_peft.mkdir(parents=True, exist_ok=True)
    save_file(state, str(args.out_peft / "adapter_model.safetensors"), metadata={"format": "pt"})
    peft_cfg = {
        "peft_type": "LORA",
        "task_type": "CAUSAL_LM",
        "r": rank,
        "lora_alpha": lora_alpha,
        "lora_dropout": float(lora_cfg.get("dropout", 0.0)),
        "target_modules": sorted(target_modules),
        "bias": "none",
        "inference_mode": True,
        "base_model_name_or_path": cfg.get("base_model", ""),
    }
    (args.out_peft / "adapter_config.json").write_text(
        json.dumps(peft_cfg, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"Converted {len(state)} tensors (r={rank}, lora_alpha={lora_alpha}) -> {args.out_peft}")


if __name__ == "__main__":
    main()
