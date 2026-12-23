"""Export the detector and both LETrack entry points for JetPack TensorRT 8."""

import argparse
from pathlib import Path
import shutil
import sys

import torch
from torch import nn


class TrackGraph(nn.Module):
    def __init__(self, network):
        super().__init__()
        self.network = network

    def forward(self, template, search, memory=None):
        has_memory = memory is not None
        if not has_memory:
            memory = template.new_empty(0)
        features, extra = self.network.backbone.forward_zx([template], search, memory)
        spatial = features[:, -256:].unsqueeze(-1).permute(0, 3, 2, 1).contiguous()
        head = self.network.forward_head(spatial)
        start = 80 if has_memory else 64
        confidence = extra["attn_s2ts"][:, :, :64, start:].mean(dim=2).mean(dim=1)
        scores = confidence * head["score_map"].reshape(1, 256)
        indices = torch.topk(scores, 16, sorted=True).indices
        candidates = features[:, start:].gather(1, indices.unsqueeze(-1).expand(-1, -1, 192))
        return head["score_map"], head["size_map"], head["offset_map"], candidates


def export_track(output, root):
    sys.path.insert(0, str(root / "third_party/LETrack"))
    from lib.config.letrack.config import cfg, update_config_from_file
    from lib.models.letrack import build_letrack

    update_config_from_file(str(root / "third_party/LETrack/experiments/letrack/baseline_WOCE.yaml"))
    model = build_letrack(cfg, training=False)
    model.load_state_dict(torch.load(root / "models/LETrack.pth.tar", map_location="cpu")["net"])
    model.eval()
    graph = TrackGraph(model)
    template, search = torch.zeros(1, 3, 128, 128), torch.zeros(1, 3, 256, 256)
    memory = torch.zeros(1, 16, 192)
    for tag, inputs, names in (
        ("cold", (template, search), ["template", "search"]),
        ("warm", (template, search, memory), ["template", "search", "memory"]),
    ):
        torch.onnx.export(
            graph, inputs, str(output / f"letrack_{tag}.onnx"),
            input_names=names, output_names=["score_map", "size_map", "offset_map", "candidates"],
            opset_version=13, do_constant_folding=True,
        )
        print(f"Exported LETrack {tag}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--uav-weights", type=Path)
    parser.add_argument("--model", choices=("uav", "letrack"), required=True)
    args = parser.parse_args()
    torch.set_num_threads(2)
    args.output.mkdir(parents=True, exist_ok=True)
    if args.model == "letrack":
        export_track(args.output, Path(__file__).resolve().parents[3])
        return

    if args.uav_weights is None:
        parser.error("--uav-weights is required for --model uav")
    from ultralytics import YOLO
    copy = args.output / "uav_field.pt"
    shutil.copy2(args.uav_weights, copy)
    YOLO(str(copy)).export(format="onnx", opset=13, imgsz=640, device="cpu", simplify=False, nms=False)
    copy.unlink()


if __name__ == "__main__":
    main()
