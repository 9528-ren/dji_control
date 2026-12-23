"""Score RGB-only YOLO and SOT replay, one tracker per process."""
import faulthandler
import json
import os
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace

from .evaluate import read_truth, tracking
from .matrix import OUTPUT, ROOT
from .prepare import TARGETS, read_cases

RUNS = ROOT / "output/indoor_benchmark"


def main(name):
    sys.path.insert(0, str(ROOT / "scripts"))
    from model_adapter import create_tracker
    from deployment.manifold3.replay import replay
    from ultralytics import YOLO

    tracker = None
    detectors = {}
    for case, config in read_cases()["cases"].items():
        for target in config.get("targets", TARGETS):
            sequence = OUTPUT / f"{target}_{case}"
            destination = RUNS / name / sequence.name
            if (destination / "metrics.json").is_file():
                continue
            print(f"Starting {name} {sequence.name}", flush=True)
            faulthandler.dump_traceback_later(300, exit=True)
            weights = ROOT / ("results/detection/yolo26n_p2/weights/best.pt"
                              if target == "drone" else "yolo11n.pt")
            if tracker is None:
                tracker = create_tracker(name)
            if weights not in detectors:
                detectors[weights] = YOLO(str(weights))
            destination.parent.mkdir(parents=True, exist_ok=True)
            with TemporaryDirectory(dir=destination.parent) as tmp:
                stage = Path(tmp) / "run"
                args = SimpleNamespace(video=sequence / "input.mp4", weights=weights,
                                       prior=None, output=stage, tracker=name, interval=5,
                                       max_frames=10000, conf=0.25, warmup=2)
                replay(args, tracker, detectors[weights], [2 if target == "cart" else 0])
                truth = read_truth(sequence / "truth.jsonl")
                score = tracking(truth, stage / "frames.csv", 0.5, 3, 2)
                if score["missing_rows_as_no_box"]:
                    raise ValueError(f"Incomplete replay: {sequence}")
                (stage / "metrics.json").write_text(json.dumps(score, indent=2))
                os.rename(stage, destination)
            faulthandler.cancel_dump_traceback_later()
            print(f"Complete {name} {sequence.name}", flush=True)


if __name__ == "__main__":
    main(sys.argv[1])
