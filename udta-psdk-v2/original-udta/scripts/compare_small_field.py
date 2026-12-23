"""Freeze one public-validation choice per detector and score reviewed field frames."""
import argparse
import hashlib
import json
from pathlib import Path

import cv2
from scripts.compare_small_eval import WORK, Detector, infer, summarize

REVIEW=Path('/media/stafff/data2/UDTA_field/20261208_1034/blind_review40')


def freeze():
    choices=[]
    for name in ('yolo26p2','yolo11s','rtmdet_s'):
        summaries=[json.loads((WORK/'evaluation'/name/mode/'summary.json').read_text())
                   for mode in ('full640','full960','tiles640','tiles640_border')]
        eligible=[s for s in summaries if s['metrics']['precision']>=.8]
        best=max(eligible or summaries,key=lambda s:s['metrics']['small_f2'])
        choices.append(best)
    result=dict(choices=choices,policy='Each model selects mode and threshold on public validation small-target F2 with precision>=0.8 when possible.',
                scene='20261208_1034 whole flight final replay; previously inspected, one-flight scope.',
                scope='Offline detection; no relative altitude truth or closed-loop flight evidence.')
    destination=WORK/'frozen_selection.json'
    if destination.exists():
        assert json.loads(destination.read_text())==result
    else:
        destination.write_text(json.dumps(result,indent=2))
    return result


def evaluate(name,backend):
    frozen=json.loads((WORK/'frozen_selection.json').read_text())
    choice=next(c for c in frozen['choices'] if c['name']==name)
    weights=Path(choice['weights'])
    assert hashlib.sha256(weights.read_bytes()).hexdigest()==choice['weights_sha256']
    batch=json.loads((REVIEW/'batch.json').read_text())
    reviews=json.loads((REVIEW/'annotations/reviews.json').read_text())
    accepted=[r for r in batch if reviews[r['id']]['status'] in ('reviewed_positive','reviewed_negative')]
    records={}
    for mode in dict.fromkeys(('full640',choice['mode'])):
        detector=Detector(backend,weights,960 if mode=='full960' else 640)
        rows=[]
        for item in accepted:
            image=cv2.imread(str(REVIEW/item['image']))
            predictions,passes=infer(detector,image,mode)
            rows.append(dict(id=item['id'],source=item['source_id'],time_s=item['time_s'],
                             truth=reviews[item['id']]['boxes'],predictions=predictions,
                             width=image.shape[1],height=image.shape[0],passes=passes))
        records[mode]=rows
        del detector
    result=dict(name=name,choice=choice,reviewed_frames=len(accepted),
                truth_sha256=hashlib.sha256((REVIEW/'annotations/reviews.json').read_bytes()).hexdigest(),
                fixed_full640_at025=summarize(records['full640'],.25),
                frozen_public_choice=summarize(records[choice['mode']],choice['threshold'],choice['mode']),
                limitations=['39 positive frames, zero confirmed negative frames.',
                             'Unmatched predictions include localization errors.',
                             'Sparse manual truth cannot establish event delay, longest loss or original identity recovery.',
                             'Same-height versus oblique geometry is unavailable in video-only ground truth.'])
    output=WORK/'field'/name
    output.mkdir(parents=True,exist_ok=False)
    (output/'summary.json').write_text(json.dumps(result,indent=2))
    (output/'frames.json').write_text(json.dumps(records))
    print(json.dumps(result),flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--freeze',action='store_true')
    parser.add_argument('--name')
    parser.add_argument('--backend',choices=['yolo','rtm'])
    args=parser.parse_args()
    if args.freeze:
        freeze()
    else:
        evaluate(args.name,args.backend)
