"""Fine-tune the exact deployed YOLO26n-P2 architecture on grouped public data."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_training/public_joint_20261208"))
    parser.add_argument("--epochs", type=int, default=12)
    parser.add_argument("--batch", type=int, default=8)
    parser.add_argument("--name",default="joint_yolo26n_p2")
    args = parser.parse_args()
    work = args.work
    if (work/'runs'/args.name).exists():
        raise ValueError('Run already exists; use --name with a fresh name to preserve all checkpoints')
    os.environ["YOLO_CONFIG_DIR"] = str(work / "ultralytics_config")
    os.environ["MPLCONFIGDIR"] = str(work / "mplconfig")
    os.environ["WANDB_MODE"] = "disabled"
    import torch
    from ultralytics import YOLO
    torch.set_num_threads(8)
    if not torch.cuda.is_available():
        raise RuntimeError("This run requires the verified RTX 4060 GPU; do not silently switch hardware")
    dataset = work / "dataset/data.yaml"
    initial = work / "baseline/train_init.pt"
    if not dataset.exists() or not (work / "prepared/split_audit.json").exists():
        raise ValueError("Grouped training data and audit must be prepared first")
    model = YOLO(str(initial))
    if model.names != {0: "UAV"} or model.model.stride.tolist() != [4., 8., 16., 32.]:
        raise ValueError("Expected the deployed single-class P2 architecture")
    start = time.time()
    parameters = dict(data=str(dataset), epochs=args.epochs, imgsz=640, batch=args.batch,
                      workers=4, device=0, seed=20261208, deterministic=True, patience=4,
                      project=str(work / "runs"), name=args.name, exist_ok=False,
                      optimizer="AdamW", lr0=.0003, lrf=.1, warmup_epochs=1.,
                      freeze=0, amp=True, mosaic=.5, close_mosaic=2, mixup=0.,
                      degrees=5., translate=.1, scale=.3, fliplr=.5,
                      hsv_h=.015, hsv_s=.5, hsv_v=.4, plots=False, cache=False,
                      save=True, save_period=-1)
    (work / "training_parameters.json").write_text(json.dumps(dict(
        parameters=parameters, init_sha256=hashlib.sha256(initial.read_bytes()).hexdigest(),
        manifest_sha256=hashlib.sha256((work / "prepared/trainval_manifest.jsonl").read_bytes()).hexdigest(),
        hardware=torch.cuda.get_device_name(0), torch=torch.__version__,
        scope="Only MAV-VID and Halmstad; FRED not read by trainer; baseline weights retained"), indent=2))
    model.train(**parameters)
    output = work / "runs" / args.name / "weights/best.pt"
    if not output.exists():
        raise RuntimeError("Training did not produce best.pt")
    (work / "training_complete.json").write_text(json.dumps(dict(
        best=str(output), sha256=hashlib.sha256(output.read_bytes()).hexdigest(),
        duration_s=time.time()-start, selected_by="internal validation mAP only; independent FRED remains sealed"), indent=2))
    print("TRAINING_COMPLETE", output, flush=True)


if __name__ == "__main__":
    main()
