"""Offline target-lock experiment for a stationary, initially empty M4E view."""

import argparse
from collections import deque
import csv
import json
from pathlib import Path

import cv2
import numpy as np
import torch

from deployment.manifold3.replay import clip_box
from evaluate_detection_replay import iou
from model_adapter import create_tracker


def foreground(image, background):
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    smooth = cv2.GaussianBlur(gray, (5, 5), 0)
    return cv2.absdiff(smooth, background)


def evidence(diff, box):
    x, y, right, bottom = map(int, box[:4])
    area = diff[y:bottom, x:right]
    return float(np.count_nonzero(area >= 18) / area.size) if area.size else 0.0


def validate_camera(path):
    cap = cv2.VideoCapture(str(path))
    fps = cap.get(cv2.CAP_PROP_FPS)
    if not cap.isOpened() or not np.isfinite(fps) or fps < 10:
        cap.release()
        raise ValueError("Expected a readable video at 10 fps or higher")
    return cap, fps


def reference(path):
    cap, fps = validate_camera(path)
    images = []
    try:
        for i in range(round(2*fps)):
            ok, frame = cap.read()
            if not ok:
                raise ValueError("Expected two seconds of initial empty frames")
            if i % max(1, round(fps/6)) == 0:
                images.append(cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY))
    finally:
        cap.release()
    return cv2.GaussianBlur(np.median(images, axis=0).astype(np.uint8), (5, 5), 0)


def xywh(box):
    return box[0], box[1], box[2]-box[0], box[3]-box[1]


def xyxy(box):
    return box[0], box[1], box[0]+box[2], box[1]+box[3]


class Confirmation:
    def __init__(self):
        self.box = None
        self.count = 0
        self.motion = deque(maxlen=3)

    def update(self, boxes, motion=None):
        continuous = [box for box in boxes if self.box and iou(box[:4], xywh(self.box)) >= .30]
        if continuous:
            self.box = max(continuous, key=lambda b: iou(b[:4], xywh(self.box)))
            self.count += 1
        else:
            self.box = max(boxes, key=lambda b: b[4], default=None)
            self.count = int(self.box is not None)
            self.motion.clear()
        if self.box is not None and motion is not None:
            self.motion.append(evidence(motion, self.box) >= .08)
        has_entry_motion = motion is None or sum(self.motion) >= 2
        return self.box if self.count >= 3 and has_entry_motion else None


def replay(args, model):
    args.output.mkdir(parents=True, exist_ok=False)
    background = reference(args.video)
    cap, fps = validate_camera(args.video)
    declared = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    baseline = Confirmation()
    filtered = Confirmation()
    tracker = create_tracker("LETrack")
    candidates = {}
    if args.candidates:
        with args.candidates.open() as stream:
            candidates = {r["frame"]: r["boxes"] for r in map(json.loads, stream)}
    next_sample = frame_index = 0
    previous_sample = None
    last_validated = None
    active = False
    missing = 0
    trace_path = args.output / "frames.jsonl"
    release_after = round(fps * .35)

    try:
        with trace_path.open("w") as trace, torch.inference_mode():
            while frame_index < declared:
                ok, frame = cap.read()
                if not ok:
                    raise RuntimeError(f"Decode stopped at {frame_index}/{declared}")
                diff = foreground(frame, background)
                sampled = frame_index == round(next_sample * fps / 10)
                raw = approved = boxes = None
                changed_candidates = []
                if sampled:
                    next_sample += 1
                    boxes = (candidates[frame_index] if args.candidates else model.predict(
                        frame, device=0, imgsz=640, conf=.25, verbose=False
                    )[0].boxes.data.cpu().tolist())
                    eligible = [box for box in boxes if box[2]-box[0]>=64 and box[3]-box[1]>=32
                                and box[4]>=.25 and int(box[5])==0]
                    raw = baseline.update(eligible)
                    motion = None
                    if args.require_entry_motion:
                        gray = cv2.GaussianBlur(cv2.cvtColor(frame,cv2.COLOR_BGR2GRAY),(5,5),0)
                        motion = (cv2.absdiff(gray, previous_sample) if previous_sample is not None
                                  else np.zeros_like(gray))
                        previous_sample = gray
                    changed_candidates = [box for box in eligible if evidence(diff,box)>=.15]
                    approved = filtered.update(changed_candidates, motion)

                state = "SEARCH"
                prediction = None
                change = None
                if active:
                    rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                    track = clip_box(tracker.track(rgb)["target_bbox"], frame.shape)
                    change = evidence(diff,xyxy(track)) if track else 0
                    if (track is not None and
                            any(iou(candidate[:4], track) >= .35 for candidate in changed_candidates)):
                        last_validated = frame_index
                    expired = (args.validation_seconds is not None and
                               frame_index - last_validated > args.validation_seconds * fps)
                    if expired:
                        active = False
                        filtered = Confirmation()
                        state = "RELEASED_NO_DETECTION"
                    elif track is not None and change >= .15:
                        missing = 0
                        prediction = xyxy(track)
                        state = "TRACK"
                    else:
                        missing += 1
                        state = "UNCONFIRMED"
                        if missing >= release_after:
                            active = False
                            filtered = Confirmation()
                            state = "RELEASED"
                elif approved:
                    rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
                    tracker.initialize(rgb, {"init_bbox": list(xywh(approved))})
                    active = True
                    missing = 0
                    last_validated = frame_index
                    prediction = approved[:4]
                    state = "LOCK"
                trace.write(json.dumps(dict(frame=frame_index,time_s=frame_index/fps,state=state,
                                           box=prediction, sampled=sampled, baseline_box=raw,
                                           detector_candidates=boxes,
                                           foreground_confirmed_box=approved, tracker_change=change))+"\n")
                frame_index += 1
    finally:
        cap.release()

    return trace_path


