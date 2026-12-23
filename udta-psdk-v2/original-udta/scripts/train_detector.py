#!/usr/bin/env python3
"""Train one detector candidate on the fixed DUT Anti-UAV split."""
from __future__ import annotations

import argparse
import os
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "datasets" / "dut_anti_uav" / "prepared"
RUNS = ROOT / "results" / "detection"

os.environ.setdefault("YOLO_CONFIG_DIR", str(ROOT / "results" / "ultralytics"))
os.environ.setdefault("HF_HOME", str(ROOT / "results" / "hf_cache"))
os.environ.setdefault("TRANSFORMERS_CACHE", str(ROOT / "results" / "hf_cache" / "transformers"))


def train_yolo(name: str, epochs: int) -> None:
    from ultralytics import YOLO

    if name == "yolo11n":
        model = YOLO(str(ROOT / "yolo11n.pt"))
    elif name == "yolo26n_p2":
        model = YOLO("yolo26n-p2.yaml").load(str(ROOT / "yolo26n.pt"))
    else:
        raise ValueError(name)
    model.train(
        data=str(DATA / "dut_uav.yaml"),
        epochs=epochs,
        imgsz=640,
        batch=16,
        workers=4,
        device=0,
        seed=42,
        deterministic=True,
        patience=epochs,
        project=str(RUNS),
        name=name,
        exist_ok=True,
        plots=True,
        cache=False,
        amp=True,
    )
    model.val(
        data=str(DATA / "dut_uav.yaml"),
        split="test",
        imgsz=640,
        batch=16,
        device=0,
        project=str(RUNS),
        name=f"{name}_test",
        exist_ok=True,
        plots=True,
    )


def train_rfdetr(epochs: int) -> None:
    from rfdetr import RFDETRNano

    out = RUNS / "rfdetr_nano"
    out.mkdir(parents=True, exist_ok=True)
    model = RFDETRNano()
    model.train(
        dataset_dir=str(DATA / "coco"),
        output_dir=str(out),
        epochs=epochs,
        batch_size=4,
        grad_accum_steps=4,
        num_workers=4,
        device="cuda",
        checkpoint_interval=max(1, epochs),
        early_stopping=False,
        run_test=True,
        progress_bar=True,
        tensorboard=False,
        wandb=False,
    )


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("model", choices=["yolo11n", "yolo26n_p2", "rfdetr_nano"])
    p.add_argument("--epochs", type=int, default=10)
    args = p.parse_args()
    RUNS.mkdir(parents=True, exist_ok=True)
    if args.model.startswith("yolo"):
        train_yolo(args.model, args.epochs)
    else:
        train_rfdetr(args.epochs)


if __name__ == "__main__":
    main()
