"""Test output confirmation without imposing a motion prerequisite or synthesizing boxes."""
from collections import deque
from itertools import product
import json
from scripts.field_candidate_consensus import OUTPUT, DEVELOPMENT, HOLDOUT
from scripts.public_joint_eval import box_iou
from scripts.tiny_uav_eval import WORK, FIXED, load_lines, score


def confirm(rows, *, evidence_frames, bypass, overlap):
    history = deque(maxlen=3)
    sequence = None
    results = []
    for row in rows:
        if row["sequence"] != sequence:
            history.clear()
            sequence = row["sequence"]
        timestamp = row["time_s"]
        while history and timestamp - history[0][0] > .25:
            history.popleft()
        boxes = [p for p in row["predictions"] if p[4] >= FIXED]
        evidence = [0] * len(boxes)
        for _, candidates in history:
            if not boxes or not candidates:
                continue
            iou = box_iou([p[:4] for p in boxes],[p[:4] for p in candidates])
            for index,support in enumerate(iou.max(axis=1)>=overlap):
                evidence[index] += bool(support)
        accepted = [p for p,n in zip(boxes,evidence) if p[4]>=bypass or n >= evidence_frames]
        results.append({**row,"predictions":accepted})
        history.append((timestamp, boxes))
    return results


def main():
    fred = load_lines(WORK/"evaluation/old_fred_outdoor.jsonl")
    develop = [r for r in fred if r["sequence"] in DEVELOPMENT]
    comparison = [r for r in fred if r["sequence"] in HOLDOUT]
    field=[]
    for path in sorted((WORK/"replay_prior_weight").glob("*.json")):
        field.extend(json.loads(path.read_text())["frames"]["fixed"])
    primary = score(develop,FIXED)
    trials=[]
    for frames,bypass,overlap in product((1,2),(.65,.75,.85,.95),(.2,.35,.5)):
        settings=dict(evidence_frames=frames,bypass=bypass,overlap=overlap)
        metrics=score(confirm(develop,**settings),FIXED)
        trials.append((settings,metrics))
    viable=[pair for pair in trials if pair[1]["tp"]>=primary["tp"]]
    if viable:
        settings,metrics=min(viable,key=lambda pair:pair[1]["fp"])
    else:
        # Disabled when working points cannot retain the development recall.
        settings=dict(evidence_frames=1,bypass=FIXED,overlap=.2)
        metrics=primary
    results={}
    for name,data in [("development",develop),("fred_other_sequences",comparison),("field",field)]:
        predicted=confirm(data,**settings)
        results[name]={}
        for label,records in [("baseline",data),("confirmed",predicted)]:
            results[name][label]=score([r for r in records if r["truth"] is not None],FIXED)
    out=dict(settings=settings,development=sorted(DEVELOPMENT),comparison=sorted(HOLDOUT),results=results,
             scope="Past detections only. True event duration and background identity are unavailable for sparse field truth.",
             criterion="Minimize unmatched predictions on developmental sequences while retaining the baseline target hits.")
    (OUTPUT/"temporal.json").write_text(json.dumps(out,indent=2))
    print({k:{label:(m["tp"],m["fp"]) for label,m in v.items()} for k,v in results.items()},flush=True)


if __name__=="__main__":
    main()
