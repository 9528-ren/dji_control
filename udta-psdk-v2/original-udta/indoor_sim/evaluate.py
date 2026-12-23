"""Evaluate one sequence. Inputs, frame numbers and measurements share the truth image coordinates."""
import argparse
import csv
import json
import math
from pathlib import Path

import numpy as np


VISIBILITY_STATES = ("visible", "partial", "occluded", "out_of_view", "absent")


def ratio(total, count):
    return total / count if count else None


def box(value):
    if value is None:
        return None
    x, y, w, h = map(float, value)
    if not all(math.isfinite(n) for n in (x, y, w, h)) or min(w, h) <= 0:
        raise ValueError("A box must be a finite x,y,width,height tuple with positive dimensions.")
    return x, y, w, h


def iou(a, b):
    if a is None or b is None:
        return 0.0
    ax, ay, aw, ah = a
    bx, by, bw, bh = b
    intersection = max(0, min(ax + aw, bx + bw) - max(ax, bx)) * max(0, min(ay + ah, by + bh) - max(ay, by))
    return intersection / (aw * ah + bw * bh - intersection)


def read_truth(path):
    with path.open() as handle:
        rows = [json.loads(line) for line in handle if line.strip()]
    if not rows:
        raise ValueError("Truth file contains no frames.")
    previous_time = -math.inf
    for index, row in enumerate(rows):
        required = {"frame", "time_s", "visibility", "amodal_bbox_xywh", "visible_bbox_xywh"}
        if not required.issubset(row):
            raise ValueError(f"Truth frame {index} missing fields: {sorted(required.difference(row))}")
        if row["frame"] != index or not math.isfinite(row["time_s"]) or row["time_s"] <= previous_time:
            raise ValueError("Truth frames must start at 0, be consecutive and have increasing timestamps.")
        previous_time = row["time_s"]
        if row["visibility"] not in VISIBILITY_STATES:
            raise ValueError(f"Unknown visibility at frame {index}.")
        row["visible_bbox_xywh"] = box(row["visible_bbox_xywh"])
        row["amodal_bbox_xywh"] = box(row["amodal_bbox_xywh"])
        state = row["visibility"]
        visible = state in ("visible", "partial")
        if state in ("absent", "out_of_view") and row["amodal_bbox_xywh"] is not None:
            raise ValueError(f"Unexpected in-frame amodal box for {state} at frame {index}.")
        if state == "occluded" and row["amodal_bbox_xywh"] is None:
            raise ValueError(f"Occluded target needs an in-frame amodal box at frame {index}.")
        if "target_present" in row and row["target_present"] != (state != "absent"):
            raise ValueError(f"Inconsistent target_present at frame {index}.")
        if "visible_fraction" in row:
            fraction = row["visible_fraction"]
            if not 0 <= fraction <= 1 or (fraction > 0) != visible:
                raise ValueError(f"Inconsistent visible_fraction at frame {index}.")
        if visible != (row["visible_bbox_xywh"] is not None) or (visible and row["amodal_bbox_xywh"] is None):
            raise ValueError(f"Inconsistent visible boxes at frame {index}.")
    return rows


def read_predictions(path, num_frames):
    prediction = {}
    with path.open(newline="") as handle:
        reader = csv.DictReader(handle)
        if not {"frame", "x", "y", "w", "h"} <= set(reader.fieldnames or ()):
            raise ValueError("Prediction CSV needs frame,x,y,w,h columns.")
        for row in reader:
            frame = int(row["frame"])
            if frame in prediction or not 0 <= frame < num_frames:
                raise ValueError(f"Unexpected or duplicate prediction frame {frame}.")
            fields = [row[k].strip() for k in ("x", "y", "w", "h")]
            latency = row.get("pipeline_ms", "").strip()
            latency = float(latency) if latency else None
            if latency is not None and (not math.isfinite(latency) or latency < 0):
                raise ValueError(f"Invalid pipeline_ms at frame {frame}.")
            prediction[frame] = (box(fields) if any(fields) else None, latency)
    return prediction


