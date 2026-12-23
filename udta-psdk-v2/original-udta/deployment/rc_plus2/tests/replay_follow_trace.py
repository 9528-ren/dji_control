"""Compare association gates on saved pixels, detections, and tracker proposals.

This reuses recorded detector/LETrack outputs. It does not measure inference
accuracy, video latency, flight control, or end-to-end throughput.
"""
import argparse
import importlib.util
import json
from pathlib import Path
import sys

import cv2


class RecordedProposal:
    def __init__(self):
        self.box = None
        self.prediction = None

    def initialize(self, _image, info):
        self.box = info["init_bbox"]

    def track(self, _image):
        return {"target_bbox": self.prediction if self.prediction is not None else self.box}


def load(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


def replay(module, directory):
    cv2.setRNGSeed(0)
    proposal = RecordedProposal()
    tracking = module.Tracking(proposal, .75)
    transitions, recoveries = [], []
    previous = None
    lost_at = returned_at = None
    saw_empty = False
    maximum_views = 1
    count = 0
    for line in (directory / "frames.jsonl").read_text().splitlines():
        row = json.loads(line)
        image = cv2.imread(str(directory / row["image"]))
        if image is None:
            raise ValueError(f"Missing diagnostic image: {row['image']}")
        now = row["time"]
        if row["selection"]:
            tracking.start(image, "person", row["target_box"], now)
        else:
            if tracking.target is None:
                raise ValueError("Trace must begin with its selection reference")
            proposal.prediction = row.get("prediction")
            tracking.update(image, row["objects"], now)
        count += 1
        maximum_views = max(maximum_views, 1 + len(getattr(tracking.target, "recovery_views", [])))
        if tracking.state != "tracking":
            if lost_at is None:
                lost_at = now
            has_person = any(item[0] == "person" for item in row["objects"])
            if not has_person:
                saw_empty = True
            elif saw_empty and returned_at is None:
                returned_at = now
        elif lost_at is not None:
            recoveries.append(dict(lost_at=lost_at, returned_at=returned_at, recovered_at=now,
                                   delay_s=None if returned_at is None else round(now - returned_at, 4)))
            lost_at = returned_at = None
            saw_empty = False
        state = (tracking.state, tracking.association_reason)
        if state != previous:
            transitions.append(dict(time=now, state=state[0], reason=state[1]))
            previous = state
    return dict(frames=count, maximum_references=maximum_views, transitions=transitions,
                recoveries=recoveries, ends_unconfirmed=tracking.state != "tracking")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trace", type=Path, help="One selected track directory containing frames.jsonl")
    parser.add_argument("--baseline", type=Path, required=True)
    parser.add_argument("--candidate", type=Path, default=Path("deployment/rc_plus2/board/field_server.py"))
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    cv2.setNumThreads(2)
    results = {"scope": "association-only replay using recorded predictions and lossless source frames"}
    for name, path in (("baseline", args.baseline), ("candidate", args.candidate)):
        results[name] = replay(load(path, "follow_replay_" + name), args.trace)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(results, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({name: results[name]["recoveries"] for name in ("baseline", "candidate")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
