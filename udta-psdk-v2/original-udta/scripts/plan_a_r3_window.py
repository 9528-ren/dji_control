"""Export contiguous nominal 12 Hz replay for D/V diagnostics only, retaining sparse live anchors."""
import argparse
import json
from pathlib import Path
import tempfile
from scripts.check_plan_a_board import verify
from scripts.plan_a_r3_review_set import GROUPS


def extract(batch, run, first, last, output):
    jobs=json.loads(batch.read_text())
    if not jobs or any(j['group'] not in GROUPS or j['camera']!='wide_1x' for j in jobs):
        raise ValueError('D/V wide archives only')
    selected=[j for j in jobs if j['run_id']==run]
    if len(selected)!=1:
        raise ValueError('Expected one run')
    job=selected[0]
    root=batch.resolve().parent
    archive=root/job['archive']
    meta=json.loads((archive/'closed.json').read_text())
    if output.exists():
        raise FileExistsError(output)
    output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        dest=Path(temp)/'window'
        dest.mkdir(mode=0o700)
        result=verify(archive,root/job['field_log'],dest/'images',window=(first,last))
        with (archive/'index.jsonl').open() as src:
            anchors={r['seq']:r for r in map(json.loads,src) if r['event']=='work'}
        with (dest/'timeline.jsonl').open('x') as out:
            for seq in range(first,last+1):
                anchor=anchors.get(seq,{})
                row=dict(seq=seq,image=f'images/{seq:09d}.png',live_work=bool(anchor),
                         decoded_at_monotonic_ns=anchor.get('decoded_at_monotonic_ns'),
                         live_sha256=anchor.get('sha256'))
                print(json.dumps(row),file=out)
        result.update(run=run,source_sha256=meta['source_sha256'],board_id=meta['board_id'],
                      nominal_hz=12,window_frames=last-first+1,live_anchors=sum(first<=s<=last for s in anchors))
        (dest/'summary.json').write_text(json.dumps(result,indent=2))
        dest.rename(output)
    return result


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('batch',type=Path)
    parser.add_argument('run')
    parser.add_argument('first',type=int)
    parser.add_argument('last',type=int)
    parser.add_argument('output',type=Path)
    print(json.dumps(extract(**vars(parser.parse_args())),indent=2))
