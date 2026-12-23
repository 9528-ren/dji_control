"""Build a local annotation queue from verified A20 D/V work frames. Never open blind runs."""
import argparse
import json
import shutil
import tempfile
from pathlib import Path
from scripts.check_plan_a_board import verify

GROUPS = {'D01','D02','D03','D04','V01','V02'}


def prepare(batch, output, interval_ms=500):
    if type(interval_ms) is not int or interval_ms < 0:
        raise ValueError('Invalid sample interval')
    root=batch.resolve().parent
    jobs=json.loads(batch.read_text())
    if not isinstance(jobs,list) or not jobs:
        raise ValueError('Expected a nonempty list')
    output=output.resolve()
    if output.exists():
        raise FileExistsError(output)
    runs=set()
    assignments={}
    for job in jobs:
        if job['group'] not in GROUPS or job['leader'] not in ('M4E','M400') or job['camera']!='wide_1x':
            raise ValueError('Only wide D01–D04 and V01–V02 archives are permitted')
        if not job['site'].strip() or not job['run_id'].strip() or job['run_id'] in runs:
            raise ValueError('Missing site or duplicate run')
        runs.add(job['run_id'])
    for job in jobs:
        archive=root/job['archive']
        meta=json.loads((archive/'closed.json').read_text())
        split=job['group'][0]
        for key in [('site',job['site'].strip().casefold()),('source',meta['source_sha256'])]:
            if assignments.setdefault(key,split)!=split:
                raise ValueError('Site or source reused across D and V')
    output.parent.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        dest=Path(tmp)/'review'
        dest.mkdir(mode=0o700)
        plan=[]
        counts=[]
        for i,job in enumerate(jobs):
            archive=root/job['archive']
            field=root/job['field_log']
            meta=json.loads((archive/'closed.json').read_text())
            folder=dest/f'run_{i:03d}'
            queue=[]
            last=None
            with (archive/'index.jsonl').open() as stream:
                for r in map(json.loads,stream):
                    if r['event']!='work':continue
                    t=r['decoded_at_monotonic_ns']
                    if last is not None and t-last<interval_ms*1000000:continue
                    last=t
                    queue.append(dict(board_id=meta['board_id'],seq=r['seq'],pixel_sha256=r['sha256'],
                                      content_box=r['content_box'],image=f"images/{r['seq']:09d}.png"))
            if not queue:raise ValueError('Empty annotation queue')
            summary=verify(archive,field,folder/'images',{r['seq'] for r in queue})
            page=Path(__file__).with_name('plan_a_r3_review.html').read_text()
            payload=json.dumps(dict(run=job['run_id'],rows=queue),ensure_ascii=True).replace('<',r'\u003c')
            (folder/'index.html').write_text(page.replace('/*QUEUE*/',payload))
            plan.append(dict(job,archive=str(archive.resolve()),field_log=str(field.resolve()),
                             reviews=f'{folder.name}/review.jsonl'))
            counts.append(dict(run=job['run_id'],queued=len(queue),verified=summary))
        (dest/'batch.json').write_text(json.dumps(plan,indent=2,ensure_ascii=False))
        (dest/'verified.json').write_text(json.dumps(counts,indent=2,ensure_ascii=False))
        dest.rename(output)
    return counts


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('batch',type=Path)
    parser.add_argument('output',type=Path)
    parser.add_argument('--interval-ms',type=int,default=500)
    args=parser.parse_args()
    print(json.dumps(prepare(args.batch,args.output,args.interval_ms),indent=2))
