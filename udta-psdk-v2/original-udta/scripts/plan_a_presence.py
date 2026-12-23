"""Offline evidence audit. A proposal never renews identity after loss."""
import argparse
from collections import Counter
import json
import math
from pathlib import Path
from deployment.rc_plus2.board.r3_review import Review,overlap
from deployment.rc_plus2.board.r3_review_hint import ReviewHint,AnchoredHint


def grade(box,truth):
    if truth is None:
        return 'unknown'
    if not truth:
        return 'false' if box is not None else 'empty'
    if box is None:
        return 'missing'
    return 'hit' if any(overlap(box,b)>=.5 for b in truth) else 'wrong'


def audit(rows,seed,delay_ms=0.,retry=False):
    if not math.isfinite(delay_ms) or delay_ms<0:
        raise ValueError('Invalid delay')
    # Relative seconds avoid comparing large Unix timestamps at the timeout boundary.
    origin=seed['time_s']
    strict=Review()
    strict.select(seed['frame'],0.)
    hints=ReviewHint()
    anchored=AnchoredHint()
    counts={key:Counter() for key in ['tracker','independent','locked','hint','anchored']}
    events=[]
    first_loss=None
    last_retry=-10
    prev=0.
    last=seed['frame']
    for k,r in enumerate(rows,1):
        t=r['t']-origin
        i=r['frame']
        if not math.isfinite(t) or t<=prev or i<=last or list(r['area'])!=seed['content']:
            raise ValueError('Sequence, time or canvas mismatch')
        now=t+delay_ms/1000
        boxes=r['boxes']
        repeated=False
        if retry and not boxes and k-last_retry>=5 and r.get('retry') is not None:
            boxes=r['retry']
            repeated=True
            last_retry=k
        args=(i,t,now,r['pred'],boxes,r['area'])
        result=strict.evaluate(*args)
        if strict.lost and first_loss is None:
            first_loss=i
        hint=hints.update(t,result)
        # Probe geometric support even after loss, never routed to the locked state.
        separate=Review()
        separate.select(last,t-1e-6)
        single=separate.evaluate(*args)
        observation=dict(tracker=r['pred'],independent=single['box'],locked=result['box'],hint=hint,anchored=anchored.update(t,result))
        labels={key:grade(box,r['truth']) for key,box in observation.items()}
        for key,value in labels.items():
            counts[key][value]+=1
        events.append(dict(frame=i,t=t,reason=result['reason'],lost=strict.lost,
                           retry=repeated,grades=labels,support=single['box'] is not None,
                           locked=result['box'] is not None,hint=hint is not None))
        prev,last=t,i
    if not events:
        raise ValueError('No observations')
    summary=dict(delay_ms=delay_ms,retry=retry,n=len(events),first_loss=first_loss,counts=counts,
                 retries=sum(e['retry'] for e in events),reasons=Counter(e['reason'] for e in events))
    return summary,events


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('evidence',type=Path)
    p.add_argument('manifest',type=Path)
    p.add_argument('--events',type=Path)
    p.add_argument('--delay-ms',type=float,default=0.)
    p.add_argument('--retry',action='store_true')
    a=p.parse_args()
    seed=json.loads(a.manifest.read_text())[0]
    with a.evidence.open() as src:
        summary,events=audit(map(json.loads,src),seed,a.delay_ms,a.retry)
    if a.events:
        with a.events.open('x') as out:
            for row in events:
                print(json.dumps(row),file=out)
    print(json.dumps(summary,indent=2))
