"""Measure the field detectors and active LETrack on the same recorded frames."""

import argparse
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np

from deployment.rc_plus2.board.field_server import Detectors
from deployment.rc_plus2.board.letrack_runtime import ExportedLETrack


def milliseconds(start):
    return (perf_counter() - start) * 1000


def summary(values):
    return {"count": len(values),
            "median": round(float(np.median(values)), 2),
            "p95": round(float(np.percentile(values, 95)), 2)} if values else None


def benchmark(args):
    args.uav_model = args.models / "uav_field.onnx"
    args.person_model = args.models / "person.onnx"
    args.onnx_cuda = args.backend == "cuda"
    detectors = Detectors(args)
    tracker = ExportedLETrack(args.models / "letrack_cold.onnx",
                              args.models / "letrack_warm.onnx", use_cuda=args.onnx_cuda)
    warm_started = perf_counter()
    detectors.detect(np.zeros((960, 1280, 3), np.uint8))
    tracker.warmup()
    warmup_ms = milliseconds(warm_started)
    video = cv2.VideoCapture(str(args.video))
    if not video.isOpened():
        raise ValueError(f"Cannot read {args.video}")
    data = []
    active = False
    index = -1
    try:
        while len(data) < args.samples:
            index += 1
            if not video.grab():
                break
            if index % args.stride:
                continue
            ok, image = video.retrieve()
            if not ok:
                raise RuntimeError(f"Could not decode frame {index}")
            start = perf_counter()
            uav = detectors.detect_exported(image, detectors.uav, "uav")
            uav_ms = milliseconds(start)
            start = perf_counter()
            person = detectors.detect_exported(image, detectors.person, "person")
            person_ms = milliseconds(start)
            measured_track = None
            predicted = None
            if not active and uav:
                obj = max(uav, key=lambda candidate: candidate[2])
                tracker.initialize(cv2.cvtColor(image, cv2.COLOR_BGR2RGB), {"init_bbox": obj[1]})
                active = True
            elif active:
                start = perf_counter()
                predicted = tracker.track(cv2.cvtColor(image, cv2.COLOR_BGR2RGB))["target_bbox"]
                measured_track = milliseconds(start)
            data.append(dict(frame=index, uav=uav, person=person, track_box=predicted,
                             uav_ms=round(uav_ms, 3), person_ms=round(person_ms, 3),
                             track_ms=None if measured_track is None else round(measured_track, 3)))
    finally:
        video.release()
        tracker.close()
    if len(data) != args.samples or not any(frame["track_ms"] is not None for frame in data):
        raise RuntimeError("Expected requested frames and an active UAV track in the clip")
    return {
        "backend": args.backend,
        "video": args.video.name,
        "warmup_ms": round(warmup_ms, 2),
        "uav_ms": summary([r["uav_ms"] for r in data]),
        "person_ms": summary([r["person_ms"] for r in data]),
        "detectors_ms": summary([r["uav_ms"] + r["person_ms"] for r in data]),
        "track_ms": summary([r["track_ms"] for r in data if r["track_ms"] is not None]),
        "active_total_ms": summary([r["uav_ms"] + r["person_ms"] + r["track_ms"]
                                    for r in data if r["track_ms"] is not None]),
        "frames": data,
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--backend", choices=("cpu", "cuda"), required=True)
    parser.add_argument("--models", type=Path, required=True)
    parser.add_argument("--video", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--samples", type=int, default=28)
    parser.add_argument("--stride", type=int, default=6)
    opts = parser.parse_args()
    if opts.samples < 2 or opts.stride < 1:
        parser.error("Positive stride and at least two samples are required")
    cv2.setNumThreads(2)
    report = benchmark(opts)
    with opts.output.open("x", encoding="utf-8") as file:
        json.dump(report, file, indent=2, allow_nan=False)
    print(json.dumps({key: value for key, value in report.items() if key != "frames"}, indent=2))
