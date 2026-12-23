#!/usr/bin/env bash
# Execute on the Manifold with its intended Python environment active.
set -eu
uname -smr
if [ -r /etc/nv_tegra_release ]; then head -n 1 /etc/nv_tegra_release; fi
df -h .
"${PYTHON:-python3}" - <<'PY'
import sys
print("Python", sys.version)
import torch
print("PyTorch", torch.__version__, "CUDA build", torch.version.cuda)
assert torch.cuda.is_available(), "A working JetPack-compatible CUDA PyTorch is required."
import torchvision
print("torchvision", torchvision.__version__)
boxes = torch.tensor([[0., 0., 10., 10.]], device="cuda")
assert torchvision.ops.nms(boxes, boxes[:, 0], 0.5).numel() == 1
print("GPU", torch.cuda.get_device_name())
import cv2
from ultralytics import __version__
print("OpenCV", cv2.__version__, "Ultralytics", __version__)
PY
