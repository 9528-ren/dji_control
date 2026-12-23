"""Audit matching A20 recordings and per-aircraft coverage after collection."""
import argparse
import csv
import json
import math
from pathlib import Path
from scripts.check_plan_a_capture import check,frame_key
from scripts.plan_a_range_check import evaluate,stats


def coverage(rows):
    base=evaluate(rows)
    if len(base)!=1:
        raise ValueError("Use one run and leader per archive")
    result=base[0]
    errors=[]
    eligible=unknown=0
    for row in rows:
        if not row["leader_speed_mps"]:
            unknown+=1
            continue
        speed=float(row["leader_speed_mps"])
        if not math.isfinite(speed) or speed<0:
            raise ValueError("Invalid ground speed")
        if not row["truth_horizontal_m"]:
            continue
        actual=float(row["truth_horizontal_m"])
        if 5<=speed<=6 and 17<=actual<=23:
            eligible+=1
            if row["estimate_horizontal_m"]:
                errors.append(abs(float(row["estimate_horizontal_m"])-actual))
    result.update(speed_missing=unknown,at_speed_ticks=eligible,
                  at_speed_coverage=len(errors)/eligible if eligible else None,
                  at_speed_error_m=stats(errors))
    return result


def timing(rows,keys):
    seen=set()
    samples=[]
    for r in rows:
        if r.get("event")!="frame" or frame_key(r) not in keys:
            continue
        key=frame_key(r)
        if key in seen:
            raise ValueError("Duplicate board frame")
        seen.add(key)
        ms=float(r["compute_ms"])
        if not math.isfinite(ms) or ms<0:
            raise ValueError("Invalid board time")
        samples.append(ms)
    if not keys or seen!=keys:
        raise ValueError("Incomplete board timing")
    return stats(samples)


def paired_capture(rc,field,archive):
    from scripts.check_plan_a_board import verify
    result=check(rc,[field],True,True)
    if result["issues"]:
        raise ValueError(str(result["issues"]))
    board=verify(archive,field)
    identity=json.loads((archive/"closed.json").read_text())["board_id"]
    with (archive/"index.jsonl").open() as f:
        keys={(identity,r["seq"],r["decoded_at_monotonic_ns"]) for r in map(json.loads,f) if r["event"]=="work"}
    import zipfile
    with zipfile.ZipFile(rc) as z, z.open(result["session"]) as f:
        for r in map(json.loads,f):
            if r.get("event")=="frame" and any(
                v["start_ns"]<=r["elapsed_ns"]<=v["end_ns"] for v in result["recordings"]
            ) and frame_key(r["detail"]) not in keys:
                raise ValueError("RC frame outside board archive")
    with field.open() as f:
        compute=timing(map(json.loads,f),keys)
    return dict(rc=result,board=board,compute_ms=compute)


def audit(item,root):
    rc,field,archive,ticks=(root/item[k] for k in ("rc_zip","field_log","archive","ticks"))
    result=paired_capture(rc,field,archive)
    with ticks.open() as f:
        metrics=coverage(list(csv.DictReader(f)))
    return dict(result,metrics=metrics)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("manifest",type=Path)
    path=p.parse_args().manifest
    entries=json.loads(path.read_text())
    for key in ("archive","rc_zip","ticks"):
        if len({(path.parent/e[key]).resolve() for e in entries})!=len(entries):
            raise ValueError("Duplicate input "+key)
    runs=[audit(e,path.parent) for e in entries]
    if len({r["metrics"]["run_id"] for r in runs})!=len(runs):
        raise ValueError("Duplicate run")
    present={r["metrics"]["leader"] for r in runs if r["metrics"]["at_speed_error_m"]["n"]}
    print(json.dumps(dict(runs=runs,missing_at_speed=sorted({"M4E","M400"}-present)),indent=2,allow_nan=False))
