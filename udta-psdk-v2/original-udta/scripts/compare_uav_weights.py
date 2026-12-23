"""Compare existing UAV weights and full-frame/crop merge on the same labelled video."""

import argparse
import csv
import json
import statistics
from pathlib import Path
from time import perf_counter

import cv2
import torch

from deployment.rc_plus2.board.field_server import Detectors, center_roi, merge_uav_views, overlap


def read_samples(video, labels, negative_windows):
    with labels.open(newline="") as file:
        annotated = {int(row["frame"]): (row["group"], [float(row[k]) for k in ("x", "y", "w", "h")])
                     for row in csv.DictReader(file)}
    cap = cv2.VideoCapture(str(video))
    try:
        fps = cap.get(cv2.CAP_PROP_FPS)
        if not cap.isOpened() or fps <= 0:
            raise ValueError(f"Unreadable video: {video}")
        samples = dict(annotated)
        for start, end in negative_windows:
            for second in range(start, end):
                samples.setdefault(round((second + .5) * fps), ("negative", None))
        for frame_id in range(max(samples) + 1):
            if not cap.grab():
                raise ValueError(f"Video ended before annotated frame {frame_id}")
            if frame_id not in samples:
                continue
            success, frame = cap.retrieve()
            if not success:
                raise ValueError(f"Could not decode frame {frame_id}")
            group, box = samples[frame_id]
            yield frame_id, group, box, frame
    finally:
        cap.release()


def summarize(rows):
    result = {}
    for method in rows[0]["predictions"]:
        positive = [row["predictions"][method]["match_score"] for row in rows if row["box"] is not None]
        negative = [row["predictions"][method]["max_score"] for row in rows if row["box"] is None]
        found = [score for score in positive if score is not None]
        result[method] = {
            "targets": len(positive), "hits_at_025": len(found),
            "hits_at_050": sum(score >= .50 for score in found),
            "matched_score_median": round(statistics.median(found), 4) if found else None,
            "negative_frames": len(negative), "negative_frames_with_uav": sum(score is not None for score in negative),
            "median_cpu_ms": round(statistics.median(row["predictions"][method]["ms"] for row in rows), 2),
        }
    return result


def compare(args):
    from rfdetr import RFDETRNano
    from ultralytics import YOLO

    cv2.setNumThreads(2)
    torch.set_num_threads(args.threads)
    field = YOLO(str(args.field))
    dut = YOLO(str(args.dut))
    candidate = YOLO(str(args.candidate)) if args.candidate else None
    if any(model.names != {0: "UAV"} for model in (field, dut, candidate) if model is not None):
        raise ValueError("Expected UAV fine-tuned YOLO weights")
    rf = RFDETRNano(pretrain_weights=str(args.rf), device="cpu")
    if len(rf.class_names) != 1 or "uav" not in str(rf.class_names).lower():
        raise ValueError("Expected the DUT fine-tuned RF-DETR checkpoint")

    def predict(yolo, frame):
        rows = yolo.predict(frame, imgsz=640, rect=False, device="cpu", conf=.25, verbose=False)[0].boxes.data
        return Detectors.boxes(rows.cpu().tolist(), frame, "uav")

    def crop_predict(yolo, frame):
        left, top, right, bottom = center_roi([0, 0, frame.shape[1], frame.shape[0]], args.center_fraction)
        return [(label, [x+left, y+top, w, h], score)
                for label, (x, y, w, h), score in predict(yolo, frame[top:bottom, left:right])
                if x >= 2 and y >= 2 and x+w <= right-left-2 and y+h <= bottom-top-2]

    rows = []
    for frame_id, group, truth, original in read_samples(args.video, args.labels, args.negative):
        h, w = original.shape[:2]
        resize = min(1280 / w, 960 / h)
        frame = cv2.resize(original, (round(w*resize), round(h*resize)))
        if truth is not None:
            truth = [value * resize for value in truth]

        started = perf_counter()
        full = predict(field, frame)
        full_ms = (perf_counter() - started) * 1000
        crop = crop_predict(field, frame)
        crop_ms = (perf_counter() - started) * 1000
        previous = list(full)
        for box in crop:
            if not any(overlap(box[1], other[1]) >= .35 for other in previous):
                previous.append(box)
        merged = merge_uav_views(full, crop)
        started = perf_counter()
        dut_result = predict(dut, frame)
        dut_ms = (perf_counter() - started) * 1000
        started = perf_counter()
        data = rf.predict(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB), threshold=.25)
        rf_result = [("uav", [float(x1), float(y1), float(x2-x1), float(y2-y1)], float(score))
                     for (x1, y1, x2, y2), score in zip(data.xyxy, data.confidence)]
        rf_ms = (perf_counter() - started) * 1000

        def score(candidates, millis):
            matches = [value for _, box, value in candidates if truth is not None and overlap(box, truth) >= .50]
            return {"match_score": max(matches, default=None),
                    "max_score": max((value for _, _, value in candidates), default=None), "ms": round(millis, 3)}

        predictions = {
            "field_full": score(full, full_ms), "field_center_old_merge": score(previous, crop_ms),
            "field_center_best_score_merge": score(merged, crop_ms), "dut_yolo26_full": score(dut_result, dut_ms),
            "dut_rf_detr_nano_full": score(rf_result, rf_ms),
        }
        if candidate is not None:
            started = perf_counter()
            proposed = predict(candidate, frame)
            predictions["candidate_full"] = score(proposed, (perf_counter() - started) * 1000)
            proposed = merge_uav_views(proposed, crop_predict(candidate, frame))
            predictions["candidate_center_best_score_merge"] = score(proposed, (perf_counter() - started) * 1000)
        rows.append({"frame": frame_id, "group": group, "box": truth, "predictions": predictions})
    summary = summarize(rows)
    params = {"confidence": .25, "match_iou": .50, "center_fraction": args.center_fraction,
              "negative_windows_s": args.negative,
              "scope": "raw per-frame detection; no runtime temporal, COCO or tracking gates"}
    args.out.write_text(json.dumps({"parameters": params, "summary": summary, "frames": rows}, indent=2) + "\n")
    print(json.dumps(summary, indent=2), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for option in ("video", "labels", "field", "dut", "rf", "out"):
        parser.add_argument(f"--{option}", type=Path, required=True)
    parser.add_argument("--candidate", type=Path)
    parser.add_argument("--center-fraction", type=float, choices=(.35, .50, .65, .80), default=.50)
    parser.add_argument("--negative", action="append", nargs=2, type=int, default=[])
    parser.add_argument("--threads", type=int, default=4)
    compare(parser.parse_args())