def recoveries(rows, correct, stable):
    # A recovery opportunity follows a visible -> hidden -> visible transition.
    events = []
    hidden_start = None
    seen = False
    current = None
    streak = 0
    for row, hit in zip(rows, correct):
        if row["visibility"] == "absent":
            hidden_start = None
            seen = False
            current = None
            streak = 0
            continue
        if row["visibility"] in ("occluded", "out_of_view"):
            if seen and hidden_start is None:
                hidden_start = row["time_s"]
            current = None
            streak = 0
            continue
        if hidden_start is not None:
            current = {"frame": row["frame"], "time_s": row["time_s"], "hidden_s": row["time_s"] - hidden_start,
                       "available_visible_frames": 0, "first_correct_s": None, "confirmed_s": None}
            events.append(current)
            hidden_start = None
        seen = True
        if current is not None:
            current["available_visible_frames"] += 1
            delay = row["time_s"] - current["time_s"]
            if hit and current["first_correct_s"] is None:
                current["first_correct_s"] = delay
            streak = streak + 1 if hit else 0
            if streak == stable and current["confirmed_s"] is None:
                current["confirmed_s"] = delay

    eligible = [e for e in events if e["available_visible_frames"] >= stable]
    confirmed = [e["confirmed_s"] for e in eligible if e["confirmed_s"] is not None]
    return {"stable_frames": stable, "events": events, "eligible_events": len(eligible),
            "insufficient_visible_window": len(events) - len(eligible),
            "confirmed_events": len(confirmed), "confirmed_rate": ratio(len(confirmed), len(eligible)),
            "median_confirmation_s": float(np.median(confirmed)) if confirmed else None}


def tracking(rows, path, threshold, stable, warmup):
    preds = read_predictions(path, len(rows))
    states = {}
    for name in VISIBILITY_STATES:
        states[name] = {"frames": 0, "box_outputs": 0, "correct": 0, "iou_sum": 0.0}
    latencies, correct, amodal_scores, visible_scores = [], [], [], []
    distractor_frames = distractor_locks = true_positive = box_outputs = 0
    longest = current = 0
    for row in rows:
        i = row["frame"]
        estimate, latency = preds.get(i, (None, None))
        if i >= warmup and latency is not None:
            latencies.append(latency)
        name = row["visibility"]
        group = states[name]
        group["frames"] += 1
        group["box_outputs"] += int(estimate is not None)
        box_outputs += int(estimate is not None)
        visible = name in ("visible", "partial")
        overlap = iou(estimate, row["amodal_bbox_xywh"]) if visible else 0.0
        hit = visible and overlap >= threshold
        correct.append(hit)
        true_positive += hit
        if visible:
            group["correct"] += hit
            group["iou_sum"] += overlap
            amodal_scores.append(overlap)
            visible_scores.append(iou(estimate, row["visible_bbox_xywh"]))
        current = current + 1 if visible and not hit else 0
        longest = max(longest, current)
        others = row.get("distractor_bboxes_xywh", [])
        if others:
            distractor_frames += 1
            best = max(iou(estimate, box(other)) for other in others)
            distractor_locks += best >= threshold and best > overlap
    for name, group in states.items():
        n = group["frames"]
        group["output_rate"] = ratio(group["box_outputs"], n)
        correct_count = group.pop("correct")
        total = group.pop("iou_sum")
        if name in ("visible", "partial"):
            group["correct_at_iou"] = correct_count
            group["mean_amodal_iou"] = ratio(total, n)
        else:
            group["false_presence_frames"] = group["box_outputs"]
    return {
        "frames": len(rows), "prediction_rows": len(preds), "missing_rows_as_no_box": len(rows) - len(preds),
        "iou_threshold": threshold, "by_visibility": states,
        "visible_target_frames": len(amodal_scores), "correctly_localized_frames": true_positive,
        "correct_frame_recall": ratio(true_positive, len(amodal_scores)),
        "correct_frame_precision": ratio(true_positive, box_outputs),
        "mean_amodal_iou_on_visible": ratio(sum(amodal_scores), len(amodal_scores)),
        "mean_visible_extent_iou_on_visible": ratio(sum(visible_scores), len(visible_scores)),
        "longest_consecutive_incorrect_visible_frames": longest,
        "distractor_visible_frames": distractor_frames, "boxes_prefer_distractor": distractor_locks,
        "reappearance": recoveries(rows, correct, stable),
        "pipeline_timing": {"warmup_frames": warmup, "timed_frames": len(latencies),
                            "p95_ms": float(np.percentile(latencies, 95)) if latencies else None},
    }


def load_png(path):
    import cv2

    if not path.is_file():
        raise FileNotFoundError(path)
    pixels = cv2.imread(str(path), cv2.IMREAD_UNCHANGED)
    if pixels is None or pixels.ndim != 2:
        raise ValueError(f"Expected one-channel PNG: {path}")
    return pixels


def object_predictions(path, num_frames):
    indexed = {}
    with path.open() as handle:
        for line in handle:
            if not line.strip():
                continue
            row = json.loads(line)
            frame = row["frame"]
            if not isinstance(frame, int) or frame in indexed or not 0 <= frame < num_frames:
                raise ValueError(f"Unexpected or duplicate obstacle prediction frame {frame}.")
            indexed[frame] = row["obstacles"]
    return indexed