def score(args, path):
    rows = [json.loads(line) for line in path.read_text().splitlines()]
    samples = [row for row in rows if row["sampled"]]
    summary = {}
    for start, stop in args.negative:
        samples_in = [r for r in samples if start <= r["time_s"] < stop]
        frames_in = [r for r in rows if start <= r["time_s"] < stop]
        summary[f"negative_{start:g}_{stop:g}"] = {
            "sampled_frames": len(samples_in),
            "baseline_confirmed": sum(bool(r["baseline_box"]) for r in samples_in),
            "foreground_confirmed": sum(bool(r["foreground_confirmed_box"]) for r in samples_in),
            "tracking_frames_with_output": sum(bool(r["box"]) for r in frames_in),
            "total_frames":len(frames_in),
        }
    with args.labels.open() as stream:
        positive = [row for row in csv.DictReader(stream) if row["x"]]
    hits = []
    for label in positive:
        row = rows[int(label["frame"])]
        truth = tuple(float(label[k]) for k in ("x","y","w","h"))
        overlap = iou(row["box"], truth) if row["box"] else 0
        hits.append({"frame":row["frame"],"time_s":row["time_s"],"group":label.get("group","visible"),
                     "iou":round(overlap,3),"matched":overlap>=.5})
    summary["checks"] = hits
    summary["locks"] = [r["time_s"] for r in rows if r["state"] == "LOCK"]
    summary["releases"] = [r["time_s"] for r in rows if r["state"].startswith("RELEASED")]
    summary["matched"] = sum(check["matched"] for check in hits)
    result = json.dumps(summary, indent=2)
    (args.output/"summary.json").write_text(result+"\n")
    print(result)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--video", type=Path, required=True)
    parser.add_argument("--labels", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--candidates", type=Path)
    parser.add_argument("--weights", type=Path)
    parser.add_argument("--negative", type=float, nargs=2, action="append", required=True)
    parser.add_argument("--require-entry-motion", action="store_true",
                        help="Require short-term image changes during automatic confirmation")
    parser.add_argument("--validation-seconds", type=float,
                        help="Release a track after this long without a matching detection")
    args = parser.parse_args()
    if bool(args.candidates) == bool(args.weights):
        parser.error("Choose prerecorded detector candidates or the detector weights")
    if args.validation_seconds is not None and args.validation_seconds <= 0:
        parser.error("Validation time must be positive")
    detector = None
    if args.weights:
        import os
        os.environ.setdefault("YOLO_CONFIG_DIR", "/tmp/udta-ground-yolo")
        os.environ.setdefault("YOLO_AUTOINSTALL", "false")
        from ultralytics import YOLO
        detector = YOLO(str(args.weights))
    score(args,replay(args,detector))
