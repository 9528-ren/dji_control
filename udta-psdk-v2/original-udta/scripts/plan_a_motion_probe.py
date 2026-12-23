"""Offline temporal candidate experiment on archived FRED frames. Previous images only."""
from collections import Counter
import json
from pathlib import Path
from time import perf_counter
import argparse

import cv2
import numpy as np

from scripts.plan_a_box_eval import ROOT, pairs, records, source_canvas, box_iou

FRED = Path("/media/stafff/data2/UDTA_training/small_hardneg_20261208_r2/prepared/test_manifest.jsonl")


def align(previous, current):
    a,b = [cv2.pyrDown(i) for i in (previous,current)]
    pts = cv2.goodFeaturesToTrack(a,250,.012,12)
    if pts is None or len(pts)<20:
        return None
    q,ok,err = cv2.calcOpticalFlowPyrLK(a,b,pts,None)
    good = ((ok==1)&(err<18)).ravel()
    if good.sum()<20:
        return None
    src, dst = pts[good].reshape(-1,2)*2, q[good].reshape(-1,2)*2
    m, inliers = cv2.estimateAffinePartial2D(src,dst,ransacReprojThreshold=2.5)
    if m is None or inliers.sum()<20 or inliers.mean()<.55:
        return None
    spread = np.ptp(src[inliers.ravel()>0],axis=0)
    if np.min(spread/np.array(current.shape[::-1])) < .3:
        return None
    if not .90 < np.linalg.det(m[:,:2]) < 1.1:
        return None
    aligned = cv2.warpAffine(previous,m,current.shape[::-1],borderValue=0)
    valid = cv2.warpAffine(np.full_like(previous,255),m,current.shape[::-1])==255
    diff = cv2.absdiff(aligned,current)
    diff[~valid]=0
    return diff


def motion(current,past):
    diffs = [align(old,current) for old in past]
    if len(diffs)!=2 or any(v is None for v in diffs):
        return [],"registration"
    d=cv2.min(*diffs)
    mask = (d>=18).astype(np.uint8)
    if mask.mean()>.025:
        return [],"clutter"
    grown=cv2.dilate(mask,np.ones((7,7),np.uint8))
    _,_,stats,_=cv2.connectedComponentsWithStats(grown)
    found=[]
    for x,y,w,h,_ in stats[1:]:
        if min(w,h)<10 or max(w,h)>110 or max(w,h)>4*min(w,h):
            continue
        crop=d[y:y+h,x:x+w]
        values=crop[crop>=18]
        if len(values)<24 or len(values)<.04*w*h:
            continue
        score=float(values.sum()/np.sqrt(w*h))
        found.append([int(x),int(y),int(x+w),int(y+h),score])
    return sorted(found,key=lambda b:-b[4]),"ok"


def remaining():
    from deployment.rc_plus2.board.guarded_uav import GuardedUav
    seen={r["i"] for name in ("holdout","holdout_extra")
          for r in records(Path("output/vision_0248")/(name+".jsonl"))}
    guard=GuardedUav(Path("output/vision_0247/manifest.json"),False)
    for r in records(Path("output/field_engineering_20261209/public_test_stock_s_zoom1280.jsonl")):
        if r["source"]!="FRED" or r["id"] in seen:
            continue
        frame,gt,area=source_canvas(cv2.imread(r["image"]),r["truth"])
        yield dict(i=r["id"],gt=gt,raw=guard.detect(frame,area)[0])


def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--remaining",action="store_true")
    args=parser.parse_args()
    cv2.setNumThreads(1)
    meta={(r["sequence_id"],r["frame_index"]):r for r in records(FRED)}
    for name in (("remaining",) if args.remaining else ("holdout","holdout_extra")):
        with (ROOT/(name+"_motion.jsonl")).open("w") as out:
            for r in (remaining() if args.remaining else records(Path("output/vision_0248")/(name+".jsonl"))):
                _,_,seq,idx=r["i"].split("_")
                imgs=[]
                for delay in (0,3,6):
                    if (seq,int(idx)-delay) not in meta:
                        break
                    source=meta[seq,int(idx)-delay]
                    canvas,_,area=source_canvas(cv2.imread(source["image"]),[])
                    l,t,u,v=area
                    imgs.append(cv2.cvtColor(canvas[t:v,l:u],cv2.COLOR_BGR2GRAY))
                start=perf_counter()
                new,status=motion(imgs[0],imgs[1:])
                elapsed=1000*(perf_counter()-start)
                boxes=[[x+l,y+t,a+l,b+t,s] for x,y,a,b,s in new]
                out.write(json.dumps(dict(id=r["i"],group=seq,gt=r["gt"],before=r["raw"],
                                          boxes=boxes,status=status,ms=elapsed))+"\n")
                out.flush()


if __name__=="__main__":
    main()
