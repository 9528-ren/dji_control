"""Count extra review boxes independently of localization gains."""
from collections import Counter
import json
from scripts.plan_a_contrast_data import OUT,PRIOR,GROUPS
from scripts.plan_a_gap_score import pairs


def evaluate(rows,points,changes):
    result=Counter()
    old={r["frame"]:r["after"] for r in changes}
    for r,point in zip(rows,points,strict=True):
        if r["index"]!=point["index"]:
            raise ValueError("Source mismatch")
        if old.get(r["index"]) or not point["supported"]:
            continue
        x,y=point["point"]
        b=[x-7,y-5,x+7,y+5]
        match=pairs([b],r["gt"])
        result.update(added=1,gained=len(match),unmatched=1-len(match),negative=int(not r["gt"]))
    return result


if __name__=="__main__":
    cues=json.loads((OUT/"faint.json").read_text())["details"]
    cases=json.loads((OUT/"changes.json").read_text())
    results={}
    for group,windows in GROUPS.items():
        counts=Counter()
        for n,start in windows:
            key=f"Clip_{n}_{start}"
            source=(OUT if group=="holdout" else PRIOR)/(key+".json")
            results[key]=evaluate(json.loads(source.read_text()),cues[key],cases[key])
            counts.update(results[key])
        results[group]=counts
        print(group,counts)
    original=(PRIOR.parent/"plan_a_dense_20261215/Clip_44.jsonl").read_text().splitlines()
    results["native"]=evaluate(list(map(json.loads,original)),cues["native"],[])
    (OUT/"additional.json").write_text(json.dumps(results,indent=2))
