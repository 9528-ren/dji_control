"""Check whether the NPS checkpoint can verify uncertain detections from the field checkpoint."""
import json
from itertools import product
from pathlib import Path
import numpy as np
from scripts.public_joint_eval import box_iou
from scripts.tiny_uav_eval import WORK as PREVIOUS, load_lines, score

OUTPUT = Path(__file__).resolve().parents[1] / "output/guarded_focus_20261208"
DEVELOPMENT = {"12", "34", "80", "129"}
HOLDOUT = {"114", "154", "223"}


def pair(name):
    first = load_lines(PREVIOUS/"evaluation"/f"old_{name}.jsonl")
    second = load_lines(PREVIOUS/"evaluation"/f"new_{name}.jsonl")
    result = []
    for old,new in zip(first,second,strict=True):
        assert old["id"]==new["id"] and old["truth"]==new["truth"]
        overlaps = box_iou([p[:4] for p in old["predictions"]], [p[:4] for p in new["predictions"]])
        evidence = [
            max((box[4] for box,iou in zip(new["predictions"],scores) if iou >= .35),default=0.)
            for scores in overlaps
        ]
        result.append((old,evidence))
    return result


def verify(paired, upper, lower, verifier):
    return [{**row,"predictions":[box for box, confidence in zip(row["predictions"], evidence)
              if box[4]>=upper or (box[4]>=lower and confidence>=verifier)]}
            for row,evidence in paired]


def main():
    OUTPUT.mkdir(exist_ok=True)
    fred = pair("fred_outdoor")
    develop = [(r,e) for r,e in fred if r["sequence"] in DEVELOPMENT]
    holdout = [(r,e) for r,e in fred if r["sequence"] in HOLDOUT]
    baseline = score([r for r,_ in develop],.55)
    trials = []
    for upper,lower,verifier in product((.55,.65,.75,.85),(.25,.35,.45,.55),(.1,.25,.4,.55)):
        metrics = score(verify(develop,upper,lower,verifier),0.)
        trials.append(dict(upper=upper,lower=lower,verifier=verifier,metrics=metrics))
    viable = [trial for trial in trials if trial["metrics"]["tp"]>=baseline["tp"]]
    selected = min(viable,key=lambda trial:(trial["metrics"]["fp"],-trial["metrics"]["tp"]))
    policy = dict(development=sorted(DEVELOPMENT),comparison=sorted(HOLDOUT),baseline_threshold=.55,overlap_iou=.35,
                  selected=selected,selection="Minimize unmatched predictions while preserving developmental matches. Original scale boxes retained.",
                  scope="Cached matched-score diagnostic. Both model passes already computed independently. Timing for the combination was not measured.")
    (OUTPUT/"consensus_policy.json").write_text(json.dumps(policy,indent=2))
    results={}
    for name,items in [('development',develop),('fred_other_sequences',holdout),('field',pair('field')),('nps_test',pair('nps_test'))]:
        results[name]=dict(baseline=score([r for r,_ in items],.55),
                            verification=score(verify(items,selected["upper"],selected["lower"],selected["verifier"]),0.))
    (OUTPUT/"consensus.json").write_text(json.dumps(results,indent=2))
    print({k:{label:(m["tp"],m["fp"]) for label,m in v.items()} for k,v in results.items()})


if __name__=="__main__":
    main()
