"""Validate completed streams before reporting latency and memory statistics."""
import json
import numpy as np
from scripts.plan_a_soak import OUT


def stats(x):
    return dict(n=len(x),p50=round(float(np.median(x)),2),p95=round(float(np.percentile(x,95)),2),
                maximum=round(max(x),2)) if len(x) else None


def analyze(data,samples):
    stamps=np.array(data["stamps"])
    count=data["decoded"]
    if len(stamps)!=count or not np.all(np.diff(stamps)>0) or samples[-1]["frames"]<count-24:
        raise ValueError("Incomplete playback")
    r3=data["r3"]
    idx=[r["index"] for r in r3]
    if not idx or idx!=sorted(set(idx)) or idx[-1]!=count-1:
        raise ValueError("Non-monotone or incomplete R3 output")
    probes=[r for r in data["observer"] if 'ms' in r]
    active=[r for r in samples if 0<r["frames"]<count and r["decoder"]>0]
    if len(active)<8:
        raise ValueError("Insufficient memory samples")
    mem={}
    for key in ["rss","decoder"]:
        x=[r[key]/2**20 for r in active]
        window=min(20,len(x)//3)
        early=float(np.median(x[window:2*window]))
        late=float(np.median(x[-window:]))
        mem[key]=dict(peak_mib=round(max(x),2),early_mib=round(early,2),late_mib=round(late,2),
                      delta_mib=round(late-early,2),window_s=window)
    return dict(decoded=count,seconds=round(float(stamps[-1]),2),consumed=len(idx),skipped=count-len(idx),
                gap_ms=stats(np.diff(stamps)*1000),compute_ms=stats([r['compute_ms'] for r in r3]),
                age_ms=stats([r['start_age_ms'] for r in r3]),memory=mem,
                fd_range=[min(r["fds"] for r in active),max(r["fds"] for r in active)],
                scheduled=len(range(4,count,8)) if data["cache"] else 0,completed=len(probes),
                probe_ms=stats([r["ms"] for r in probes]))


if __name__=="__main__":
    result={}
    for label in ('on','off'):
        data=json.loads((OUT/(label+'.json')).read_text())
        samples=list(map(json.loads,(OUT/(label+'_rss.jsonl')).read_text().splitlines()))
        result[label]=analyze(data,samples)
    (OUT/'soak_summary.json').write_text(json.dumps(result,indent=2))
    print(result)
