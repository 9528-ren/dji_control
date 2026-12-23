"""Paced H.264 replay through LatestInput with no device or publication API."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import subprocess
from time import monotonic,sleep
from types import SimpleNamespace
import cv2
import numpy as np
from deployment.rc_plus2.board.field_server import LatestInput,clear_preview_padding
from scripts.plan_a_holdout import GuardedUav
from scripts.plan_a_window_cache import Window

OUT=Path("output/plan_a_contrast_20261215")


class Paced:
    def __init__(self,stream):
        self.stream=stream
        self.stamps=[]

    def read(self,n):
        data=self.stream.read(n)
        if not data:
            return data
        if len(data)!=n:
            raise ValueError("Truncated decode")
        if self.stamps:
            sleep(max(0,self.stamps[0]+len(self.stamps)/12-monotonic()))
        self.stamps.append(monotonic())
        return data

    def __enter__(self):
        return self

    def __exit__(self,*args):
        self.stream.close()


def inspect(window):
    start=monotonic()
    state=Window()
    regions=[]
    for j,(i,frame,ts) in enumerate(window):
        image,area=clear_preview_padding(frame)
        regions.append(area)
        if area!=regions[0]:
            return dict(index=i,reset=True)
        l,t,u,b=area
        gray=cv2.cvtColor(image[t:b,l:u],cv2.COLOR_BGR2GRAY)
        state.push(i,gray,j==4)
    return dict(index=i,ms=(monotonic()-start)*1000,age_ms=(monotonic()-ts)*1000)


def observer(source):
    after=-1
    events=[]
    while True:
        frame=source.get(after,lambda:True)
        if not frame:
            return events
        i=frame[0]
        after=i
        if i>=4 and (i-4)%8==0:
            snapshot=source.decoded_snapshot(i)
            events.append(inspect(snapshot) if snapshot else dict(index=i,expired=True))


def trial(path,model,enable):
    results=[]
    launcher=Path("deployment/rc_plus2/board/live_mop_source.sh")
    with path.open("rb") as f,subprocess.Popen(["bash",str(launcher),"--capture-stdin"],
            stdin=f,stdout=subprocess.PIPE) as proc,ThreadPoolExecutor(1) as pool:
        stream=Paced(proc.stdout)
        source=LatestInput(None,SimpleNamespace(stdout=stream),cache_decoded=enable)
        job=pool.submit(observer,source) if enable else None
        after=-1
        while True:
            frame=source.get(after,lambda:True)
            if not frame:
                break
            i,_,raw,ts=frame
            after=i
            start=monotonic()
            im,area=clear_preview_padding(raw)
            boxes,_=model.detect(im,area)
            results.append(dict(index=i,start_age_ms=(start-ts)*1000,compute_ms=(monotonic()-start)*1000,
                                boxes=len(boxes)))
        probes=job.result() if job else []
        if proc.wait() or not results:
            raise ValueError("Replay failure")
    n=len(stream.stamps)
    return dict(cache=enable,decoded=n,consumed=len(results),skipped=n-len(results),
                max_gap_ms=float(max(np.diff(stream.stamps))*1000),r3=results,observer=probes)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("path",type=Path)
    args=p.parse_args()
    if not args.path.is_file():
        p.error("Local file required")
    cv2.setNumThreads(1)
    OUT.mkdir(exist_ok=True,parents=True)
    guard=GuardedUav(Path("output/vision_0247/manifest.json"),False)
    guard.detect(np.zeros((960,1280,3),np.uint8),(0,0,1280,960))
    rounds=[]
    for enabled in (False,True,True,False):
        data=trial(args.path,guard,enabled)
        rounds.append(data)
        (OUT/"concurrent.json").write_text(json.dumps(rounds,indent=2))
        print(enabled,data["decoded"],data["consumed"],len(data["observer"]),flush=True)
