"""Test automatic candidate magnification and relocalization on original pixels."""
from pathlib import Path
import hashlib
import json
import argparse
from time import perf_counter
import cv2
import numpy as np
import torch
from scripts.field_p2_prepare import ROOT,WORK,BASE
from scripts.field_p2_evaluate import Detector,THRESHOLDS,run
from scripts.compare_small_eval import predict_views,summarize
from scripts.public_joint_eval import box_iou


def refine(detector,image,proposals):
    h,w=image.shape[:2]
    accepted=[]
    crops=[]
    regions=[]
    for a,b,c,d,score in proposals:
        size=round(max(128,4*max(c-a,d-b)))
        cw,ch=min(w,size),min(h,size)
        x=max(0,min(w-cw,round((a+c)/2-cw/2)))
        y=max(0,min(h-ch,round((b+d)/2-ch/2)))
        regions.append((x,y,cw,ch))
    views=[image[y:y+ch,x:x+cw] for x,y,cw,ch in regions]
    for (a,b,c,d,score), (x,y,cw,ch), local in zip(proposals,regions,predict_views(detector,views),strict=True):
        mapped=[[u+x,v+y,z+x,t+y,s] for u,v,z,t,s in local]
        viable=[p for p in mapped if box_iou([[a,b,c,d]],[p[:4]])[0,0]>=.1
                and a-(c-a)*.5<=(p[0]+p[2])/2<=c+(c-a)*.5
                and b-(d-b)*.5<=(p[1]+p[3])/2<=d+(d-b)*.5]
        crops.append(dict(rect=[x,y,x+cw,y+ch],proposal=[a,b,c,d,score],local_predictions=mapped))
        if viable:
            best=max(viable,key=lambda p:p[4])
            accepted.append(best[:4]+[float(np.sqrt(score*best[4]))])
    keep=[]
    for p in sorted(accepted,key=lambda p:p[4],reverse=True):
        if not keep or max(box_iou([p[:4]],[b[:4] for b in keep])[0])<.45:
            keep.append(p)
    return keep,crops


def score_stage(name,cached,sources,detector):
    output=WORK/'evaluation'/('roi_'+name+'.jsonl')
    if output.exists():return [json.loads(line) for line in output.read_text().splitlines()]
    records=[]
    with output.with_suffix('.partial').open('w') as stream:
        for index,r in enumerate(cached):
            image=cv2.imread(sources[r['id']])
            torch.cuda.synchronize()
            start=perf_counter()
            predictions,crops=refine(detector,image,r['predictions'])
            torch.cuda.synchronize()
            result={**r,'predictions':predictions,'crops':crops,'milliseconds':r['milliseconds']+(perf_counter()-start)*1000}
            stream.write(json.dumps(result)+'\n')
            records.append(result)
            if index%200==0:print('ROI',name,index,len(cached),flush=True)
    output.with_suffix('.partial').replace(output)
    return records


def main(tiled=False):
    torch.set_num_threads(4)
    frozen=json.loads((WORK/'frozen.json').read_text())['choice']
    detector=Detector(Path(frozen['weights']),640)
    val={r['id']:r['image'] for r in map(json.loads,BASE.read_text().splitlines()) if r['split']=='val'}
    read=lambda name:[json.loads(line) for line in (WORK/'evaluation'/name).read_text().splitlines()]
    prefix='roi_tiled' if tiled else 'roi'
    stage_prefix='tiled_' if tiled else ''
    data=score_stage(stage_prefix+'internal',read('internal_tiles.jsonl' if tiled else 'internal1280.jsonl'),val,detector)
    curve={str(t):summarize(data,t,'full1280') for t in THRESHOLDS}
    eligible=[(float(t),m) for t,m in curve.items() if m['precision']>=.9 and m['recall']>=.9]
    precision_only=[(float(t),m) for t,m in curve.items() if m['precision']>=.9]
    threshold,metrics=max(eligible or precision_only or [(float(t),m) for t,m in curve.items()],key=lambda pair:pair[1]['small_f2'])
    policy=dict(weights=frozen['weights'],weights_sha256=frozen['weights_sha256'],global_size=640 if tiled else 1280,local_size=640,
                first_stage_mode='tiles640_border' if tiled else 'full1280',
                proposal_floor=.05,crop_scale=4.,minimum_crop=128,association_iou=.1,merge_iou=.45,
                score='geometric mean of global and local confidence',threshold=threshold,curve=curve,internal=metrics,
                selection='Public internal only. Real flight already inspected, regression scope.',
                limitation='Global candidate absence remains a miss. Local refinement uses automatic proposals without manual ROIs.')
    (WORK/(prefix+'_frozen.json')).write_text(json.dumps(policy,indent=2))
    fred_rows={r['id']:r for r in map(json.loads,(ROOT/'output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl').read_text().splitlines())}
    fred={key:r['image'] for key,r in fred_rows.items()}
    review=ROOT/'output/field_review_20261208_r2'
    field={r['id']:str(review/r['image']) for r in json.loads((review/'batch.json').read_text())}
    results={}
    for stage,filename,sources in [('independent_outdoor','independent_outdoor_selected.jsonl',fred),('field','field_selected.jsonl',field)]:
        # Both cached sets use the frozen first-stage full1280 weights.
        assert frozen['mode']=='full1280'
        if tiled:
            if stage=='field':
                cached=read('field_tiled.jsonl')
            else:
                selected_rows=[fred_rows[r['id']] for r in read(filename)]
                cached=run(Path(frozen['weights']),640,'tiles640_border',selected_rows,'independent_outdoor_tiled.jsonl')
        else:
            cached=read(filename)
        rows=score_stage(stage_prefix+stage,cached,sources,detector)
        results[stage]=dict(metrics=summarize(rows,threshold,'full1280'),
                           median_ms=float(np.median([r['milliseconds'] for r in rows])),
                           p95_ms=float(np.percentile([r['milliseconds'] for r in rows],95)))
    (WORK/(prefix+'_results.json')).write_text(json.dumps(results,indent=2))
    print('ROI_COMPLETE',{k:(v['metrics']['tp'],v['metrics']['fp']) for k,v in results.items()},flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--tiled',action='store_true')
    main(parser.parse_args().tiled)