def score_objects(rows, path, ids):
    indexed = object_predictions(path, len(rows))
    results = {}
    for class_id in ids:
        tp = fp = fn = 0
        distance_errors = []
        for row in rows:
            truth_objects = row["obstacles"]
            found_objects = indexed.get(row["frame"], [])
            if any(o["class_id"] not in ids for o in found_objects):
                raise ValueError("Predicted class_id outside configured obstacle classes.")
            actual = [o for o in truth_objects if o["class_id"] == class_id]
            found = [o for o in found_objects if o["class_id"] == class_id]
            target_boxes = [box(o["bbox_xywh"]) for o in actual]
            predicted_boxes = [box(o["bbox_xywh"]) for o in found]
            if any(b is None for b in target_boxes + predicted_boxes):
                raise ValueError("Each visible obstacle instance needs a bounding box.")
            # Unique greedy matches in descending IoU, independent of list order except ties.
            pairs = sorted(((iou(a, b), i, j) for i, a in enumerate(target_boxes)
                            for j, b in enumerate(predicted_boxes)), reverse=True)
            matched_targets, matched_predictions = set(), set()
            for overlap, i, j in pairs:
                if overlap < 0.5:
                    break
                if i in matched_targets or j in matched_predictions:
                    continue
                matched_targets.add(i)
                matched_predictions.add(j)
                distance = found[j].get("distance_m")
                if distance is not None:
                    true_z = float(actual[i]["distance_m"])
                    pred_z = float(distance)
                    if not (math.isfinite(true_z) and math.isfinite(pred_z) and min(true_z, pred_z) > 0):
                        raise ValueError("Obstacle distance must be positive, finite optical Z in metres.")
                    distance_errors.append(abs(pred_z - true_z))
            tp += len(matched_targets)
            fp += len(found) - len(matched_predictions)
            fn += len(actual) - len(matched_targets)
        results[str(class_id)] = {"tp": tp, "fp": fp, "fn": fn, "precision": ratio(tp, tp + fp),
                                  "recall": ratio(tp, tp + fn), "matched_distances": len(distance_errors),
                                  "matched_distance_coverage": ratio(len(distance_errors), tp),
                                  "matched_distance_mae_m": ratio(sum(distance_errors), len(distance_errors))}
    return {"iou_threshold": 0.5, "prediction_rows": len(indexed),
            "missing_rows_as_empty": len(rows)-len(indexed), "per_class": results}


def boundary_counts(actual, found, tolerance):
    import cv2

    def boundary(mask):
        filled = mask.astype(np.uint8)
        eroded = cv2.erode(filled, np.ones((3, 3), np.uint8), borderType=cv2.BORDER_CONSTANT, borderValue=0)
        return filled - eroded

    a, b = boundary(actual), boundary(found)
    size = 2 * tolerance + 1
    kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (size, size))
    return np.array([np.count_nonzero(a & cv2.dilate(b, kernel)), a.sum(),
                     np.count_nonzero(b & cv2.dilate(a, kernel)), b.sum()], dtype=np.int64)


