"""Score pre-registered 100 ms visible windows from same-clock, offline test records."""
from collections import defaultdict
from pathlib import Path
import argparse
import json
import math


def percentile(values):
    return sorted(values)[math.ceil(.95*len(values))-1] if values else None


def number(value):
    if type(value) not in (int,float) or not math.isfinite(value) or value<0:
        raise ValueError('Invalid time or metric')
    return value


def score(rows):
    rows=sorted(rows,key=lambda x:number(x['tick_ms']))
    if not rows:
        raise ValueError('Empty window')
    start=rows[0]['tick_ms']
    seen=set()
    decisions=[]
    ages=[]
    ranges=[]
    near=[]
    speeds=[]
    failures=defaultdict(int)
    prior_capture=-1
    for i,r in enumerate(rows):
        tick=number(r['tick_ms'])
        if tick!=start+i*100:
            raise ValueError('Duplicate or missing 100 ms tick')
        if r.get('visible') is not True:
            raise ValueError('Provide one uninterrupted visible window')
        if r.get('state') not in ('missing','supported','reselect','prediction'):
            raise ValueError('Unknown state')
        if r['state']!='supported':
            failures[r['state']]+=1
            continue
        if r.get('identity_ok') is not True:
            failures['wrong_or_unknown_identity']+=1
            continue
        if r.get('source_clock_synced') is not True or r.get('independent_detection') is not True:
            failures['clock_or_evidence_missing']+=1
            continue
        key=(r['board_id'],r['seq'])
        if not key[0] or type(key[1])!=int or key[1]<0:
            raise ValueError('Invalid observation key')
        capture,decision=number(r['capture_ms']),number(r['decision_ms'])
        if not tick<=decision<tick+100 or capture>decision:
            raise ValueError('Clock or tick mismatch')
        if key in seen or capture<=prior_capture:
            failures['duplicate_or_late']+=1
            continue
        seen.add(key)
        prior_capture=capture
        age=decision-capture+number(r['uncertainty_ms'])
        ages.append(age)
        if age>150:
            failures['expired']+=1
            continue
        iou=number(r['iou'])
        if not .5<=iou<=1:
            failures['localization']+=1
            continue
        decisions.append(decision)
        if r.get('range_m') is not None and r.get('truth_m') is not None:
            truth=number(r['truth_m'])
            if truth<=0:
                raise ValueError('Bad range truth')
            error=abs(number(r['range_m'])-truth)
            ranges.append(error/truth)
            if 17<=truth<=23:
                near.append(error)
        if r.get('radial_error_mps') is not None:
            speeds.append(number(r['radial_error_mps']))
    intervals=[y-x for x,y in zip(decisions,decisions[1:])]
    edges=[start]+decisions+[start+100*len(rows)]
    gap=max(y-x for x,y in zip(edges,edges[1:]))
    n=len(rows)
    coverage=len(decisions)/n
    hz=len(decisions)*10/n
    return dict(ticks=n,valid=len(decisions),coverage=coverage,valid_tick_hz=hz,
                interval_p95_ms=percentile(intervals),age_p95_ms=percentile(ages),max_gap_ms=gap,
                failures=dict(failures),range_n=len(ranges),relative_p95=percentile(ranges),
                near_n=len(near),near_p95_m=percentile(near),speed_n=len(speeds),radial_p95_mps=percentile(speeds),
                coverage_ok=coverage>=.95 and not failures.get('wrong_or_unknown_identity'),
                timing_ok=bool(intervals and hz>=10 and gap<=300 and percentile(intervals)<=150 and percentile(ages)<=150),
                range_ok=bool(len(ranges)==n and near and percentile(near)<=2 and percentile(ranges)<=.10),
                radial_ok=bool(len(speeds)==n and percentile(speeds)<=.8))


def evaluate(path):
    groups=defaultdict(list)
    with path.open() as f:
        for r in map(json.loads,f):
            k=(r['leader'],r['run_id'],r['window'],r['speed_bin'])
            if k[0] not in ('M4E','M400') or k[3] not in (5,6):
                raise ValueError('Unsupported leader or speed bin')
            groups[k].append(r)
    present={(k[0],k[3]) for k in groups}
    return dict(windows=[dict(key=k,metrics=score(rows)) for k,rows in groups.items()],
                missing=[(m,v) for m in ('M4E','M400') for v in (5,6) if (m,v) not in present],
                scope='offline_visible_ticks_only')


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('jsonl',type=Path)
    print(json.dumps(evaluate(parser.parse_args().jsonl),indent=2,allow_nan=False))
