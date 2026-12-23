"""Fail on inconsistent lazy output, even if the aggregate counts happen to match."""
import json
from scripts.plan_a_gap_replay import OUT
from scripts.plan_a_range_check import stats


def main():
    data=json.loads((OUT/"lazy.json").read_text())
    reference=json.loads((OUT/"timeline.json").read_text())
    results={}
    for mode in ("search","search2"):
        rows=[]
        calls=0
        for name,methods in reference.items():
            actual=data[name+"_"+mode]
            queries=actual["rows"]
            expected=[f for f in methods[mode+"_lazy"]["frames"] if f["observed"]]
            for a,b in zip(queries,expected,strict=True):
                if (a["frame"],a["box"],a["hits"])!=(b["frame"],b["box"],len(b["hit_ids"])):
                    raise ValueError("Cache mismatch "+name)
            rows.extend(queries)
            calls+=actual["calls"]
        results[mode]=dict(windows=len(reference),queries=len(rows),motion_calls=calls,
                           hits=sum(r["hits"] for r in rows),targets=sum(r["targets"] for r in rows),
                           unmatched=sum(r["box"] is not None and not r["hits"] for r in rows),
                           query_ms=stats([r["ms"] for r in rows]))
    (OUT/"verification.json").write_text(json.dumps(results,indent=2))
    print(results)


if __name__=="__main__":
    main()
