"""Offline paired evaluation and diagnostics for small candidate refinement."""
import argparse
from collections import Counter
import json
from time import perf_counter
from pathlib import Path

import cv2
import numpy as np
import torch
from scripts.plan_a_box_fit import net, patch, tensor
from scripts.plan_a_holdout import MANIFEST, ROOT, records, source_canvas
from deployment.rc_plus2.board.guarded_uav import box_iou

OLD = Path("output/plan_a_review_20261215")


def infer(im, area, boxes, predict):
    # Independent crops. Never change the score, proposal count, or identity.
    left,top,right,bottom = area
    inputs, lookup = [], {}
    for i,(x,y,u,v,_) in enumerate(boxes):
        w,h = u-x,v-y
        if min(w,h)<4 or max(w,h)>64:
            continue
        cx,cy = (x+u)*.5,(y+v)*.5
        for s in (2.5,3.5):
            side = max(20.,max(w,h)*s)
            if min(cx-left,cy-top,right-cx,bottom-cy) < side*.5:
                continue
            l,t = int(cx-side/2),int(cy-side/2)
            crop = im[t:int(cy+side/2)+1, l:int(cx+side/2)+1]
            a = patch(cv2.cvtColor(crop,cv2.COLOR_BGR2GRAY), cx-l,cy-t,side)
            lookup.setdefault(i,[]).append((len(inputs),side))
            inputs.extend((a,cv2.flip(a,1)))
    out = {}
    if inputs:
        y = predict(tensor(inputs))
        for i, offsets in lookup.items():
            estimates = []
            for j,side in offsets:
                estimates.extend([side*y[j],side*y[j+1]*np.array([-1,1,1,1])])
            out[i] = np.mean(estimates,axis=0).tolist()
    return out


def refine(boxes, predictions, weight, center, limit=.35):
    result = []
    for i,b in enumerate(boxes):
        if i not in predictions:
            result.append(b)
            continue
        x,y,r,t,score=b
        w,h = r-x,t-y
        dx,dy,a,c = predictions[i]
        if not np.isfinite([dx,dy,a,c]).all() or min(a,c)<3 or abs(dx)>.25*w or abs(dy)>.25*h:
            result.append(b)
            continue
        cx,cy=(x+r)/2+dx*center,(y+t)/2+dy*center
        nw=w+weight*max(-limit*w,min(limit*w,a-w))
        nh=h+weight*max(-limit*h,min(limit*h,c-h))
        result.append([cx-nw/2,cy-nh/2,cx+nw/2,cy+nh/2,score])
    return result


def pairs(boxes, gt):
    hits = {}
    ious = box_iou([b[:4] for b in boxes],gt)
    for j in range(len(boxes)):
        for k in ious[j].argsort()[::-1]:
            if ious[j,k]>=.5 and int(k) not in hits:
                hits[int(k)] = j
                break
    return hits


def diagnose(boxes, g):
    if not boxes:
        return "no_overlap"
    a = np.array([b[:4] for b in boxes])
    overlaps = box_iou(a,[g])[:,0]
    if overlaps.max()<=0:
        return "no_overlap"
    b = a[overlaps.argmax()]
    gc = (np.array(g[:2])+g[2:])*.5
    half = (b[2:]-b[:2])*.5
    if box_iou([np.r_[gc-half,gc+half]],[g])[0,0]>=.5:
        return "center_or_conflict"
    return "scale_or_mixed"


def evaluate(rows, weight, center):
    stats = {}
    details = []
    for row in rows:
        group = row["group"]
        boxes, gt = row["boxes"]["r3"],row["gt"]
        adjusted = refine(boxes,row["pred"],weight,center)
        a,b = pairs(boxes,gt),pairs(adjusted,gt)
        counts = stats.setdefault(group,Counter())
        counts.update(frames=1,targets=len(gt),predictions=len(boxes),before=len(a),after=len(b),
                      gained=len(b.keys()-a.keys()),lost=len(a.keys()-b.keys()),
                      negative_frames=int(not gt),negative_alerts=int(not gt and bool(boxes)))
        for k,g in enumerate(gt):
            if k not in a:
                counts[diagnose(boxes,g)] += 1
        details.append(dict(id=row["id"],group=group,gt=gt,before=boxes,after=adjusted,
                            recovered=sorted(b.keys()-a.keys()),lost=sorted(a.keys()-b.keys()),
                            ms=row["refine_ms"]))
    return stats, details


def load_rows(holdout):
    sources = [ROOT/"holdout.jsonl"] if holdout else [OLD/"search.jsonl",OLD/"extra/search.jsonl"]
    paths = {r["id"]:r["image"] for r in records(MANIFEST)}
    for name in ("guard_border_predictions","public_guard"):
        paths.update({r["id"]:r["image"] for r in records(Path("output/field_adapt_20261209_r3")/(name+".jsonl"))})
    for source in sources:
        for row in records(source):
            im,_,area=source_canvas(cv2.imread(paths[row["id"]]),[])
            yield im,area,row


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--holdout",action="store_true")
    p.add_argument("--weight",type=float,default=.75)
    p.add_argument("--center",type=float,default=.5)
    args = p.parse_args()
    torch.set_num_threads(1)
    cv2.setNumThreads(1)
    model = net().eval()
    model.load_state_dict(torch.load(ROOT/"local_16.pt",map_location="cpu",weights_only=True))
    rows = []
    with torch.inference_mode():
        for im,area,row in load_rows(args.holdout):
            start=perf_counter()
            row["pred"]=infer(im,area,row["boxes"]["r3"],lambda x:model(x).numpy())
            row["refine_ms"]=round((perf_counter()-start)*1000,3)
            rows.append(row)
    if not args.holdout:
        for weight in (.5,.75,1):
            for center in (0,.5,1):
                stats,_=evaluate(rows,weight,center)
                print(weight,center,{k:(v["after"],v["lost"]) for k,v in stats.items()})
    stats,details=evaluate(rows,args.weight,args.center)
    print(stats)
    label = "test" if args.holdout else "dev"
    (ROOT/(label+".jsonl")).write_text("".join(json.dumps(d)+"\n" for d in details))
    (ROOT/(label+".json")).write_text(json.dumps(dict(weight=args.weight,center=args.center,stats=stats),indent=2))


if __name__=="__main__":
    main()
