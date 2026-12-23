import json
from pathlib import Path
import numpy as np


def percentiles(values):
    return [round(float(x),2) for x in np.percentile(values,[50,95])]


def summarize(rounds):
    if [r["cache"] for r in rounds]!=[False,True,True,False]:
        raise ValueError("Incomplete ABBA replay")
    out={}
    for enabled in [False,True]:
        selected=[r for r in rounds if r["cache"]==enabled]
        events=[r for trial in selected for r in trial["r3"]]
        probes=[r for trial in selected for r in trial["observer"] if "ms" in r]
        out["on" if enabled else "off"]=dict(
            decoded=[r["decoded"] for r in selected],
            consumed=[r["consumed"] for r in selected],
            first=[r["r3"][0]["index"] for r in selected],
            skipped=[r["skipped"] for r in selected],
            r3_ms=percentiles([r["compute_ms"] for r in events]),
            start_age_ms=percentiles([r["start_age_ms"] for r in events]),
            max_gap_ms=max(r["max_gap_ms"] for r in selected),
            scheduled=sum(len(range(4,r["decoded"],8)) for r in selected) if enabled else 0,
            completed=len(probes),observer_ms=percentiles([r["ms"] for r in probes]) if probes else None)
    return out


if __name__=="__main__":
    folder=Path("output/plan_a_contrast_20261215")
    for name in ["concurrent","shared_cpu","single_wakeup"]:
        path=folder/(name+".json")
        if path.exists():
            result=summarize(json.loads(path.read_text()))
            print(name,result)
            (folder/(name+"_summary.json")).write_text(json.dumps(result,indent=2))
