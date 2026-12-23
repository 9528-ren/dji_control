"""Compare UAV candidate files using point annotations and known negative windows."""

import argparse
import csv
import json
from pathlib import Path

from evaluate_detection_replay import iou


def score(args):
    with args.labels.open(newline="") as stream:
        labels = [row for row in csv.DictReader(stream) if row["x"]]
    reference = {
        int(row["frame"]): (row["group"], tuple(float(row[key]) for key in ("x", "y", "w", "h")))
        for row in labels
    }
    groups = dict.fromkeys(group for group, _ in reference.values())
    details = {}
    review = []
    previous_frames = None
    for method in ("full", "tiles", "combined"):
        with (args.directory / f"{method}.jsonl").open() as stream:
            rows = {entry["frame"]: entry["boxes"] for entry in map(json.loads, stream)}
        if not reference.keys() <= rows.keys() or (previous_frames is not None and rows.keys() != previous_frames):
            raise ValueError("Candidate files need identical sampled frames and all labeled frames")
        previous_frames = rows.keys()
        for threshold in (.15, .25, .35, .50):
            positive = {group: [0, 0] for group in groups}
            for frame, (group, actual) in reference.items():
                best = max(((iou(box[:4], actual), box[4]) for box in rows[frame]
                            if box[4] >= threshold), default=(0, 0))
                positive[group][0] += best[0] >= .50
                positive[group][1] += 1
                if threshold == .25:
                    review.append((method, frame, group, round(best[0], 3), round(best[1], 3)))
            negative = {}
            for start, stop in args.negative:
                sampled = [boxes for frame, boxes in rows.items() if start <= frame / args.fps < stop]
                negative[f"{start:g}-{stop:g}"] = [
                    sum(any(box[4] >= threshold for box in boxes) for boxes in sampled), len(sampled)
                ]
            details[f"{method}/{threshold}"] = {
                "positive_matches": positive, "negative_with_detection": negative
            }
    (args.directory / "summary.json").write_text(json.dumps(details, indent=2)+"\n")
    with (args.directory / "frame_review.csv").open("w", newline="") as output:
        writer = csv.writer(output)
        writer.writerow(["method", "frame", "group", "best_iou", "confidence_at_best_iou"])
        writer.writerows(review)
    for method in ("full", "tiles", "combined"):
        print(method, details[f"{method}/0.25"], flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("labels", type=Path)
    parser.add_argument("--fps", type=float, required=True)
    parser.add_argument("--negative", type=float, nargs=2, action="append", required=True)
    options = parser.parse_args()
    if options.fps <= 0 or any(start < 0 or start >= stop for start, stop in options.negative):
        parser.error("Invalid frame rate or negative window")
    score(options)
