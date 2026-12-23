"""Summarize completed RGB-only runs and check matrix coverage."""
import csv
import json
from pathlib import Path

from .benchmark import RUNS
from .prepare import TARGETS, read_cases


def load(directory, filename):
    return json.loads((directory / filename).read_text())


def main():
    rows = []
    obs = []
    for case, cfg in read_cases()["cases"].items():
        for target in cfg.get("targets", TARGETS):
            seq = f"{target}_{case}"
            for name in ("LETrack", "SGLATrack", "AVTrack"):
                folder = RUNS / name / seq
                score = load(folder, "metrics.json")
                summary = load(folder, "summary.json")
                rows.append(dict(case=case, target=target, tracker=name, frames=score["frames"],
                                 visible=score["visible_target_frames"], correct=score["correctly_localized_frames"],
                                 recall=score["correct_frame_recall"], track_frames=summary["tracked_frames"],
                                 negative_box_frames=score["by_visibility"]["absent"]["box_outputs"],
                                 recoverable=score["reappearance"]["eligible_events"],
                                 recovered=score["reappearance"]["confirmed_events"],
                                 p95_ms=score["pipeline_timing"]["p95_ms"]))
            score = load(RUNS / "obstacles" / seq, "metrics.json")
            for cls, values in score["objects"]["per_class"].items():
                mask = score["class_masks"]["per_class"][cls]
                obs.append(dict(case=case, target=target, obstacle_class=cls, **values,
                                contour_f1=mask["contour_f1"], mask_iou=mask["mask_iou"],
                                scene_depth_coverage=score["obstacle_depth"]["coverage"],
                                scene_depth_mae_m=score["obstacle_depth"]["mae_m"]))
    for filename, records in (("tracking.csv", rows), ("obstacles.csv", obs)):
        with (RUNS / filename).open("w", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=records[0])
            writer.writeheader()
            writer.writerows(records)
    for target in TARGETS:
        for name in ("LETrack", "SGLATrack", "AVTrack"):
            subset = [r for r in rows if (r["target"],r["tracker"]) == (target,name)]
            print(target,name,sum(r["correct"] for r in subset),sum(r["visible"] for r in subset))
    for cls in ("4","5","8"):
        subset = [r for r in obs if r["obstacle_class"] == cls]
        print("obstacle",cls,{k:sum(r[k] for r in subset) for k in ("tp","fp","fn")})


if __name__ == "__main__":
    main()
