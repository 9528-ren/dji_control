#!/usr/bin/env python3
"""Clean MLX LoRA trainer for exact prompt-masked JSON skill planning (no chat-template bugs)."""
import argparse
import json
from pathlib import Path

import mlx.core as mx
import mlx.optimizers as optim
import numpy as np
from mlx_lm import load
from mlx_lm.tuner.datasets import CacheDataset
from mlx_lm.tuner.trainer import TrainingArgs, TrainingCallback, train
from mlx_lm.tuner.utils import build_schedule, linear_to_lora_layers, print_trainable_parameters
from mlx_lm.utils import save_config


class ExactPromptCompletionDataset:
    def __init__(self, path: Path, tokenizer):
        self.rows = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
        self.tokenizer = tokenizer

    def process(self, row):
        p_ids = self.tokenizer.encode(row["prompt"], add_special_tokens=False)
        c_ids = self.tokenizer.encode(row["completion"], add_special_tokens=False)
        return (p_ids + c_ids, len(p_ids))

    def __getitem__(self, idx):
        return self.rows[idx]

    def __len__(self):
        return len(self.rows)


class MemoryGuardCallback(TrainingCallback):
    def on_train_loss_report(self, train_info):
        mx.clear_cache()

    def on_val_loss_report(self, val_info):
        mx.clear_cache()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", required=True)
    parser.add_argument("--data", type=Path, required=True)
    parser.add_argument("--adapter-path", type=Path, required=True)
    parser.add_argument("--iters", type=int, default=400)
    parser.add_argument("--batch-size", type=int, default=1)
    parser.add_argument("--grad-accum", type=int, default=4)
    parser.add_argument("--lr", type=float, default=1.5e-4)
    parser.add_argument("--rank", type=int, default=16)
    parser.add_argument("--scale", type=float, default=2.0)
    parser.add_argument("--num-layers", type=int, default=28)
    parser.add_argument("--max-seq-length", type=int, default=3300)
    parser.add_argument("--steps-per-report", type=int, default=10)
    parser.add_argument("--steps-per-eval", type=int, default=50)
    parser.add_argument("--val-batches", type=int, default=16)
    parser.add_argument("--save-every", type=int, default=100)
    parser.add_argument("--grad-checkpoint", action="store_true")
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    mx.random.seed(args.seed)
    np.random.seed(args.seed)
    mx.set_cache_limit(256 * 1024 * 1024)

    model, tokenizer = load(args.model)
    train_set = ExactPromptCompletionDataset(args.data / "train.jsonl", tokenizer)
    valid_set = ExactPromptCompletionDataset(args.data / "valid.jsonl", tokenizer)

    lora_parameters = {
        "rank": args.rank,
        "dropout": 0.05,
        "scale": args.scale,
        "keys": [
            "self_attn.q_proj",
            "self_attn.k_proj",
            "self_attn.v_proj",
            "self_attn.o_proj",
            "mlp.gate_proj",
            "mlp.up_proj",
            "mlp.down_proj",
        ],
    }

    model.freeze()
    linear_to_lora_layers(model, args.num_layers, lora_parameters, use_dora=False)
    print_trainable_parameters(model)

    args.adapter_path.mkdir(parents=True, exist_ok=True)
    save_config(
        {
            "fine_tune_type": "lora",
            "num_layers": args.num_layers,
            "lora_parameters": lora_parameters,
            "base_model": args.model,
            "iters": args.iters,
            "lr": args.lr,
            "batch_size": args.batch_size,
            "grad_accumulation_steps": args.grad_accum,
            "max_seq_length": args.max_seq_length,
            "seed": args.seed,
        },
        args.adapter_path / "adapter_config.json",
    )

    warmup = min(20, max(1, args.iters // 10))
    lr_schedule = build_schedule(
        {
            "name": "cosine_decay",
            "arguments": [args.lr, args.iters, 1e-5],
            "warmup": warmup,
            "warmup_init": 1e-6,
        }
    )
    opt = optim.AdamW(learning_rate=lr_schedule, weight_decay=0.01)

    training_args = TrainingArgs(
        batch_size=args.batch_size,
        iters=args.iters,
        val_batches=args.val_batches,
        steps_per_report=args.steps_per_report,
        steps_per_eval=args.steps_per_eval,
        steps_per_save=args.save_every,
        adapter_file=args.adapter_path / "adapters.safetensors",
        max_seq_length=args.max_seq_length,
        grad_checkpoint=args.grad_checkpoint,
        grad_accumulation_steps=args.grad_accum,
    )
    train(
        model=model,
        args=training_args,
        optimizer=opt,
        train_dataset=CacheDataset(train_set),
        val_dataset=CacheDataset(valid_set),
        training_callback=MemoryGuardCallback(),
    )


if __name__ == "__main__":
    main()
