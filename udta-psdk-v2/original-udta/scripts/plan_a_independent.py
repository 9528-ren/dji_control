"""Frozen offline ablation on entire held-out recordings, no changes to live output."""
from collections import Counter,defaultdict,deque
import argparse
import hashlib
import json
from math import dist
import zipfile
import cv2
from scripts.plan_a_external_clips import OUT,CLIPS
from scripts.plan_a_contrast_data import ROOT,PRIOR,OUT as OLD,GROUPS,source_canvas
from scripts.plan_a_contrast_score import adjust
from scripts.plan_a_gap_score import center,pairs
from scripts.plan_a_residual import residual_candidates


def filter_review(box,previous,area,energy,*,all_edges=False):
    if box is None:
        return None
    l,t,r,b=area
    x,y=center(box)
    if (all_edges or energy<7) and min(x-l,r-x,y-t,b-y)<48 and (previous is None or dist(center(previous),(x,y))>24):
        return None
    return box


def add(stats,gt,base,new):
    before=pairs([base] if base else [],gt)
    after=pairs([new] if new else [],gt)
    stats.update(frames=1,targets=len(gt),negative=int(not gt),before=len(before),after=len(after),
                 unmatched_before=int(bool(base))-len(before),unmatched_after=int(bool(new))-len(after),
                 alerts_before=int(not gt and bool(base)),alerts_after=int(not gt and bool(new)),
                 lost=len(before.keys()-after.keys()))


def test_old(all_edges=False):
    changes=json.loads((OLD/"changes.json").read_text())
    result={}
    for group,windows in GROUPS.items():
        stats=Counter()
        for n,start in windows:
            key=f"Clip_{n}_{start}"
            frames=json.loads(((OLD if group=="holdout" else PRIOR)/(key+".json")).read_text())
            table={r["frame"]:r["after"] for r in changes[key]}
            cap=cv2.VideoCapture(str(ROOT/"videos"/f"Clip_{n}.mov"))
            ok,im=cap.read()
            cap.release()
            if not ok:
                raise ValueError(key)
            _,_,area=source_canvas(im,[])
            prev=None
            for row in frames:
                base=table.get(row["index"])
                add(stats,row["gt"],base,filter_review(base,prev,area,row["profiles"]["uniform"]["hint"][4] if base else 0,all_edges=all_edges))
                prev=base
        result[group]=stats
    return result


def run(path,n,all_edges=False):
    labels=defaultdict(list)
    with zipfile.ZipFile(ROOT/"Video_Annotation-v2.zip") as z:
        for line in z.read(f"Video_Annotation-v2/refined_gt/Clip_{n}_refined.txt").splitlines():
            j,k,x,y,w,h,c,*_=map(float,line.split(b","))
            if c>0:
                labels[int(j)-1].append([x,y,x+w,y+h])
    cap=cv2.VideoCapture(str(path))
    fps=cap.get(cv2.CAP_PROP_FPS)
    count=int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    if fps<12 or count<=0:
        raise ValueError(path)
    frames=deque(maxlen=4)
    stats=Counter()
    prev=last=None
    rows=[]
    try:
        for i in range(count):
            if not cap.grab():
                raise ValueError(f"Short decode {path} {i}")
            if i!=round(len(rows)*fps/12):
                continue
            ok,image=cap.retrieve()
            if not ok:
                raise ValueError("Missing image")
            canvas,gt,area=source_canvas(image,labels[i])
            l,t,r,b=area
            gray=cv2.cvtColor(canvas,cv2.COLOR_BGR2GRAY)
            frames.append(gray[t:b,l:r])
            candidates,status=residual_candidates(frames[-1],[frames[-2],frames[-4]]) if len(frames)==4 else ([],"warmup")
            hint=candidates[0] if candidates else None
            base=None
            if hint and last and min(hint[4],last[4])>=3 and dist(center(hint),center(last))<=24:
                x,y=center(hint)
                x,y=x+l,y+t
                w,h=(10,8) if hint[4]>=24 else (7,5)
                patch=cv2.getRectSubPix(gray,(33,33),(x,y))
                base,_=adjust(patch,[x-w,y-h,x+w,y+h],hint[4])
            new=filter_review(base,prev,area,hint[4] if base else 0,all_edges=all_edges)
            add(stats,gt,base,new)
            rows.append(dict(index=i,gt=gt,base=base,new=new,status=status))
            prev,last=base,hint
    finally:
        cap.release()
    (OUT/(path.stem+("_rows.json" if all_edges else "_strong.json"))).write_text(json.dumps(rows))
    return stats


if __name__=="__main__":
    cv2.setNumThreads(1)
    parser=argparse.ArgumentParser()
    parser.add_argument("--all-edges",action="store_true")
    all_edges=parser.parse_args().all_edges
    old=test_old(all_edges)
    (OUT/("historical.json" if all_edges else "history_strong.json")).write_text(json.dumps(old,indent=2))
    print(old,flush=True)
    totals=Counter()
    result={}
    known={hashlib.sha256(f.read_bytes()).hexdigest() for f in (ROOT/'videos').glob("*.mov")}
    for n in CLIPS:
        path=OUT/"independent"/f"Clip_{n}.mov"
        if not path.is_file():
            raise FileNotFoundError(f"Run scripts.plan_a_external_clips first: {path}")
        digest=hashlib.sha256(path.read_bytes()).hexdigest()
        if digest in known or (ROOT/"videos"/path.name).exists():
            raise ValueError("Duplicate video")
        known.add(digest)
        stats=run(path,n,all_edges)
        totals.update(stats)
        result[path.stem]=stats
        print(n,stats,flush=True)
    result["total"]=totals
    (OUT/("external.json" if all_edges else "external_strong.json")).write_text(json.dumps(result,indent=2))
