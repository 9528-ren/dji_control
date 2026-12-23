"""Measure detection recall and false alarms before an operator selects an object."""

import argparse
import csv
import importlib.util
import json
import math
from pathlib import Path
import random
import sys
from time import perf_counter
from types import SimpleNamespace

import cv2

from deployment.rc_plus2.board import field_server as current


def load_baseline(path):
    spec = importlib.util.spec_from_file_location("uav_motion_baseline", path)
    baseline = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = baseline
    spec.loader.exec_module(baseline)
    return baseline


def prepare_frame(frame, box=None):
    height, width = frame.shape[:2]
    scale = min(1280 / width, 960 / height)
    frame = cv2.resize(frame, (round(width * scale), round(height * scale)))
    return frame, None if box is None else [coord * scale for coord in box]


class Replay:
    def __init__(self, detector, baseline):
        self.detector = detector
        self.old = baseline
        self.reset()

    def reset(self):
        self.motion = self.old.UavMotionGate()
        self.old_search = self.old.UavSearch()
        self.search = current.UavSearch()
        self.index = 0

    def step(self, frame, now, cache=None):
        def detect(kind, roi=None):
            if cache is None:
                return self.detector.detect(frame, kind, roi)
            key = (kind, roi)
            if key not in cache:
                cache[key] = self.detector.detect(frame, kind, roi)
            return cache[key]

        start = perf_counter()
        full = detect(None if self.detector.person is not None else "uav")
        full_time = perf_counter() - start
        bounds = (0, 0, frame.shape[1], frame.shape[0])
        start = perf_counter()
        old_full = [item for item in full if item[0] != "uav" or item[2] >= .25]
        old_objects = old_full
        if self.index % 4 == 2:
            fraction = .65 if (self.index // 4) % 2 else .50
            old_crop = detect("uav", self.old.center_roi(bounds, fraction))
            old_objects = self.old.merge_uav_views(old_full, [item for item in old_crop if item[2] >= .25])
        old_objects = self.old_search.candidates(old_objects, now)
        old_objects = self.motion.apply(frame, old_objects, now)
        old_time = full_time + perf_counter() - start
        start = perf_counter()
        roi = (current.uav_search_roi(bounds, self.index // current.UAV_SCAN_INTERVAL)
               if self.index % current.UAV_SCAN_INTERVAL == 2 else None)
        crop = detect("uav", roi) if roi is not None else ()
        new_objects = self.search.candidates(full, now, crop, roi)
        new_time = full_time + perf_counter() - start
        self.index += 1
        return {
            "old_motion_gate": ([item for item in old_objects if item[0] == "uav"], old_time * 1000),
            "new_tiled_search": ([item for item in new_objects if item[0] == "uav"], new_time * 1000),
        }


def replay_video(args, replay):
    rows = []
    annotated = {}
    with args.labels.open(newline="") as labels:
        for row in csv.DictReader(labels):
            if row["x"]:
                index = int(row["frame"])
                annotated[index] = [float(row[k]) for k in ("x", "y", "w", "h")]
    capture = cv2.VideoCapture(str(args.video))
    try:
        fps = capture.get(cv2.CAP_PROP_FPS)
        if not capture.isOpened() or fps <= 0:
            raise ValueError(f"Unreadable video {args.video}")
        count = round(capture.get(cv2.CAP_PROP_FRAME_COUNT))
        windows = [(index / fps - 3.5, index / fps) for index in annotated]
        windows.extend(args.negative)
        frames = {
            i for start, stop in windows
            for tick in range(max(0, math.ceil(start * args.rate)), math.ceil(stop * args.rate))
            if (i := round(tick * fps / args.rate)) < count
        }
        frames.update(annotated)
        if not frames:
            raise ValueError("No truth labels or negative frames to evaluate")
        previous = None
        for index in range(max(frames) + 1):
            if not capture.grab():
                raise ValueError(f"Video ended at frame {index}")
            if index not in frames:
                continue
            ok, original = capture.retrieve()
            if not ok:
                raise ValueError(f"Cannot decode frame {index}")
            now = index / fps
            if previous is not None and now - previous > .5:
                replay.reset()
            previous = now
            frame, truth = prepare_frame(original, annotated.get(index))
            predictions = replay.step(frame, now)
            if truth is not None:
                group = "stationary_real" if index in args.stationary else "visible_other"
            elif any(start <= now < stop for start, stop in args.negative):
                group = "no_uav"
            else:
                continue
            rows.append({"frame": index, "group": group, "truth": truth, "predictions": predictions})
    finally:
        capture.release()
    return rows


def replay_stills(args, replay):
    rows = []
    rng = random.Random(args.seed)
    labels = sorted((args.dut / "labels/test").glob("*.txt"))
    # Ground truth must be fully specified because unmatched boxes count as false detections.
    small = []
    for path in labels:
        lines = path.read_text().splitlines()
        if len(lines) != 1:
            continue
        _, x, y, w, h = map(float, lines[0].split())
        if w <= .055 and h <= .09 and min(w, h) > 0.:
            small.append((path, (x, y, w, h)))
    rng.shuffle(small)
    for path, (x, y, w, h) in small[:args.still_count]:
        files = sorted((args.dut / "images/test").glob(path.stem + ".*"))
        if len(files) != 1:
            raise ValueError(f"Missing or duplicate DUT image for {path.name}")
        image = cv2.imread(str(files[0]))
        if image is None:
            raise ValueError(f"Cannot load {files[0]}")
        frame, _ = prepare_frame(image)
        height, width = frame.shape[:2]
        truth = [(x - w / 2) * width, (y - h / 2) * height, w * width, h * height]
        replay.reset()
        counts = {}
        cache = {}
        for index in range(4 * 10):
            predictions = replay.step(frame, index / args.rate, cache)
            for method, (boxes, _) in predictions.items():
                if method not in counts:
                    counts[method] = {"matched": False, "false_boxes": 0, "first_hit_seconds": None}
                entry = counts[method]
                result = match(boxes, truth)
                if result and entry["first_hit_seconds"] is None:
                    entry["first_hit_seconds"] = round(index / args.rate, 3)
                entry["matched"] |= result
                entry["false_boxes"] = max(entry["false_boxes"], len(boxes) - result)
        rows.append({"image": files[0].name, "group": "small_static_still", "truth": truth,
                     "predictions": counts})
    return rows


def match(boxes, truth):
    return truth is not None and any(current.overlap(box, truth) >= .50 for _, box, _ in boxes)


def summarize(rows):
    by_method = {}
    for row in rows:
        for method, data in row["predictions"].items():
            groups = by_method.setdefault(method, {})
            counters = groups.setdefault(row["group"], {
                "frames_or_unique_images": 0, "targets": 0, "hits": 0,
                "no_uav_frames": 0, "no_uav_frames_with_false_alarm": 0, "false_boxes": 0,
            })
            truth = row["truth"]
            if isinstance(data, dict):
                hit, false_boxes = data["matched"], data["false_boxes"]
            else:
                boxes, _ = data
                hit = match(boxes, truth)
                false_boxes = len(boxes) - hit
            counters["frames_or_unique_images"] += 1
            counters["targets"] += truth is not None
            counters["hits"] += hit
            counters["no_uav_frames"] += truth is None
            counters["no_uav_frames_with_false_alarm"] += truth is None and false_boxes > 0
            counters["false_boxes"] += false_boxes
    for groups in by_method.values():
        for group, counters in groups.items():
            hits, targets = counters["hits"], counters["targets"]
            false_alarms, empty = counters["no_uav_frames_with_false_alarm"], counters["no_uav_frames"]
            counters["recall"] = hits / targets if targets else None
            counters["negative_frame_alarm_rate"] = false_alarms / empty if empty else None
            report_count = hits + counters["false_boxes"]
            # Still replay scores one hit per image; its false-box counts are maxima
            # over the scan. Only video rows represent counts of actual outputs.
            counters["unmatched_detection_fraction"] = (
                counters["false_boxes"] / report_count if report_count and group != "small_static_still" else None)
    return by_method


def main(args):
    cv2.setNumThreads(2)
    detector = current.Detectors.__new__(current.Detectors)
    onnx = args.model.suffix == ".onnx"
    detector.options = SimpleNamespace(uav_model=args.model if onnx else None, device="cpu")
    detector.person = None
    if onnx:
        from deployment.manifold3.tensorrt_detect import OnnxCpu
        detector.uav = OnnxCpu(args.model, use_cuda=args.cuda)
        if args.coco is not None:
            detector.person = OnnxCpu(args.coco, use_cuda=args.cuda)
    else:
        import torch
        from ultralytics import YOLO
        torch.set_num_threads(args.threads)
        detector.uav = YOLO(str(args.model))
    replay = Replay(detector, load_baseline(args.baseline))
    rows = replay_stills(args, replay) if args.dut else replay_video(args, replay)
    result = {"model": str(args.model), "coco": str(args.coco) if args.coco else None,
              "use_cuda": args.cuda, "rate_hz": args.rate,
              "matching_iou": .50, "negative_windows_s": args.negative,
              "stationary_frame_ids": args.stationary,
              "source": str(args.dut or args.video), "seed": args.seed, "metrics": summarize(rows),
              "rows": rows}
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result["metrics"], indent=2), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    sources = parser.add_mutually_exclusive_group(required=True)
    sources.add_argument("--video", type=Path)
    sources.add_argument("--dut", type=Path)
    parser.add_argument("--labels", type=Path)
    parser.add_argument("--stationary", type=int, nargs="*", default=[])
    parser.add_argument("--negative", type=float, nargs=2, action="append", default=[])
    parser.add_argument("--still-count", type=int, default=30)
    parser.add_argument("--seed", type=int, default=43)
    parser.add_argument("--rate", type=int, default=12)
    parser.add_argument("--threads", type=int, default=4)
    parser.add_argument("--model", type=Path, required=True)
    parser.add_argument("--coco", type=Path)
    parser.add_argument("--cuda", action="store_true")
    parser.add_argument("--baseline", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    if args.video and args.labels is None:
        parser.error("--video requires --labels")
    if args.rate <= 0 or args.still_count <= 0 or any(start < 0 or stop <= start for start, stop in args.negative):
        parser.error("Expected positive sampling settings and nonempty negative windows")
    if args.coco and args.model.suffix != ".onnx":
        parser.error("--coco requires an exported --model")
    main(args)
