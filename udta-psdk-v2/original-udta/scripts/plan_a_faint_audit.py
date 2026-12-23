"""Review-only diagnostic points, separately scored against unmodified annotations."""
from math import dist
from collections import Counter
import json
import cv2
import numpy as np
from scripts.plan_a_contrast_data import OUT,PRIOR,ROOT,GROUPS,source_canvas
from scripts.plan_a_gap_score import center
from scripts.plan_a_faint import minimum


def inspect(n,rows,native=False):
    cap=cv2.VideoCapture(str(ROOT/"videos"/f"Clip_{n}.mov"))
    wanted={r["index"]:r for r in rows}
    last=None
    results=[]
    gallery=[]
    try:
        for i in range(max(wanted)+1):
            if not cap.grab():
                raise ValueError("Missing frame")
            if i not in wanted:
                continue
            ok,im=cap.retrieve()
            if not ok:
                raise ValueError("Decode failed")
            canvas,_,(l,t,u,v)=source_canvas(im,[])
            cue=minimum(canvas[t:v,l:u])
            pt=[cue[0]+l,cue[1]+t] if cue else None
            supported=bool(last and pt and dist(last,pt)<=24)
            last=pt
            gt=wanted[i]["gt"]
            distance=min((dist(center(b),pt) for b in gt),default=None) if pt else None
            inside=bool(pt and any(a<=pt[0]<=c and b<=pt[1]<=d for a,b,c,d in gt))
            results.append(dict(index=i,point=pt,supported=supported,negative=not gt,
                                distance=distance,inside=inside))
            if native:
                a,b,c,d=map(round,gt[0])
                x,y=a-42,max(0,b-26)
                tile=canvas[y:y+80,x:x+112].copy()
                gray=cv2.cvtColor(tile,cv2.COLOR_BGR2GRAY)
                high=cv2.addWeighted(gray,6,cv2.GaussianBlur(gray,(19,19),3.5),-6,130)
                panel=np.hstack([tile,cv2.cvtColor(high,cv2.COLOR_GRAY2BGR)])
                panel=cv2.resize(panel,None,fx=2,fy=2,interpolation=cv2.INTER_NEAREST)
                for o in (0,224):
                    cv2.rectangle(panel,(2*(a-x)+o,2*(b-y)),(2*(c-x)+o,2*(d-y)),(255,210,50))
                    if pt:
                        cv2.circle(panel,(2*(pt[0]-x)+o,2*(pt[1]-y)),10,(60,205,255) if supported else (210,210,210))
                cv2.putText(panel,str(i),(4,153),0,.45,(255,255,255))
                gallery.append(panel)
    finally:
        cap.release()
    if native:
        for k in range(0,36,12):
            page=np.vstack([np.hstack(gallery[j:j+3]) for j in range(k,k+12,3)])
            if not cv2.imwrite(str(OUT/f"visual_{520+k}.png"),page):
                raise ValueError("Write failed")
    return results


def score(rows):
    counts=Counter()
    for r in rows:
        p=bool(r["point"])
        s=r["supported"]
        near=r["distance"] is not None and r["distance"]<=8
        counts.update(frames=1,points=int(p),supported=int(s),inside=int(r["inside"]),
                      confirmed_inside=int(s and r["inside"]),near=int(near),confirmed_near=int(s and near),
                      negative=int(r["negative"]),alerts=int(p and r["negative"]),
                      repeated_alerts=int(s and r["negative"]))
    return counts


if __name__=="__main__":
    cv2.setNumThreads(1)
    rows=list(map(json.loads,(PRIOR.parent/"plan_a_dense_20261215/Clip_44.jsonl").read_text().splitlines()))
    details={"native":inspect(44,rows,True)}
    summary={"native":score(details["native"])}
    for group,windows in GROUPS.items():
        total=Counter()
        for n,start in windows:
            key=f"Clip_{n}_{start}"
            source=(OUT if group=="holdout" else PRIOR)/(key+".json")
            details[key]=inspect(n,json.loads(source.read_text()))
            total.update(score(details[key]))
        summary[group]=total
        print(group,total,flush=True)
    (OUT/"faint.json").write_text(json.dumps(dict(summary=summary,details=details),indent=2))