def obstacle_perception(rows, truth_dir, masks, depths, obstacle_ids, class_masks, tolerance):
    tp = fp = fn = valid_pixels = obstacle_pixels = 0
    abs_sum = sq_sum = 0.0
    class_counts = {i: np.zeros(7, dtype=np.int64) for i in obstacle_ids}
    for row in rows:
        name = f"{row['frame']:06d}.png"
        semantic = load_png(truth_dir / row["semantic_path"])
        obstacle = np.isin(semantic, obstacle_ids)
        obstacle_pixels += int(obstacle.sum())
        if masks is not None:
            observed = load_png(masks / name)
            if observed.shape != semantic.shape or not np.isin(observed, (0, 1, 255)).all():
                raise ValueError(f"Expected matching binary mask (0/1 or 0/255): {name}")
            detected = observed != 0
            tp += int(np.count_nonzero(obstacle & detected))
            fp += int(np.count_nonzero(~obstacle & detected))
            fn += int(np.count_nonzero(obstacle & ~detected))
        if class_masks is not None:
            classes = load_png(class_masks / name)
            if classes.shape != semantic.shape or not np.isin(classes, [0, *obstacle_ids]).all():
                raise ValueError(f"Expected a predicted class mask with only background and obstacle IDs: {name}")
            for label in obstacle_ids:
                actual_mask, found_mask = semantic == label, classes == label
                class_counts[label][:3] += (np.count_nonzero(actual_mask & found_mask),
                                             np.count_nonzero(~actual_mask & found_mask),
                                             np.count_nonzero(actual_mask & ~found_mask))
                class_counts[label][3:] += boundary_counts(actual_mask, found_mask, tolerance)
        if depths is not None:
            actual = load_png(truth_dir / row["depth_path"])
            predicted = load_png(depths / name)
            if any(a.shape != semantic.shape or a.dtype != np.uint16 for a in (actual, predicted)):
                raise ValueError(f"Expected matching uint16 optical-Z millimetre depth maps: {name}")
            if np.any(obstacle & (actual == 0)):
                raise ValueError(f"Missing truth depth at an obstacle pixel: {name}")
            valid = obstacle & (predicted > 0)
            err = (predicted[valid].astype(np.float64) - actual[valid]) / 1000.0
            abs_sum += float(np.abs(err).sum())
            sq_sum += float(np.dot(err, err))
            valid_pixels += err.size
    output = {"static_obstacle_semantic_ids": list(obstacle_ids), "obstacle_pixels": obstacle_pixels}
    if class_masks is not None:
        by_class = {}
        for label, values in class_counts.items():
            good, extra, missed, a_hit, a_n, b_hit, b_n = map(int, values)
            recall, precision = ratio(a_hit, a_n), ratio(b_hit, b_n)
            f1 = None
            if a_n or b_n:
                f1 = 0 if not recall or not precision else 2 * precision * recall / (precision + recall)
            by_class[str(label)] = {"mask_iou": ratio(good, good + extra + missed), "contour_precision": precision,
                                    "contour_recall": recall, "contour_f1": f1,
                                    "tp_pixels": good, "fp_pixels": extra, "fn_pixels": missed}
        output["class_masks"] = {"boundary_tolerance_px": tolerance, "per_class": by_class}
    if masks is not None:
        output["segmentation"] = {"tp_pixels": tp, "fp_pixels": fp, "fn_pixels": fn,
                                  "iou": ratio(tp, tp + fp + fn), "recall": ratio(tp, tp + fn),
                                  "precision": ratio(tp, tp + fp)}
    if depths is not None:
        output["obstacle_depth"] = {"valid_pixels": valid_pixels, "coverage": ratio(valid_pixels, obstacle_pixels),
                                    "mae_m": ratio(abs_sum, valid_pixels),
                                    "rmse_m": math.sqrt(sq_sum / valid_pixels) if valid_pixels else None}
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("truth", type=Path, help="Per-frame JSONL reference, zero-based consecutive frames.")
    parser.add_argument("--frames", type=Path, help="Predictions CSV e.g. Manifold replay frames.csv.")
    parser.add_argument("--obstacle-masks", type=Path, help="Binary predicted masks directory (000000.png, ...).")
    parser.add_argument("--objects", type=Path, help="Predicted JSONL records frame,obstacles. Each obstacle has class_id,bbox_xywh and optional distance_m.")
    parser.add_argument("--class-masks", type=Path, help="Predicted class masks directory. Background=0; obstacles keep truth class IDs.")
    parser.add_argument("--boundary-tolerance", type=int, default=2, help="Tolerance in pixels for per-class contour F1.")
    parser.add_argument("--depth", type=Path, help="Predicted uint16 PNG depth in mm; 0 = invalid.")
    parser.add_argument("--obstacle-ids", type=int, nargs="+", default=[4, 5, 8], help="Semantic IDs included in masks and depth evaluation.")
    parser.add_argument("--iou", type=float, default=0.5, help="Correct target box uses the amodal (in-image extent) reference.")
    parser.add_argument("--stable-frames", type=int, default=3, help="Consecutive correct frames for confirmed recovery.")
    parser.add_argument("--warmup", type=int, default=2, help="Omit first N frames only from latency metrics.")
    parser.add_argument("--output", type=Path, help="Write metrics to a new JSON file; stdout if omitted.")
    args = parser.parse_args()
    if not any((args.frames, args.obstacle_masks, args.class_masks, args.depth, args.objects)):
        parser.error("Supply at least one prediction input.")
    if not 0 < args.iou <= 1 or args.stable_frames < 1 or args.warmup < 0 or args.boundary_tolerance < 0:
        parser.error("Invalid threshold, warmup or stable frame count.")
    rows = read_truth(args.truth)
    result = {}
    if args.frames:
        result["tracking"] = tracking(rows, args.frames, args.iou, args.stable_frames, args.warmup)
    if args.objects:
        result["objects"] = score_objects(rows, args.objects, args.obstacle_ids)
    if args.obstacle_masks or args.depth or args.class_masks:
        result["perception"] = obstacle_perception(rows, args.truth.parent, args.obstacle_masks, args.depth,
                                                   args.obstacle_ids, args.class_masks, args.boundary_tolerance)
    report = json.dumps(result, indent=2, allow_nan=False) + "\n"
    if args.output:
        with args.output.open("x") as handle:
            handle.write(report)
        print(f"Evaluated {len(rows)} frames. Saved {args.output}", flush=True)
    else:
        print(report, end="")


if __name__ == "__main__":
    main()
