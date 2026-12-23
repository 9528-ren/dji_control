"""Select on public validation, freeze once, then run public and field holdouts."""
import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import shutil
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import infer,summarize,positions
from scripts.public_joint_eval import match
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.public_local_classifier import AppearanceClassifier
from scripts.public_refine_prepare import ROOT,WORK,INITIAL,read_rows

THRESHOLDS=(.15,.25,.35,.45,.55,.65,.75,.85)


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def predict_rows(name, weights, rows, classifier):
    path=WORK/'evaluation'/f'{name}.jsonl'
    if path.exists():
        cached=read_rows(path)
        assert [r['id'] for r in cached]==[r['id'] for r in rows]
        return cached
    detector=Detector(weights,640)
    detector.predict(np.zeros((640,640,3),dtype=np.uint8))
    records=[]
    partial=path.with_suffix('.partial')
    with partial.open('w') as stream:
        for row in rows:
            image=cv2.imread(row['image'])
            assert image is not None
            torch.cuda.synchronize();start=perf_counter()
            proposals,views=infer(detector,image,'tiles640_border')
            boxes,crops=refine(detector,image,proposals)
            torch.cuda.synchronize();base_ms=(perf_counter()-start)*1000
            start=perf_counter()
            proposal_probs=classifier.scores(image,proposals)
            refined_probs=classifier.scores(image,boxes)
            torch.cuda.synchronize();class_ms=(perf_counter()-start)*1000
            runs=dict(refined=boxes,
                proposal_classified=[b[:4]+[float(np.sqrt(b[4]*p))] for b,p in zip(proposals,proposal_probs,strict=True)],
                refined_classified=[b[:4]+[float(np.sqrt(b[4]*p))] for b,p in zip(boxes,refined_probs,strict=True)])
            r=dict(id=row['id'],source=row['source'],sequence=row.get('sequence_id'),
                timestamp_s=row.get('timestamp_s'),width=row['width'],height=row['height'],truth=row['boxes'],
                runs=runs,first_predictions=proposals,refined_predictions=boxes,
                proposal_classifier=proposal_probs,refined_classifier=refined_probs,
                base_ms=base_ms,classifier_ms=class_ms,views=views+len(crops))
            records.append(r);stream.write(json.dumps(r)+'\n')
    partial.replace(path)
    del detector;torch.cuda.empty_cache()
    return records


def score(records, variant, threshold):
    rows=[{**r,'predictions':r['runs'][variant]} for r in records]
    result=summarize(rows,threshold,'tiles640_border')
    groups=defaultdict(list)
    for row in rows:
        groups[row['source']].append(row)
    sources={key:summarize(value,threshold,'tiles640_border') for key,value in groups.items()}
    f2=[]
    for value in sources.values():
        if value['targets']:
            p,r=value['precision'],value['recall']
            f2.append(5*p*r/(4*p+r) if p+r else 0.)
    result['macro_source_f2']=float(np.mean(f2)) if f2 else 0
    result['by_source']=sources
    input_bins={key:dict(targets=0,hits=0) for key in ('<8','8-16','16-32','>=32')}
    for row in rows:
        matched,_=match(row['truth'],[p for p in row['predictions'] if p[4]>=threshold])
        gain=min(1.,1920/row['width'])
        width,height=round(row['width']*gain),round(row['height']*gain)
        for index,(a,b,c,d) in enumerate(row['truth']):
            full_gain=min(640/row['width'],480/row['height'])
            contained=any(a*gain>=left and c*gain<=min(width,left+640)
                and b*gain>=top and d*gain<=min(height,top+640)
                for left in positions(width,640) for top in positions(height,640))
            best_gain=max(full_gain,gain) if contained else full_gain
            side=min(c-a,d-b)*best_gain
            key='<8' if side<8 else '8-16' if side<16 else '16-32' if side<32 else '>=32'
            input_bins[key]['targets']+=1
            input_bins[key]['hits']+=int(index in matched)
    for value in input_bins.values():
        value['recall']=value['hits']/value['targets'] if value['targets'] else None
    result['actual_search_input_short_side_bins']=input_bins
    times=[r['base_ms']+(r['classifier_ms'] if variant!='refined' else 0) for r in records]
    result['median_ms']=float(np.median(times))
    result['p95_ms']=float(np.percentile(times,95))
    return result


