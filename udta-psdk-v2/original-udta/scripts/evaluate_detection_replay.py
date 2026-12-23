"""Score detector candidates against the M4E main-camera replay checks.

Candidate JSONL contains one row per sampled frame, including empty rows:
{"frame": 0, "boxes": [[x1, y1, x2, y2, confidence, class_id]]}
Coordinates refer to the original image. Frame numbers are zero-based.
"""

import argparse
from collections import Counter
import csv
import json
from math import isfinite
from pathlib import Path


FPS = 30
SAMPLE_STEP = 3
FRAME_COUNT = 2782
NEGATIVE_WINDOWS = {"empty": (0, 1800), "person_only": (1800, 2400)}


def load_candidates(path, threshold, class_id):
    candidates = {}
    with path.open() as source:
        for line_number, line in enumerate(source, 1):
            row = json.loads(line)
            frame = row["frame"]
            if type(frame) is not int or not 0 <= frame < FRAME_COUNT or frame in candidates:
                raise ValueError(f"{path}:{line_number}: invalid or repeated frame {frame}")
            candidates[frame] = []
            for x1, y1, x2, y2, score, label in row["boxes"]:
                if (not all(map(isfinite, (x1, y1, x2, y2, score, label)))
                        or x1 >= x2 or y1 >= y2 or not 0 <= score <= 1
                        or label < 0 or int(label) != label):
                    raise ValueError(f"{path}:{line_number}: invalid detection box")
                if score >= threshold and label == class_id:
                    candidates[frame].append((x1, y1, x2, y2))
    return candidates


def iou(box, truth):
    x1, y1, x2, y2 = box
    x, y, w, h = truth
    overlap = (max(0, min(x2, x + w) - max(x1, x))
               * max(0, min(y2, y + h) - max(y1, y)))
    return overlap / ((x2 - x1) * (y2 - y1) + w * h - overlap)


def evaluate(candidates, annotation_path):
    with annotation_path.open(newline="") as source:
        annotations = list(csv.DictReader(source))
    required = set(range(0, FRAME_COUNT, SAMPLE_STEP))
    required.update(int(row["frame"]) for row in annotations)
    missing = sorted(required - candidates.keys())
    if missing:
        raise ValueError(f"Missing {len(missing)} required frames, starting at {missing[0]}")

    totals, hits = Counter(), Counter()
    matched_frames = []
    for row in annotations:
        if not row["x"]:
            continue
        frame, group = int(row["frame"]), row["group"]
        truth = tuple(float(row[key]) for key in ("x", "y", "w", "h"))
        totals[group] += 1
        if any(iou(box, truth) >= 0.50 for box in candidates[frame]):
            hits[group] += 1
            matched_frames.append(frame)

    negatives = {}
    for group, (start, end) in NEGATIVE_WINDOWS.items():
        frames = range(start, end, SAMPLE_STEP)
        false_positive_frames = [frame for frame in frames if candidates[frame]]
        negatives[group] = {
            "frames_with_false_candidates": len(false_positive_frames),
            "sampled_frames": len(frames),
        }
    first = min(matched_frames, default=None)
    return {
        "positive_checks": {group: {"hits": hits[group], "annotated_frames": total}
                            for group, total in totals.items()},
        "negative_windows": negatives,
        "first_match_among_annotated_frames": (
            {"frame": first, "video_time_s": first / FPS} if first is not None else None
        ),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("candidates", type=Path)
    parser.add_argument("annotations", type=Path, help="manual_check.csv for the M4E main-camera clip")
    parser.add_argument("--conf", type=float, default=0.25)
    parser.add_argument("--class-id", type=int, required=True, help="UAV class in this model's label table")
    args = parser.parse_args()
    if not 0 < args.conf <= 1 or args.class_id < 0:
        parser.error("confidence must be in (0, 1] and the UAV class must be nonnegative")
    candidates = load_candidates(args.candidates, args.conf, args.class_id)
    result = evaluate(candidates, args.annotations)
    print(json.dumps({"confidence": args.conf, "class_id": args.class_id, **result}, indent=2))


if __name__ == "__main__":
    main()
