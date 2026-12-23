#!/usr/bin/env python3
"""Measure RF-DETR Nano batch-1 latency on DUT test images."""
import json
import time
from pathlib import Path

import numpy as np
import torch
from PIL import Image
from rfdetr import RFDETRNano

ROOT = Path(__file__).resolve().parents[1]
weights = ROOT / "results/detection/rfdetr_nano/checkpoint_best_ema.pth"
images = sorted((ROOT / "datasets/dut_anti_uav/prepared/coco/test").glob("*.jpg"))[:105]
model = RFDETRNano(pretrain_weights=str(weights))
samples = [Image.open(path).convert("RGB") for path in images]
for image in samples[:5]:
    model.predict(image, threshold=.25)
times = []
for image in samples[5:]:
    torch.cuda.synchronize(); start = time.perf_counter()
    model.predict(image, threshold=.25)
    torch.cuda.synchronize(); times.append((time.perf_counter()-start)*1000)
out = {"images": len(times), "median_ms": float(np.median(times)),
       "p95_ms": float(np.percentile(times, 95)), "mean_ms": float(np.mean(times)),
       "device": torch.cuda.get_device_name(0), "includes": "PIL tensor conversion + resize + network + postprocess"}
path = ROOT / "results/detection/rfdetr_latency.json"; path.write_text(json.dumps(out, indent=2))
print(json.dumps(out, indent=2))
