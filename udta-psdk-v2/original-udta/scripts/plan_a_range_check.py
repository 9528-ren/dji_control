"""Offline width sensitivity and time-paired horizontal range evaluation. Never produces commands."""
import argparse
import csv
import json
import math
from pathlib import Path
import numpy as np


def stats(values):
    return dict(n=len(values),p50=float(np.median(values)) if values else None,
                p95=float(np.percentile(values,95)) if values else None)


def sensitivity(predictions, labels):
    truth = {r["frame"]:r["truth"] for r in labels if r["truth"]}
    errors, tiny = [], []
    seen = set()
    for p in predictions:
        key = p["frame"]
        if key in seen:
            raise ValueError("duplicate frame")
        seen.add(key)
        if key not in truth or not p["box"] or p.get("iou",0)<.5:
            continue
        (x,y,r,b), = truth[key]
        w = p["box"][2]-p["box"][0]
        if w <= 0 or r <= x:
            raise ValueError("invalid width")
        relative = abs((r-x)/w-1)
        errors.append(relative)
        if min(r-x,b-y)<16:
            tiny.append(relative)
    return dict(labeled=len(truth), missing_or_unmatched=len(truth)-len(errors),
                relative_inverse_width=stats(errors), tiny=stats(tiny))


def evaluate(rows):
    """Input is one row per predeclared time tick, already aligned after landing."""
    groups = {}
    for row in rows:
        key = (row["run_id"],row["leader"])
        if not key[0] or key[1] not in ("M4E","M400"):
            raise ValueError("invalid run or leader")
        t = int(row["tick_ms"])
        g = groups.setdefault(key,dict(ticks=0,missing_truth=0,missing_estimate=0,
                                        relative=[],near20_m=[],near20_ticks=0))
        if g["ticks"] and t != g["last"]+100:
            raise ValueError("Expected 100 ms grid, keep missing observations as empty cells")
        g["ticks"] += 1
        g["last"] = t
        if not row["truth_horizontal_m"]:
            g["missing_truth"] += 1
            continue
        actual = float(row["truth_horizontal_m"])
        if not math.isfinite(actual) or actual<=0:
            raise ValueError("bad ground truth")
        near = 17<=actual<=23
        g["near20_ticks"] += near
        if not row["estimate_horizontal_m"]:
            g["missing_estimate"] += 1
            continue
        estimate = float(row["estimate_horizontal_m"])
        if not math.isfinite(estimate) or estimate<=0:
            raise ValueError("bad estimate")
        error = abs(actual-estimate)
        g["relative"].append(error/actual)
        if near:
            g["near20_m"].append(error)
    if not groups:
        raise ValueError("empty input")
    return [dict(run_id=k[0],leader=k[1],ticks=g["ticks"],missing_truth=g["missing_truth"],
                 missing_estimate=g["missing_estimate"],near20_ticks=g["near20_ticks"],
                 coverage=len(g["relative"])/g["ticks"],relative=stats(g["relative"]),
                 near20_m=stats(g["near20_m"])) for k,g in groups.items()]


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("input",type=Path)
    p.add_argument("--labels",type=Path,help="With replay JSONL, compute inverse width sensitivity only")
    args = p.parse_args()
    with args.input.open() as f:
        if args.labels:
            result = sensitivity(map(json.loads,f),json.loads(args.labels.read_text()))
        else:
            result = evaluate(csv.DictReader(f))
    print(json.dumps(result,indent=2,allow_nan=False))
