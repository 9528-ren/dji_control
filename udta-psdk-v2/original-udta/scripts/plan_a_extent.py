"""Compare offline overlays. Freeze detector center and suppress unverified extras."""
from pathlib import Path
import json
import numpy as np
from scripts.plan_a_localization_report import report
from scripts.plan_a_region_score import ROOT,records
from scripts.plan_a_dense import OUT


def center(box):
    return ((box[0]+box[2])/2,(box[1]+box[3])/2)


def size_only(old,proposal,area):
    if old==proposal:
        return old
    x,y=center(old)
    l,t,r,b=area
    w=min((proposal[2]-proposal[0])/2,x-l,r-x)
    h=min((proposal[3]-proposal[1])/2,y-t,b-y)
    if min(w,h)<=0:
        return old
    return [x-w,y-h,x+w,y+h,old[4]]


def review_only(row,area,threshold=0):
    # Local shrink needs a strong detection. Motion expansion already has support.
    revised=[]
    for old,new in zip(row["before"],row["after"],strict=False):
        if threshold=="wide":
            if old[4]<.2 and max(old[2]-old[0],old[3]-old[1])>64:
                continue
        elif old[4]<threshold:
            continue
        if new[2]-new[0]<old[2]-old[0] and old[4]<.5:
            new=old
        revised.append(size_only(old,new,area))
    if len(row["before"])>len(row["after"]):
        raise ValueError("Missing source boxes")
    return dict(row,after=revised)


def audit40():
    from scripts.plan_a_box_eval import box_iou,diagnose
    details=[]
    for name in ("residual","offset_residual"):
        for r in records(ROOT/(name+".jsonl")):
            if r["group"]!="Clip_40":
                continue
            for gt in r["gt"]:
                bs=[b[:4] for b in r["before"]]
                overlaps=box_iou(bs,[gt])[:,0] if bs else []
                info=dict(id=r["id"],gt=gt,reason=diagnose(r["before"],gt))
                if max(overlaps,default=0)>0:
                    best=bs[int(np.argmax(overlaps))]
                    info.update(box=best,center_px=float(np.linalg.norm(np.subtract(center(gt),center(best)))),
                                ratio=[(best[i+2]-best[i])/(gt[i+2]-gt[i]) for i in (0,1)])
                details.append(info)
    return details


def main():
    OUT.mkdir(exist_ok=True,parents=True)
    audit=audit40()
    (OUT/"annotations.json").write_text(json.dumps(audit,indent=2))
    print("center quantiles",np.percentile([r["center_px"] for r in audit if "box" in r],[50,90]))
    summary={}
    for name,files in {"development":["development_local"],"nps":["check_local"],
                       "fred":["check_holdout_extra_strict","check_remaining_strict"]}.items():
        rows=[r for f in files for r in records(ROOT/(f+".jsonl"))]
        area=(0,120,1280,840) if name=="fred" else (0,0,1280,960)
        for cut in (0,.1,.2,"wide"):
            batch=[review_only(r,area,cut) for r in rows]
            # Filtering changes row indices. Compare geometry only for unfiltered boxes.
            result=report(batch)
            if cut:
                del result["changed_overlap"]
            key=f"{name}_{cut}"
            summary[key]=result
            print(key,*[result[s] for s in ("before","after","lost","unmatched_after","negative_after")],
                  result.get("changed_overlap",""))
            if not cut:
                (OUT/(name+".jsonl")).write_text("".join(json.dumps(r)+"\n" for r in batch))
                for group in sorted({r["group"] for r in batch}):
                    summary[key+"_"+group]=report([r for r in batch if r["group"]==group])
    (OUT/"extent.json").write_text(json.dumps(summary,indent=2))


if __name__=="__main__":
    main()
