"""Run YOLO26n-P2 and one SOT tracker on recorded imagery."""
import argparse
import csv
import json
from pathlib import Path
from time import perf_counter

ROOT = Path(__file__).resolve().parent


def read_priors(path):
    if path is None:
        return {}
    from math import isfinite

    priors = {}
    with path.open(newline="") as source:
        for row in csv.DictReader(source):
            index = int(row["frame"])
            center = float(row["u"]), float(row["v"])
            if index < 0 or index in priors or not all(map(isfinite, center)):
                raise ValueError("Prior CSV requires unique nonnegative frames and finite u,v.")
            priors[index] = center
    return priors


def associate(candidates, prior, last_box, shape):
    """Bind a candidate by projected center and visual continuity."""
    import math

    if prior is None and last_box is None:
        return candidates[0][0] if len(candidates) == 1 else None
    radius = max(24, math.hypot(*shape[:2]) * 0.10)
    ranked = []
    for box, confidence in candidates:
        x, y, w, h = box
        center = x + w / 2, y + h / 2
        if prior is not None:
            distance = math.dist(center, prior)
            if distance > radius:
                continue
            cost = distance / radius
        else:
            cost = 0.0
        if last_box is not None:
            lx, ly, lw, lh = last_box
            distance = math.dist(center, (lx + lw / 2, ly + lh / 2))
            if prior is None and distance > radius:
                continue
            cost += 0.4 * min(distance / radius, 2)
            cost += 0.12 * min(abs(math.log((w*h) / (lw*lh))), 3)
        ranked.append((cost - 0.1 * confidence, box))
    ranked.sort()
    if not ranked or (len(ranked) > 1 and ranked[1][0] - ranked[0][0] < 0.10):
        return None
    return ranked[0][1]


def clip_box(box, shape):
    from math import isfinite

    if not all(map(isfinite, box)):
        return None
    x, y, w, h = box
    height, width = shape[:2]
    x0, y0 = max(0, x), max(0, y)
    x1, y1 = min(width, x + w), min(height, y + h)
    if x1 - x0 < 2 or y1 - y0 < 2:
        return None
    return [x0, y0, x1 - x0, y1 - y0]


