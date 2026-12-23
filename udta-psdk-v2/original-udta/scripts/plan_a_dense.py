"""Read-only native-rate public video replay. No connection to flight hardware."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
from time import perf_counter
import zipfile
import cv2
from scripts.plan_a_holdout import MANIFEST, GuardedUav, source_canvas
from scripts.plan_a_residual import residual_candidates

OUT=Path("output/plan_a_dense_20261215")


def replay(folder, clip, first, count, guard, cadence=None):
    truth=defaultdict(list)
    with zipfile.ZipFile(folder/"Video_Annotation-v2.zip") as z:
        for line in z.read(f"Video_Annotation-v2/refined_gt/{clip}_refined.txt").splitlines():
            i,identity,x,y,w,h,conf,*_=map(float,line.split(b","))
            if conf>0:
                truth[int(i)-1].append((int(identity),[x,y,x+w,y+h]))
    cap=cv2.VideoCapture(str(folder/"videos"/(clip+".mov")))
    fps=cap.get(cv2.CAP_PROP_FPS)
    history={}
    try:
        if not fps>0:
            raise ValueError("No frame rate")
        rate=cadence or fps
        indices={first+round(j*fps/rate):j for j in range(-3,count)}
        if len(indices)!=count+3 or min(indices)<0:
            raise ValueError("Invalid sampling grid")
        for i in range(max(indices)+1):
            start=perf_counter()
            ok,im=cap.read()
            if not ok:
                raise ValueError(f"{clip}: decode failed at {i}")
            if i not in indices:
                continue
            canvas,gt,area=source_canvas(im,[box for _,box in truth[i]])
            l,t,u,v=area
            gray=cv2.cvtColor(canvas[t:v,l:u],cv2.COLOR_BGR2GRAY)
            j=indices[i]
            history[j]=gray
            history.pop(j-4,None)
            if i<first:
                continue
            ready=perf_counter()
            before,_=guard.detect(canvas,area) if guard is not None else ([],None)
            detected=perf_counter()
            hints,status=residual_candidates(gray,[history[j-1],history[j-3]])
            end=perf_counter()
            yield dict(group=clip,index=i if cadence is None else j,source_index=i,fps=rate,ids=[k for k,_ in truth[i]],gt=gt,
                       before=before,hints=[[x+l,y+t,a+l,b+t,s] for x,y,a,b,s in hints],
                       status=status,detect_ms=1000*(detected-ready),extra_ms=1000*(end-detected),
                       total_ms=1000*(end-start))
    finally:
        cap.release()


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("--folder",type=Path,default=MANIFEST.parent/"raw/nps")
    p.add_argument("--out",type=Path,default=OUT)
    p.add_argument("--manifest",type=Path,default=Path("output/vision_0247/manifest.json"))
    p.add_argument("--count",type=int,default=36)
    args=p.parse_args()
    cv2.setNumThreads(1)
    guard=GuardedUav(args.manifest,False)
    args.out.mkdir(exist_ok=True,parents=True)
    for clip,first in [("Clip_40",60),("Clip_10",60),("Clip_48",60),("Clip_44",520)]:
        with (args.out/(clip+".jsonl")).open("x") as f:
            for r in replay(args.folder,clip,first,args.count,guard):
                print(json.dumps(r),file=f,flush=True)
        print(clip,flush=True)
