"""Bind manual annotations to decoded board pixels. T archives are never unpacked here."""
import argparse
import json
from pathlib import Path
from scripts.check_plan_a_board import verify
from scripts.plan_a_r3_dataset import digest,prepare
from scripts.plan_a_r3_review_set import GROUPS


def ingest(batch,work):
    jobs=json.loads(batch.read_text())
    if not jobs:
        raise ValueError('No flights')
    for job in jobs:
        if job['group'] not in GROUPS or job['leader'] not in ('M4E','M400'):
            raise ValueError('Only development and validation archives')
        if job['camera']!='wide_1x':
            raise ValueError('Unexpected camera')
    work=work.resolve()
    work.mkdir(parents=True,exist_ok=False)
    root=batch.resolve().parent
    with (work/'reviewed.jsonl').open('x') as out,(work/'audit.jsonl').open('x') as log:
        for i,job in enumerate(jobs):
            archive=root/job['archive']
            export=work/f'frames_{i:03d}'
            reviews=(root/job['reviews']).read_text().splitlines()
            wanted={json.loads(row)['seq'] for row in reviews}
            if not wanted or len(wanted)!=len(reviews):
                raise ValueError('Empty or duplicate reviews')
            summary=verify(archive,root/job['field_log'],export,wanted)
            meta=json.loads((archive/'closed.json').read_text())
            with (archive/'index.jsonl').open() as f:
                index={x['seq']:x for x in map(json.loads,f) if x['event']=='work'}
            selected=set()
            for label in map(json.loads,reviews):
                seq=label['seq']
                r=index[seq]
                if (seq in selected or meta['board_id']!=label['board_id']
                        or r['sha256']!=label['pixel_sha256']):
                    raise ValueError('Duplicate or mismatched review')
                selected.add(seq)
                path=export/f'{seq:09d}.png'
                record={k:job[k] for k in ['group','leader','run_id','site','camera']}
                record.update({k:label[k] for k in ['seq','board_id','reviewer','reviewed','boxes','state','pixel_sha256']})
                record.update(source_id=meta['source_sha256'],content_box=r['content_box'],
                              decoded_ns=r['decoded_at_monotonic_ns'],image=str(path),sha256=digest(path))
                print(json.dumps(record),file=out)
            print(json.dumps(dict(run=job['run_id'],selected=len(selected),archive=summary)),file=log)
    prepare(work/'reviewed.jsonl',work/'dataset')


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('batch',type=Path)
    parser.add_argument('work',type=Path)
    args=parser.parse_args()
    ingest(args.batch,args.work)
