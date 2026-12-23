"""Offline comparisons on source frames sampled with recorded board sequence gaps."""
from collections import defaultdict
from pathlib import Path
from time import perf_counter
import json
import zipfile
import cv2
from scripts.plan_a_dense import OUT as PRIOR, MANIFEST, source_canvas,residual_candidates
from scripts.plan_a_motion_check import WINDOWS
from scripts.plan_a_spot import spots

OUT=Path("output/plan_a_gaps_20261215")
ROOT=MANIFEST.parent/"raw/nps"
STARTS={"tracking":236,"search":2825,"search2":7776}
FRESH=[(n,10) for n in (1,3,7,13,17,20,28,32,36,50)]+[(n,210) for n in (3,17,20,36)]
EXTRA=[(44,520),(10,1200),(40,1200),(48,120),(5,1050),(24,600),(44,660)]


def sample(rows,start,count=36):
    k=next(i for i,r in enumerate(rows) if r["seq"]==start)
    part=rows[k:k+count]
    if len(part)!=count:
        raise ValueError("Short trace")
    for a,b in zip(part,part[1:]):
        if (a["board_id"]!=b["board_id"] or b["seq"]<=a["seq"] or
                b["seq"]-a["seq"]!=1+b["diagnostics"]["source_skipped_frames"]):
            raise ValueError("Invalid gap")
    return [r["seq"]-start for r in part if r["seq"]-start<count]


def traces():
    path=Path(json.loads((PRIOR/"history.json").read_text())["source"])
    rows=[r for r in map(json.loads,path.read_text().splitlines()) if r["event"]=="frame"]
    return {"uniform":list(range(36)),**{k:sample(rows,i) for k,i in STARTS.items()}}


def replay(n,first,plans):
    clip=f"Clip_{n}"
    labels=defaultdict(list)
    with zipfile.ZipFile(ROOT/"Video_Annotation-v2.zip") as z:
        for line in z.read(f"Video_Annotation-v2/refined_gt/{clip}_refined.txt").splitlines():
            i,k,x,y,w,h,score,*_=map(float,line.split(b","))
            if score>0:
                labels[int(i)-1].append((int(k),[x,y,x+w,y+h]))
    cap=cv2.VideoCapture(str(ROOT/"videos"/(clip+".mov")))
    fps=cap.get(cv2.CAP_PROP_FPS)
    if fps<12:
        raise ValueError("Invalid video")
    ticks={first+round(j*fps/12):j for j in range(36)}
    frames={}
    results=[]
    try:
        for i in range(max(ticks)+1):
            if not cap.grab():
                raise ValueError(f"Cannot decode {clip} {i}")
            if i not in ticks:
                continue
            ok,im=cap.retrieve()
            if not ok:
                raise ValueError("Missing sample")
            t=ticks[i]
            canvas,gt,(l,y,u,v)=source_canvas(im,[b for _,b in labels[i]])
            color=canvas[y:v,l:u]
            frames[t]=cv2.cvtColor(color,cv2.COLOR_BGR2GRAY)
            start=perf_counter()
            cues=[[x+l,b+y,s] for x,b,s in spots(color)]
            ms=(perf_counter()-start)*1000
            r=dict(t=t,index=i,gt=gt,ids=[k for k,_ in labels[i]],spots=cues,spot_ms=ms,profiles={})
            cache={}
            for name,grid in plans.items():
                if t not in grid:
                    continue
                j=grid.index(t)
                if j<3:
                    r["profiles"][name]=dict(status="warmup",hint=None,ms=0)
                    continue
                key=grid[j-1],grid[j-3]
                if key not in cache:
                    start=perf_counter()
                    boxes,status=residual_candidates(frames[t],[frames[z] for z in key])
                    elapsed=(perf_counter()-start)*1000
                    hint=None
                    if boxes:
                        x,b,a,c,s=boxes[0]
                        hint=[x+l,b+y,a+l,c+y,s]
                    cache[key]=dict(status=status,hint=hint,ms=elapsed)
                r["profiles"][name]=cache[key]
            results.append(r)
    finally:
        cap.release()
    return results


if __name__=="__main__":
    OUT.mkdir(exist_ok=True,parents=True)
    cv2.setNumThreads(1)
    plans=traces()
    print(plans,flush=True)
    (OUT/"traces.json").write_text(json.dumps(plans))
    import sys
    for n,start in (FRESH if "--fresh" in sys.argv else EXTRA+WINDOWS):
        data=replay(n,start,plans)
        (OUT/f"Clip_{n}_{start}.json").write_text(json.dumps(data,allow_nan=False))
        print(n,start,flush=True)
