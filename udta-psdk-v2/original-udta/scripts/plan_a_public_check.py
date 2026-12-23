"""Offline stress checks on cached public labels. No training or flight outputs."""
import argparse
import itertools
import json
from pathlib import Path
import tempfile

import cv2
from deployment.rc_plus2.board.guarded_uav import GuardedUav, box_iou, source_canvas
from deployment.rc_plus2.board.letrack_runtime import ExportedLETrack
from scripts.plan_a_replay import infer, after_confirmation, score


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    cv2.setNumThreads(1)
    base = Path("output/vision_0247")
    models = Path("output/deployment/field_vision_models")
    guard = GuardedUav(base/"manifest.json", False)
    result = {}
    for name in ("far", "public", "external"):
        with (base/f"{name}_final.jsonl").open() as f:
            records = list(map(json.loads, f))
        sole = [r for r in records if len(r["b"]) == 1]
        result[name] = dict(samples=len(records), negatives=sum(not r["gt"] for r in records),
                            sole=len(sole), sole_negative=sum(not r["gt"] for r in sole),
                            sole_matched=sum(bool(r["gt"]) and bool(box_iou(
                                r["gt"], [r["b"][0][:4]]).max() >= .5) for r in sole))
    with args.manifest.open() as f:
        clips = [r for r in map(json.loads, f) if r["split"] == "val" and
                 r["sequence_id"] in ("Clip_24", "Clip_44")]
    for name in ("Clip_24", "Clip_44"):
        rows = sorted((r for r in clips if r["sequence_id"] == name), key=lambda r:r["frame_index"])
        # Longest contiguous single annotated ID, fixed before running inference.
        groups = itertools.groupby(enumerate(rows), lambda pair:
                                   (pair[1]["target_ids"], pair[1]["frame_index"]-5*pair[0]))
        selected = max(([r for _, r in g] for (ids, _), g in groups if len(ids)==1), key=len)
        with tempfile.TemporaryDirectory() as tmp:
            inputs, labels = [], {}
            for r in selected:
                im, truth, area = source_canvas(cv2.imread(r["image"]), r["boxes"])
                path = Path(tmp)/(str(r["frame_index"])+".png")
                if not cv2.imwrite(str(path), im):
                    raise IOError(path)
                inputs.append(dict(file=path.name, frame=r["frame_index"],
                                   time_s=r["timestamp_s"], content=area))
                labels[r["frame_index"]] = truth
            runtime = ExportedLETrack(models/"letrack_cold.onnx", models/"letrack_warm.onnx", False)
            records = list(infer(inputs, Path(tmp), guard, runtime, 0, shadow=True))
            proposal = next((p for p in records if p["stage"]=="proposal"), None)
            entry = dict(first=inputs[0]["frame"], last=inputs[-1]["frame"], total=len(rows),
                         selected=len(inputs), proposal_frame=None, seed_iou=None)
            if proposal:
                entry["proposal_frame"] = proposal["frame"]
                entry["seed_iou"] = float(box_iou(labels[proposal["frame"]],
                                                   [proposal["candidates"][0][:4]]).max())
            out = list(after_confirmation(records, .3))
            entry["score"] = score(out, labels)
            (args.output/f"{name}.jsonl").write_text("".join(json.dumps(p)+"\n" for p in out))
            result[name] = entry
            print(name, entry, flush=True)
    (args.output/"public_check.json").write_text(json.dumps(result, indent=2)+"\n")


if __name__ == "__main__":
    main()
