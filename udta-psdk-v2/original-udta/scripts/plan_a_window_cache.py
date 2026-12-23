"""Offline lazy evaluation with five decoded frames. No labels enter Window."""
from collections import deque,Counter
from math import dist
from time import perf_counter
import json
import cv2
import numpy as np
from scripts.plan_a_gap_replay import ROOT,OUT,EXTRA,WINDOWS,FRESH,source_canvas,residual_candidates
from scripts.plan_a_gap_score import pairs,center


class Window:
    def __init__(self):
        self.frames=deque(maxlen=5)
        self.last=None
        self.prev=None
        self.calls=0

    def push(self,t,gray,query):
        if self.last is None or t!=self.last+1 or gray.shape!=self.frames[-1].shape:
            self.frames.clear()
            self.prev=None
        self.frames.append(gray)
        self.last=t
        if not query or len(self.frames)<5:
            self.prev=None
            return None
        now=self.peak(-1)
        prev=self.prev
        self.prev=now
        if not now or now[4]<3:
            return None
        if prev is None:
            prev=self.peak(-2)
        if not prev or prev[4]<3 or dist(center(now),center(prev))>24:
            return None
        if now[4]>=24:
            x,y=center(now)
            return [x-10,y-8,x+10,y+8]
        return now[:4]

    def peak(self,j):
        self.calls+=1
        boxes,_=residual_candidates(self.frames[j],[self.frames[j-1],self.frames[j-3]])
        return boxes[0] if boxes else []


def evaluate(n,first,grid,tag):
    name=f"Clip_{n}_{first}"
    rows=json.loads((OUT/(name+".json")).read_text())
    cap=cv2.VideoCapture(str(ROOT/"videos"/f"Clip_{n}.mov"))
    frames={r["index"]:r for r in rows}
    state=Window()
    output=[]
    try:
        for i in range(max(frames)+1):
            if not cap.grab():
                raise ValueError("Decode failure")
            if i not in frames:
                continue
            ok,im=cap.retrieve()
            if not ok:
                raise ValueError("Frame missing")
            canvas,_,(l,t,u,v)=source_canvas(im,[])
            gray=cv2.cvtColor(canvas[t:v,l:u],cv2.COLOR_BGR2GRAY)
            r=frames[i]
            query=r["t"] in grid
            start=perf_counter()
            b=state.push(r["t"],gray,query)
            elapsed=1000*(perf_counter()-start)
            if query:
                box=[b[0]+l,b[1]+t,b[2]+l,b[3]+t] if b else None
                matches=pairs([box] if box else [],r["gt"])
                clean=r["profiles"]["uniform"]["hint"]
                if box and (not clean or dist(center(box),center(clean))>1):
                    raise ValueError("Unexpected difference from full replay")
                output.append(dict(frame=i,t=r["t"],ms=elapsed,box=box,hits=len(matches),
                                   targets=len(r["gt"]),negative=not r["gt"]))
    finally:
        cap.release()
    return dict(group=tag,calls=state.calls,rows=output)


if __name__=="__main__":
    cv2.setNumThreads(1)
    plans=json.loads((OUT/"traces.json").read_text())
    data={}
    for tag,windows in [("development",EXTRA),("cross",WINDOWS),("fresh",FRESH)]:
        for n,first in windows:
            for mode in ("search","search2"):
                key=f"Clip_{n}_{first}_{mode}"
                data[key]=evaluate(n,first,plans[mode],tag)
        print(tag,flush=True)
    (OUT/"lazy.json").write_text(json.dumps(data,indent=2))
