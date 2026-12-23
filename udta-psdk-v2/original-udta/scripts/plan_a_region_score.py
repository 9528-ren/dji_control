"""Score frozen offline proposals separately from locks. Input is stored detector output."""
import argparse
from collections import Counter
import json
from time import perf_counter
import numpy as np
from scripts.plan_a_box_eval import ROOT, load_rows, records, pairs, diagnose, box_iou
from scripts.plan_a_review_regions import local_region, hints, review


def score(rows):
    stats=Counter()
    times=[]
    for row in rows:
        g,src,dst=row["gt"],row["before"],row["after"]
        a,b=pairs(src,g),pairs(dst,g)
        times.append(row["ms"])
        stats.update(frames=1,targets=len(g),before=len(a),after=len(b),
                     missed_before=len(g)-len(a),missed_after=len(g)-len(b),
                     gained=len(b.keys()-a.keys()),lost=len(a.keys()-b.keys()),
                     unmatched_before=len(src)-len(a),unmatched_after=len(dst)-len(b),
                     negative_frames=int(not g),negative_before=int(not g and bool(src)),
                     negative_after=int(not g and bool(dst)))
        for k in b.keys()-a.keys():
            stats["recovered_"+diagnose(src,g[k])] += 1
        if row.get("status")=="registration":
            stats["registration_skip"] += 1
    return dict(stats,median_ms=round(float(np.median(times)),3),
                p95_ms=round(float(np.percentile(times,95)),3))


def local(holdout):
    for im,area,r in load_rows(holdout):
        old=r["boxes"]["r3"]
        start=perf_counter()
        info=[local_region(im,area,box) for box in old]
        ms=1000*(perf_counter()-start)
        yield dict(id=r["id"],group=r["group"],gt=r["gt"],before=old,
                   after=[x[0] for x in info],reasons=[x[1] for x in info],ms=ms)


def temporal(name,strict=False):
    for r in records(ROOT/(name+"_motion.jsonl")):
        orig=r["before"]
        if strict:
            revised,hint=review(orig,r["boxes"],(0,120,1280,840))
            output=revised+([hint] if hint else [])
        else:
            output=orig+hints(r["boxes"],orig,(0,120,1280,840))
        yield dict(id=r["id"],group=r["group"],gt=r["gt"],before=orig,after=output,
                   status=r["status"],ms=r["ms"])


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--test",action="store_true")
    args=p.parse_args()
    split="check" if args.test else "development"
    batches={"local":list(local(args.test))}
    for name in (("holdout_extra","remaining") if args.test else ("holdout",)):
        batch=list(temporal(name))
        assert len(batch)=={"holdout":35,"holdout_extra":21,"remaining":126}[name]
        batches[name]=batch
        batches[name+"_strict"]=list(temporal(name,True))
    summary={}
    for name,batch in batches.items():
        tag=split+"_"+name
        summary[tag]={g:score([r for r in batch if r["group"]==g]) for g in sorted({r["group"] for r in batch})}
        summary[tag]["total"]=score(batch)
        print(tag,summary[tag]["total"])
        (ROOT/(tag+".jsonl")).write_text("".join(json.dumps(r)+"\n" for r in batch))
    (ROOT/(split+"_results.json")).write_text(json.dumps(summary,indent=2)+"\n")


if __name__=="__main__":
    main()