def replay(args, tracker=None, detector=None, classes=None):
    import os
    import sys

    import cv2
    import numpy as np
    import torch

    priors = read_priors(args.prior)
    if not args.video.is_file() or not args.weights.is_file():
        raise FileNotFoundError("Check the paths to the input video and detector weights.")
    args.output.mkdir(parents=True, exist_ok=False)
    os.environ.setdefault("YOLO_CONFIG_DIR", str(args.output.resolve() / "ultralytics"))
    os.environ.setdefault("YOLO_AUTOINSTALL", "false")
    from ultralytics import YOLO

    sys.path.insert(0, str(ROOT / "scripts"))
    from model_adapter import create_tracker

    if tracker is None:
        tracker = create_tracker(args.tracker)
    if detector is None:
        detector = YOLO(str(args.weights))
    capture = cv2.VideoCapture(str(args.video))
    writer = None
    samples = []
    last_box = None
    active = False
    try:
        if not capture.isOpened():
            raise RuntimeError("Could not open input video.")
        fps = capture.get(cv2.CAP_PROP_FPS)
        if not np.isfinite(fps) or fps <= 0:
            raise RuntimeError("Input video has no valid frame rate.")
        with (args.output / "frames.csv").open("w", newline="") as log, torch.inference_mode():
            output = csv.writer(log)
            output.writerow(["frame", "video_time_s", "state", "detections", "x", "y", "w", "h",
                             "decode_ms", "detect_associate_ms", "track_ms", "pipeline_ms"])
            for index in range(args.max_frames):
                start = perf_counter()
                ok, frame = capture.read()
                decoded = perf_counter()
                if not ok:
                    break
                rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                detect_ms = track_ms = 0.0
                candidate_count = ""
                state = "SEARCH"
                if not active or index % args.interval == 0:
                    stage = perf_counter()
                    result = detector.predict(frame, device=0, imgsz=640, conf=args.conf, classes=classes, verbose=False)[0]
                    candidates = []
                    for row in result.boxes.data.cpu().tolist():
                        x1, y1, x2, y2, confidence, _ = row
                        box = clip_box([x1, y1, x2-x1, y2-y1], frame.shape)
                        if box is not None:
                            candidates.append((box, confidence))
                    candidate_count = len(candidates)
                    match = associate(candidates, priors.get(index), last_box, frame.shape)
                    detect_ms = (perf_counter() - stage) * 1000
                    state = "LOST" if active else "SEARCH"
                    active = match is not None
                    last_box = match
                    if active:
                        stage = perf_counter()
                        tracker.initialize(rgb, {"init_bbox": last_box.copy()})
                        torch.cuda.synchronize()
                        track_ms = (perf_counter() - stage) * 1000
                        state = "DETECT"
                else:
                    stage = perf_counter()
                    prediction = tracker.track(rgb)["target_bbox"]
                    last_box = clip_box(prediction, frame.shape)
                    torch.cuda.synchronize()
                    track_ms = (perf_counter() - stage) * 1000
                    active = last_box is not None
                    state = "TRACK" if active else "LOST"

                elapsed_ms = (perf_counter() - start) * 1000
                samples.append((state, elapsed_ms))
                output.writerow([index, index/fps, state, candidate_count, *(last_box or [""]*4),
                                 (decoded-start)*1000, detect_ms, track_ms, elapsed_ms])
                if writer is None:
                    writer = cv2.VideoWriter(str(args.output / "preview.mp4"),
                                             cv2.VideoWriter_fourcc(*"mp4v"), fps, frame.shape[1::-1])
                    if not writer.isOpened():
                        raise RuntimeError("OpenCV could not open the MP4 output encoder.")
                if last_box is not None:
                    x, y, w, h = map(int, last_box)
                    cv2.rectangle(frame, (x, y), (x+w, y+h), (60, 220, 120), 2)
                cv2.putText(frame, f"{args.tracker}  {state}  {elapsed_ms:.1f} ms", (12, 32),
                            cv2.FONT_HERSHEY_SIMPLEX, 0.7, (255, 230, 100), 2)
                writer.write(frame)
    finally:
        capture.release()
        if writer is not None:
            writer.release()

    if not samples:
        raise RuntimeError("No frames decoded.")
    measured = [ms for _, ms in samples[args.warmup:]]
    summary = {
        "tracker": args.tracker,
        "gpu": torch.cuda.get_device_name(),
        "torch": torch.__version__,
        "frames": len(samples),
        "detector_bound_frames": sum(state == "DETECT" for state, _ in samples),
        "tracked_frames": sum(state == "TRACK" for state, _ in samples),
        "framed_ratio": sum(state in ("DETECT", "TRACK") for state, _ in samples) / len(samples),
        "measured_frames": len(measured),
        "pipeline_p95_ms": float(np.percentile(measured, 95)) if measured else None,
        "pipeline_fps": 1000 / float(np.mean(measured)) if measured else None,
    }
    result = json.dumps(summary, indent=2)
    (args.output / "summary.json").write_text(result + "\n")
    print(result)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tracker", choices=("LETrack", "SGLATrack", "AVTrack"), default="LETrack")
    parser.add_argument("--video", type=Path, default=ROOT / "sample.mp4")
    parser.add_argument("--weights", type=Path, default=ROOT / "models/yolo26n_p2.pt")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--prior", type=Path, help="Optional projected pixel centers, CSV: frame,u,v")
    parser.add_argument("--interval", type=int, default=5)
    parser.add_argument("--max-frames", type=int, default=1000000)
    parser.add_argument("--warmup", type=int, default=2)
    parser.add_argument("--conf", type=float, default=0.25)
    args = parser.parse_args()
    if min(args.interval, args.max_frames) < 1 or args.warmup < 0 or not 0 < args.conf <= 1:
        parser.error("Check interval, max-frames, warmup and conf.")
    replay(args)
