"""Export full-frame and overlapping-tile YOLO candidates for offline comparison."""

import argparse
import json
import os
from pathlib import Path

import cv2
import torch

from evaluate_detection_replay import iou


def tiles(frame):
    height, width = frame.shape[:2]
    tile_width, tile_height = (width + 1) // 2, round(height * .60)
    for y in (0, height - tile_height):
        for x in (0, (width - tile_width) // 2, width - tile_width):
            yield x, y, frame[y:y+tile_height, x:x+tile_width]


def deduplicate(boxes):
    selected = []
    for box in sorted(boxes, key=lambda candidate: candidate[4], reverse=True):
        if all(iou(box[:4], (x1, y1, x2-x1, y2-y1)) < .45
               for x1, y1, x2, y2, _, _ in selected):
            selected.append(box)
    return selected


@torch.inference_mode()
def detect(args):
    args.out.mkdir(parents=True, exist_ok=False)
    os.environ.setdefault("YOLO_CONFIG_DIR", str(args.out.resolve() / "ultralytics"))
    os.environ.setdefault("YOLO_AUTOINSTALL", "false")
    from ultralytics import YOLO

    model = YOLO(str(args.weights))
    if model.names != {0: "UAV"}:
        raise ValueError("Expected the project's single-class UAV checkpoint")
    cap = cv2.VideoCapture(str(args.video))
    frame_count = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    fps = cap.get(cv2.CAP_PROP_FPS)
    if not cap.isOpened() or frame_count < 1 or fps < 10:
        cap.release()
        raise ValueError("Expected a readable video at 10 fps or higher")
    next_sample = 0
    try:
        with ((args.out / "full.jsonl").open("w") as full,
              (args.out / "tiles.jsonl").open("w") as tiled,
              (args.out / "combined.jsonl").open("w") as combined):
            for frame_id in range(frame_count):
                if not cap.grab():
                    raise RuntimeError(f"Decode stopped at frame {frame_id}/{frame_count}")
                if frame_id != round(next_sample * fps / 10):
                    continue
                ok, frame = cap.retrieve()
                if not ok:
                    raise RuntimeError(f"Missing sampled frame {frame_id}")
                next_sample += 1
                settings = dict(device=0, imgsz=640, conf=.1, verbose=False)
                whole = model.predict(frame, **settings)[0].boxes.data.cpu().tolist()
                patches = list(tiles(frame))
                predictions = model.predict([patch for _, _, patch in patches], **settings)
                candidates = []
                for (x, y, patch), view in zip(patches, predictions):
                    height, width = patch.shape[:2]
                    for x1, y1, x2, y2, confidence, label in view.boxes.data.cpu().tolist():
                        if x2 <= x1 or y2 <= y1:
                            continue
                        # A box clipped by an internal edge is covered by the overlapping tile.
                        if ((x and x1 < 3) or (y and y1 < 3)
                                or (x + width < frame.shape[1] and x2 > width - 3)
                                or (y + height < frame.shape[0] and y2 > height - 3)):
                            continue
                        candidates.append([x+x1, y+y1, x+x2, y+y2, confidence, label])
                for stream, boxes in ((full, whole), (tiled, deduplicate(candidates)),
                                      (combined, deduplicate(whole + candidates))):
                    stream.write(json.dumps({"frame": frame_id, "boxes": boxes})+"\n")
    finally:
        cap.release()
    print(f"Saved full-frame and tile candidates for {next_sample} video frames", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--video", type=Path, required=True)
    parser.add_argument("--weights", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    detect(parser.parse_args())
