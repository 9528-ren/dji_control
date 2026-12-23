"""Fixed-input detector evaluation on unique native validation frames."""
from pathlib import Path
from collections import defaultdict
import argparse,json,hashlib,os,time
import cv2,numpy as np
from scripts.refine_r2_prepare import WORK,SOURCE
from scripts.public_joint_eval import Detector,Totals,source_canvas,match,load_module


def filtered(objects,threshold):
    return [[x,y,x+w,y+h,float(score)] for kind,(x,y,w,h),score in objects if kind=='uav' and score>=threshold]


def metrics(records,threshold,cohort='all',variant='merged'):
    total=Totals();small_gt=small_hit=0
    for r in records:
        if cohort!='all' and r['cohort']!=cohort:continue
        pp=[p for p in r['pred_'+variant] if p[4]>=threshold]
        hits,_=total.add(r['truth'],pp,640,r['content_box'])
        for i,b in enumerate(r['truth']):
            if min(b[2]-b[0],b[3]-b[1])*.5<16:small_gt+=1;small_hit+=i in hits
    result=total.result();p=result['precision'] or 0;r=result['recall'] or 0;small_r=small_hit/small_gt if small_gt else 0
    f1=2*p*r/(p+r) if p+r else 0;f2=5*p*small_r/(4*p+small_r) if p+small_r else 0
    result.update(small_targets=small_gt,small_hits=small_hit,small_recall=small_r,f1=f1,small_f2=f2,selection_score=.6*f2+.4*f1)
    return result


def evaluate(work,weights,name,legacy_only=False):
    import torch
    torch.set_num_threads(4);cv2.setNumThreads(2)
    os.environ['YOLO_CONFIG_DIR']=str(work/'ultralytics_config');os.environ['MPLCONFIGDIR']=str(work/'mplconfig')
    output=work/'validation'/name;output.mkdir(parents=True,exist_ok=False)
    model=Detector(weights,640);old=load_module(work/'baseline/deployed_field_server.py','r2_original_server')
    rows=[r for r in map(json.loads,(work/'prepared/base_manifest.jsonl').read_text().splitlines()) if r['split']=='val']
    if legacy_only:rows=[r for r in rows if r['validation_cohort']=='legacy']
    rows.sort(key=lambda r:(r['source'],r['sequence_id'],r['frame_index']))
    records=[];sequence=None;index=0;times=[]
    for n,r in enumerate(rows):
        if sequence!=r['sequence_id']:sequence=r['sequence_id'];index=0
        image=cv2.imread(r['image']);canvas,truth,content=source_canvas(image,r['boxes'])
        torch.cuda.synchronize();start=time.perf_counter();full=model.detect(canvas);merged=full;roi=None
        if index%4==2:
            roi=old.center_roi(content,.65 if (index//4)%2 else .50);merged=old.merge_uav_views(full,model.detect(canvas,roi))
        torch.cuda.synchronize();elapsed=(time.perf_counter()-start)*1000;times.append(elapsed)
        records.append(dict(id=r['id'],source=r['source'],sequence=sequence,cohort=r['validation_cohort'],truth=truth,content_box=content,
                            pred_full=filtered(full,.18),pred_merged=filtered(merged,.18),roi=roi,processing_ms=elapsed))
        index+=1
        if n%250==0:print('R2_VAL',name,n,'/',len(rows),flush=True)
    result=dict(name=name,weights=str(weights),weights_sha256=hashlib.sha256(weights.read_bytes()).hexdigest(),
                input_size=640,match_iou=.5,scope='Sparse native image detection; same spatial crop schedule, no temporal gating/LETrack',
                metrics={cohort:{v:metrics(records,.25,cohort,v) for v in ('full','merged')} for cohort in ('all','legacy','new_tiny') if not (legacy_only and cohort=='new_tiny')},
                confidence_curve={str(t):metrics(records,t) for t in (.25,.35,.45,.55,.65)},
                timing=dict(median_ms=float(np.median(times)),p95_ms=float(np.percentile(times,95)),fps=1000/float(np.mean(times)),
                            hardware='RTX4060 FP32; UAV preprocessing/inference/crop only; excludes file decode and fixed COCO auxiliary'))
    (output/'frames.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in records));(output/'summary.json').write_text(json.dumps(result,indent=2))
    print('R2_VAL_COMPLETE',name,result['metrics']['all']['merged']['selection_score'],flush=True)
    return result


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--work',type=Path,default=WORK);p.add_argument('--weights',type=Path,required=True);p.add_argument('--name',required=True);p.add_argument('--legacy-only',action='store_true')
    a=p.parse_args();evaluate(a.work,a.weights,a.name,a.legacy_only)
