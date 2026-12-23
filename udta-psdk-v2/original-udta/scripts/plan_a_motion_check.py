"""Isolate the added hints on different intervals, with detector disabled throughout."""
import json
import argparse
import cv2
from scripts.plan_a_continuity import run
from scripts.plan_a_dense import OUT,replay,MANIFEST

WINDOWS=[(10,600),(40,600),(48,750),(5,600),(24,1200),(44,150),
         (40,450),(48,450),(24,450),(44,450)]


if __name__=="__main__":
    cv2.setNumThreads(1)
    p=argparse.ArgumentParser()
    p.add_argument("--cadence",type=int,choices=[12])
    rate=p.parse_args().cadence
    counts={}
    folder=OUT/("motion_12fps" if rate else "motion_only")
    folder.mkdir(parents=True,exist_ok=True)
    for clip,first in WINDOWS:
        name=f"Clip_{clip}"
        rows=list(replay(MANIFEST.parent/"raw/nps",name,first,36,None,rate))
        key=f"{name}_{first}"
        (folder/(key+".jsonl")).write_text("".join(json.dumps(r)+"\n" for r in rows))
        counts[key]={}
        for mode in ["single","persistent"]:
            d=run(rows,mode)
            d.pop("timeline")
            counts[key][mode]=d
            print(key,mode,d["targets"],d["hits"],d["unmatched"],flush=True)
    (folder/"summary.json").write_text(json.dumps(counts,indent=2))
