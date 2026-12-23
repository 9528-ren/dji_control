"""Paired native-frame diagnostics for offline detector output. No interpolation."""
import argparse
import json
from math import dist, isfinite
from pathlib import Path
from scripts.plan_a_dense import OUT
from scripts.plan_a_extent import center, records
from scripts.plan_a_box_eval import pairs
from scripts.plan_a_range_check import stats


def proposals(row,previous,mode):
    raw=row["before"]
    if mode=="raw":
        return raw
    if mode=="single":
        return raw+[h[:4] for h in row["hints"][:1] if not raw and h[4]>=3]
    evidence=[] if previous is None else previous["before"]+[h for h in previous["hints"][:3] if h[4]>=2]
    def supported(b):
        return any(dist(center(b),center(p))<=24 for p in evidence)
    shown=[b for b in raw if b[4]>=.2 or previous is None or supported(b)]
    if mode=="persistent":
        # Compare motion peaks locally, even when unrelated clutter produced boxes.
        if previous and row["hints"] and previous["hints"]:
            peak=row["hints"][0]
            prior=previous["hints"][0]
            if (min(peak[4],prior[4])>=3 and dist(center(peak),center(prior))<=24
                    and all(dist(center(b),center(peak))>10 for b in raw)):
                shown.append(peak[:4])
    elif not raw:
        shown.extend(h[:4] for h in row["hints"][:1] if h[4]>=3 and supported(h))
    return shown


def run(rows,mode):
    prev=None
    streak={}
    longest=hits=total=unmatched=neg=alerts=0
    center_hits=gained=lost=0
    timeline=[]
    if not rows or not isfinite(rows[0]["fps"]) or rows[0]["fps"]<=0:
        raise ValueError("Invalid sequence")
    for r in rows:
        if prev and (r["index"]!=prev["index"]+1 or r["group"]!=prev["group"] or r["fps"]!=prev["fps"]):
            raise ValueError("Non-contiguous sequence")
        ids=r["ids"]
        if len(set(ids))!=len(ids) or len(ids)!=len(r["gt"]):
            raise ValueError("Invalid identities")
        boxes=proposals(r,prev,mode)
        matches=pairs(boxes,r["gt"])
        baseline=pairs(r["before"],r["gt"])
        gained+=len(matches.keys()-baseline.keys())
        lost+=len(baseline.keys()-matches.keys())
        hits+=len(matches)
        total+=len(ids)
        unmatched+=len(boxes)-len(matches)
        neg+=not ids
        alerts+=int(not ids and bool(boxes))
        streak={key:0 if j in matches else streak.get(key,0)+1 for j,key in enumerate(ids)}
        longest=max([longest,*streak.values()])
        # Diagnostic proximity only, unique assignment and separate from IoU hits.
        used=set()
        for d,i,j in sorted((dist(center(g),center(b)),i,j)
                            for i,g in enumerate(r["gt"]) for j,b in enumerate(boxes)):
            if d<=8 and ("g",i) not in used and ("b",j) not in used:
                used.update([("g",i),("b",j)])
                center_hits+=1
        timeline.append(dict(index=r["index"],missed=[k for k,v in streak.items() if v],
                             shown=len(boxes),hits=len(matches)))
        prev=r
    return dict(targets=total,gained=gained,lost=lost,hits=hits,center_within_8px=center_hits,unmatched=unmatched,
                negatives=neg,negative_alerts=alerts,longest_frames=longest,
                longest_ms=round(longest*1000/rows[0]["fps"],1),timeline=timeline)


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--folder",type=Path,default=OUT)
    p.add_argument("--count",type=int,default=36)
    args=p.parse_args()
    summary={}
    for name in ("Clip_40","Clip_10","Clip_48","Clip_44"):
        rows=list(records(args.folder/(name+".jsonl")))
        if len(rows)!=args.count or rows[0]["group"]!=name:
            raise ValueError("Incomplete replay "+name)
        result={mode:run(rows,mode) for mode in ("raw","single","confirmed","persistent")}
        result["timing"]={k:stats([r[k] for r in rows]) for k in ("detect_ms","extra_ms","total_ms")}
        result["fps"]=rows[0]["fps"]
        summary[name]=result
        print(name,[(m,r["targets"],r["hits"],r["center_within_8px"],r["unmatched"],r["longest_ms"])
                    for m,r in result.items() if m not in ("timing","fps")],result["timing"]["total_ms"])
    (args.folder/"continuity.json").write_text(json.dumps(summary,indent=2,allow_nan=False))


if __name__=="__main__":
    main()
