"""Rebuild all paired counts and audit candidate budgets from saved offline results."""
import json
import numpy as np
from scripts.plan_a_box_eval import box_iou, diagnose
from collections import Counter
from scripts.plan_a_region_score import ROOT,records,pairs,score


def localization(rows):
    # Freeze assignment before correction. Count only changed boxes with original overlap.
    measurements=[]
    for r in rows:
        for old,new in zip(r["before"],r["after"]):
            if not r["gt"] or old[:4]==new[:4]:
                continue
            overlaps=box_iou([old[:4]],r["gt"])[0]
            if overlaps.max()<=0:
                continue
            gt=r["gt"][overlaps.argmax()]
            boxes=np.array([old[:4],new[:4]],float)
            delta=boxes-np.asarray(gt)
            errors=np.linalg.norm((delta[:,:2]+delta[:,2:])/2,axis=1)
            measurements.append([*errors,*box_iou(boxes,[gt])[:,0]])
    if not measurements:
        return {"n":0}
    a=np.asarray(measurements)
    return dict(n=len(a),mean_center_px=a[:,:2].mean(axis=0).round(3).tolist(),
                mean_iou=a[:,2:].mean(axis=0).round(4).tolist(),
                worse_center=int(sum(a[:,1]>a[:,0]+1e-6)),worse_iou=int(sum(a[:,3]<a[:,2]-1e-6)))


def report(rows):
    result=score(rows)
    sizes=Counter()
    for r in rows:
        a,b=pairs(r["before"],r["gt"]),pairs(r["after"],r["gt"])
        for i,(x,y,u,v) in enumerate(r["gt"]):
            if min(u-x,v-y)<16:
                sizes.update(targets=1,before=int(i in a),after=int(i in b))
    result["short_side_lt16"]=sizes
    result["baseline_misses"]=Counter(diagnose(r["before"],g) for r in rows
                                      for i,g in enumerate(r["gt"]) if i not in pairs(r["before"],r["gt"]))
    result["changed_overlap"]=localization(rows)
    return result


def main():
    data={}
    keys={"dev":["development_local"],"nps_local":["check_local"],
          "fred":["check_holdout_extra_strict","check_remaining_strict"],
          "native":["residual"],"adjacent":["offset_residual"]}
    all_ids=set()
    for group,names in keys.items():
        rows=[r for name in names for r in records(ROOT/(name+".jsonl"))]
        ids={r["id"] for r in rows}
        assert len(ids)==len(rows)
        if group!="nps_local":
            assert not ids & all_ids
            all_ids.update(ids)
        data[group]=report(rows)
        if group=="fred":
            data["fred_existing_only"]=report([dict(r,after=r["after"][:len(r["before"])]) for r in rows])
        if group in ("native","adjacent"):
            for cap in (0,2):
                data[f"{group}_max{cap}"]=report([dict(r,after=r["before"]) if len(r["before"])>cap
                                                  else r for r in rows])
            for clip in sorted({r["group"] for r in rows}):
                data[f"{group}_{clip}"]=report([r for r in rows if r["group"]==clip])
    for name in ("passive_fred","passive","offset_passive"):
        data[name]=report(list(records(ROOT/(name+".jsonl"))))
    (ROOT/"summary.json").write_text(json.dumps(data,indent=2)+"\n")
    for name,r in data.items():
        print(name,r["before"],r["after"],r["targets"],r["unmatched_after"]-r["unmatched_before"],
              dict(r["short_side_lt16"]))


if __name__=="__main__":
    main()
