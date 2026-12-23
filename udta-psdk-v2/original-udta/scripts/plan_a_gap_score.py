"""Paired scoring at observed ticks and over the full elapsed 12 Hz grid."""
from collections import Counter
import json
from math import dist
from scripts.plan_a_gap_replay import OUT,EXTRA,WINDOWS,FRESH
from scripts.plan_a_extent import center
from scripts.plan_a_box_eval import pairs


def spot_box(spots):
    if not spots:
        return None
    x,y,z=spots[0]
    ratio=z/max(3,spots[1][2] if len(spots)>1 else 3)
    if z>=9 and ratio>=1.2:
        w,h=12,11
    elif z>=6 and ratio>=1.65:
        w,h=7,5
    else:
        return None
    return [x-w,y-h,x+w,y+h]


def motion(rows,t,profile):
    if t==0:
        return None
    data=rows[t]["profiles"][profile]
    prev=next((r["profiles"][profile] for r in reversed(rows[:t]) if profile in r["profiles"]),None)
    if not prev:
        return None
    a,b=data["hint"],prev["hint"]
    if a and b and min(a[4],b[4])>=3 and dist(center(a),center(b))<=24:
        return a[:4]
    return None


def compare(rows,profile,method):
    if len(rows)!=36 or any(r["t"]!=i or len(r["gt"])!=len(r["ids"]) or
                             len(set(r["ids"]))!=len(r["ids"]) for i,r in enumerate(rows)):
        raise ValueError("Corrupt replay")
    counts=Counter()
    timeline=[]
    streak={}
    for t,r in enumerate(rows):
        observed=profile in r["profiles"]
        gt=r["gt"]
        base=motion(rows,t,profile) if observed else None
        box=base
        if observed:
            if method in ("limited","cached","extent","lazy"):
                source="uniform" if method in ("cached","lazy") else profile
                box=motion(rows,t,source)
                if box:
                    peak=r["profiles"][source]["hint"]
                    if peak[4]>=24:
                        x,y=center(box)
                        box=[x-10,y-8,x+10,y+8]
                elif method in ("limited","cached") and r["spots"] and r["spots"][0][2]>=9:
                    box=spot_box(r["spots"])
            if method=="buffered":
                box=motion(rows,t,"uniform")
            if method in ("spot","combined","buffered") and (box is None or method=="spot"):
                box=spot_box(r["spots"])
        hits=pairs([box] if box else [],gt)
        old=pairs([base] if base else [],gt)
        near=box is not None and any(dist(center(box),center(b))<=8 for b in gt)
        counts.update(ticks=1,observed=int(observed),targets=len(gt),visible=len(gt)*observed,
                      hits=len(hits),near=int(near),unmatched=int(box is not None and not hits),
                      negative=int(observed and not gt),alerts=int(not gt and box is not None),
                      gained=len(hits.keys()-old.keys()),lost=len(old.keys()-hits.keys()))
        streak={k:0 if i in hits else streak.get(k,0)+1 for i,k in enumerate(r["ids"])}
        counts["longest_ticks"]=max([counts["longest_ticks"],*streak.values()])
        timeline.append(dict(frame=r["index"],observed=observed,box=box,hit_ids=[r["ids"][i] for i in hits]))
    return dict(counts),timeline


def main():
    groups={"development":EXTRA,"cross":WINDOWS}
    if all((OUT/f"Clip_{c}_{i}.json").exists() for c,i in FRESH):
        groups["fresh"]=FRESH
    plans=json.loads((OUT/"traces.json").read_text())
    details={}
    summary={}
    for group,windows in groups.items():
        for clip,start in windows:
            name=f"Clip_{clip}_{start}"
            rows=json.loads((OUT/(name+".json")).read_text())
            details[name]={}
            for profile,grid in plans.items():
                if [r["t"] for r in rows if profile in r["profiles"]]!=grid:
                    raise ValueError("Profile mismatch")
                for method in ("motion","spot","combined","buffered","limited","cached","extent","lazy"):
                    score,frames=compare(rows,profile,method)
                    key=profile+"_"+method
                    details[name][key]=dict(score=score,frames=frames)
                    total=summary.setdefault(group+"_"+key,Counter())
                    total.update({k:v for k,v in score.items() if k!="longest_ticks"})
                    total["max_ticks"]=max(total["max_ticks"],score["longest_ticks"])
    (OUT/"summary.json").write_text(json.dumps(summary,indent=2))
    (OUT/"timeline.json").write_text(json.dumps(details))
    for name,r in details.items():
        print(name,*[(r[k]["score"]["hits"],r[k]["score"]["near"],r[k]["score"]["unmatched"])
                    for k in ("uniform_motion","uniform_combined","search_combined","search2_combined")])


if __name__=="__main__":
    main()
