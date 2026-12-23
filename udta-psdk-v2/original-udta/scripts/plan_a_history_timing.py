"""Measure the historical board log only, independent of the new offline path."""
from collections import defaultdict
import argparse
import json
from pathlib import Path
from scripts.plan_a_range_check import stats


def summarize(rows):
    by_scope=defaultdict(list)
    for r in rows:
        if r.get("event")=="frame" and r.get("mode")=="live":
            key="/".join([r["detector_profile"],r["detector_scope"],r["state"]])
            by_scope[key].append(r)
    return {k:dict(compute_ms=stats([r["compute_ms"] for r in group]),
                   uav_ms=stats([r["diagnostics"]["uav_ms"] for r in group if "uav_ms" in r["diagnostics"]]),
                   skipped=sum(r["diagnostics"]["source_skipped_frames"] for r in group))
            for k,group in by_scope.items()}


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("log",type=Path)
    path=p.parse_args().log
    with path.open() as f:
        print(json.dumps(dict(source=str(path),profiles=summarize(map(json.loads,f))),indent=2))
