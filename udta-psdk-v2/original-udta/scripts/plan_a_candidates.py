"""Reproducible offline search experiment. No device, tracking or model updates."""
import argparse
from collections import Counter
import json
from pathlib import Path
from time import perf_counter

import cv2
from deployment.rc_plus2.board.guarded_uav import GuardedUav, box_iou, source_canvas, suppress


def records(path):
    with path.open() as f:
        for line in f:
            yield json.loads(line)


def dataset(manifest, extra=False):
    if extra:
        rows = sorted((r for r in records(manifest) if r.get("sequence_id")=="Clip_5"
                       and r.get("split")=="val"), key=lambda r:r["frame_index"])
        for r in rows[::15]:
            im, labels, area = source_canvas(cv2.imread(r["image"]), r["boxes"])
            yield "Clip_5", r["id"], im, area, labels, None
        return
    old = Path("output/field_adapt_20261209_r3")
    for name, table in [("public", "public_guard"), ("far", "guard_border_predictions")]:
        images = {r["id"]: r["image"] for r in records(old/(table+".jsonl"))}
        for r in records(Path("output/vision_0247")/(name+"_final.jsonl")):
            frame, _, area = source_canvas(cv2.imread(images[r["i"]]), [])
            yield name, r["i"], frame, area, r["gt"], r["b"]
    for r in records(manifest):
        name = r.get("sequence_id")
        if name not in ("Clip_24","Clip_44") or r.get("split") != "val":
            continue
        i = r["frame_index"]
        if not (595<=i<=765 if name=="Clip_24" else 520<=i<=585):
            continue
        im, labels, area = source_canvas(cv2.imread(r["image"]), r["boxes"])
        yield name, r["id"], im, area, labels, None


def measure(boxes, labels):
    used = set()
    rank = []
    for i, box in enumerate(boxes):
        if not labels:
            break
        scores = box_iou([box[:4]], labels)[0]
        for j in scores.argsort()[::-1]:
            if scores[j] >= .5 and int(j) not in used:
                used.add(int(j))
                rank.append(i+1)
                break
    return dict(frames=1, targets=len(labels), hits=len(used), top3=sum(i<=3 for i in rank),
                unmatched=len(boxes)-len(used), negative_shown=int(not labels and bool(boxes)),
                negative_frames=int(not labels))


def rank_audit(paths):
    totals = {}
    for path in paths:
        for row in records(path):
            group = totals.setdefault(row["group"], {})
            b = row["boxes"]
            variants = dict(first=b["r3"][:1], two=b["r3"][:2], all=b["r3"],
                            union_secondary=suppress(b["r3"]+b["secondary"],.45)[:8])
            for name, boxes in variants.items():
                group.setdefault(name,Counter()).update(measure(boxes,row["gt"]))
    return totals


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--extra", action="store_true")
    parser.add_argument("--rank", action="store_true", help="Re-score existing main and extra JSONL")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    if args.rank:
        result = rank_audit([args.output/"search.jsonl", args.output/"extra/search.jsonl"])
        (args.output/"rank.json").write_text(json.dumps(result,indent=2))
        return
    cv2.setNumThreads(1)
    model = GuardedUav(Path("output/vision_0247/manifest.json"),False)
    totals = {}
    with (args.output/"search.jsonl").open("w") as out:
        for group, uid, frame, area, labels, baseline in dataset(args.manifest, args.extra):
            profiles, cost = {}, {}
            for name, engine in zip(("primary","secondary","public"), [*model.heads, model.verifier]):
                start = perf_counter()
                boxes = engine.predict_batch([frame])[0]
                cost[name] = round((perf_counter()-start)*1000,2)
                profiles[name] = suppress([b for b in boxes if b[4] >= .05],.45)[:8]
            if baseline is None:
                t = perf_counter()
                baseline = model.detect(frame, area)[0]
                cost["r3"] = round((perf_counter()-t)*1000,2)
            profiles["r3"] = baseline
            profiles["review"] = suppress(baseline + profiles["public"], .45)[:8]
            for name, boxes in profiles.items():
                totals.setdefault(group, {}).setdefault(name, Counter()).update(measure(boxes, labels))
            out.write(json.dumps(dict(group=group,id=uid,gt=labels,boxes=profiles,ms=cost))+"\n")
            out.flush()
    (args.output/"search_summary.json").write_text(json.dumps(totals, indent=2)+"\n")


if __name__ == "__main__":
    main()