def validate(classifier):
    if (WORK/'freeze.json').exists():
        raise FileExistsError('Freeze exists. Preserve the completed selection.')
    rows=[r for r in read_rows(WORK/'manifest.jsonl') if r['split']=='val']
    paths=[('prior',INITIAL),('best',WORK/'runs/balanced_p2/weights/best.pt'),
           ('last',WORK/'runs/balanced_p2/weights/last.pt')]
    candidates=[];checksums=set()
    for name,weights in paths:
        checksum=sha(weights)
        if checksum in checksums:
            continue
        checksums.add(checksum)
        records=predict_rows('val_'+name,weights,rows,classifier)
        for variant in ('refined','proposal_classified','refined_classified'):
            for threshold in THRESHOLDS:
                candidates.append(dict(name=name,weights=str(weights),sha256=checksum,
                    variant=variant,threshold=threshold,metrics=score(records,variant,threshold)))
    passing=[c for c in candidates if c['metrics']['precision']>=.9 and c['metrics']['recall']>=.9]
    choice=max(passing or candidates,key=lambda c:(c['metrics']['macro_source_f2'],c['metrics']['precision']))
    export=WORK/'export';export.mkdir(exist_ok=True)
    shutil.copy2(choice['weights'],export/'detector.pt')
    shutil.copy2(WORK/'local_classifier.pt',export/'classifier.pt')
    freeze=dict(choice=choice,passes_90_90=bool(passing),
        data_manifest_sha256=sha(WORK/'manifest.jsonl'),classifier_sha256=sha(WORK/'local_classifier.pt'),
        selection='Public validation only. Eligible P/R>=.90, maximize macro source F2, break ties by precision. If no eligible candidate, diagnostic maximum.',
        candidates=candidates,source_width=1920,network_input=640,proposal_floor=.05,nms_iou=.45,
        crop_scale=4.,classifier_context=1.5,classifier_size=32,score_fusion='sqrt(detector_score*appearance_probability)',
        field_access_before_freeze=False,field_scope='Previously inspected flight, final regression evidence, no training or selection in this round.')
    (WORK/'freeze.json').write_text(json.dumps(freeze,indent=2))
    print('FROZEN',choice['name'],choice['variant'],choice['threshold'],
          {k:choice['metrics'][k] for k in ('tp','fp','precision','recall')},flush=True)


def evaluate(stage,classifier):
    frozen=json.loads((WORK/'freeze.json').read_text())
    assert sha(WORK/'manifest.jsonl')==frozen['data_manifest_sha256']
    assert sha(WORK/'local_classifier.pt')==frozen['classifier_sha256']
    choice=frozen['choice'];assert sha(Path(choice['weights']))==choice['sha256']
    if stage=='field':
        from scripts.tiny_uav_eval import field_rows
        cohorts={'field':[{**r,'source':'User flight','width':3840,'height':2160} for r in field_rows()]}
    else:
        from scripts.tiny_uav_eval import fred_rows
        tiny=[r for r in read_rows(ROOT/'output/tiny_uav_20261208/manifest.jsonl') if r['split']=='test']
        cohorts={'nps_test':tiny,'fred_outdoor':fred_rows()}
    results={}
    for cohort,rows in cohorts.items():
        prior=predict_rows(cohort+'_prior',INITIAL,rows,classifier)
        updated=predict_rows(cohort+'_trained',WORK/'runs/balanced_p2/weights/best.pt',rows,classifier)
        if choice['sha256']==sha(INITIAL):
            selected=prior
        elif choice['sha256']==sha(WORK/'runs/balanced_p2/weights/best.pt'):
            selected=updated
        else:
            selected=predict_rows(cohort+'_selected',Path(choice['weights']),rows,classifier)
        results[cohort]=dict(prior_fixed=score(prior,'refined',.55),
            trained_fixed=score(updated,'refined',.55),
            selected=score(selected,choice['variant'],choice['threshold']))
    (WORK/f'{stage}_results.json').write_text(json.dumps(dict(freeze_sha256=sha(WORK/'freeze.json'),results=results),indent=2))
    print('EVALUATED',stage,{k:{n:(v['tp'],v['fp']) for n,v in value.items()} for k,value in results.items()},flush=True)


def main(stage):
    torch.set_num_threads(4);cv2.setNumThreads(2)
    (WORK/'evaluation').mkdir(exist_ok=True)
    classifier=AppearanceClassifier()
    if stage=='validation':
        validate(classifier)
    else:
        evaluate(stage,classifier)


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--stage',choices=('validation','public_test','field'),required=True)
    main(parser.parse_args().stage)
