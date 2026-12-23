"""Evaluate only saved human-reviewed field frames after model selection."""
from pathlib import Path
import json,hashlib,os,time
import cv2,numpy as np
from PIL import Image,ImageDraw
from scripts.refine_r2_prepare import WORK,SOURCE
from scripts.public_joint_eval import Detector,Totals,source_canvas,load_module
from scripts.refine_r2_eval import filtered


def main():
    import torch
    torch.set_num_threads(4);cv2.setNumThreads(2)
    w=WORK;review=Path('/media/stafff/data2/UDTA_field/20261208_1034/blind_review40')
    batch=json.loads((review/'batch.json').read_text());records=json.loads((review/'annotations/reviews.json').read_text())
    selected=json.loads((w/'selection.json').read_text());weights=Path(selected['weights'])
    assert hashlib.sha256(weights.read_bytes()).hexdigest()==selected['weights_sha256']
    accepted=[r for r in batch if records[r['id']]['status'] in ('reviewed_positive','reviewed_negative')]
    assert len(accepted)>0
    out=w/'field_evaluation';out.mkdir(exist_ok=False)
    snapshot=dict(review_sha256=hashlib.sha256((review/'annotations/reviews.json').read_bytes()).hexdigest(),
                  items=accepted,reviews={r['id']:records[r['id']] for r in accepted})
    (out/'human_truth_snapshot.json').write_text(json.dumps(snapshot,indent=2))
    os.environ['YOLO_CONFIG_DIR']=str(w/'ultralytics_config')
    old=load_module(w/'baseline/deployed_field_server.py','r2_field_legacy_server')
    schemes={'deployment':w/'baseline/train_init.pt','round1':SOURCE/'runs/joint_yolo26n_p2/weights/best.pt','round2':weights}
    results={};allrows={}
    for name,path in schemes.items():
        detector=Detector(path,640);totals={s:Totals() for s in ('raw_full','merged_crop')};rows=[];times=[];source=None;index=0
        for item in accepted:
            if item['source_id']!=source:source=item['source_id'];index=0
            rec=records[item['id']];image=cv2.imread(str(review/item['image']));canvas,truth,content=source_canvas(image,rec['boxes'])
            torch.cuda.synchronize();start=time.perf_counter();full=detector.detect(canvas);merged=full
            if index%4==2:
                roi=old.center_roi(content,.65 if (index//4)%2 else .50);merged=old.merge_uav_views(full,detector.detect(canvas,roi))
            torch.cuda.synchronize();elapsed=(time.perf_counter()-start)*1000;times.append(elapsed)
            scored={}
            for stage,objects in [('raw_full',full),('merged_crop',merged)]:
                pred=filtered(objects,.25);hits,used=totals[stage].add(truth,pred,640,content)
                scored[stage]=dict(boxes=pred,hits=sorted(hits),fp=len(pred)-len(used))
            rows.append(dict(id=item['id'],source=source,time_s=item['time_s'],truth=truth,stages=scored));index+=1
        result=dict(weights=str(path),sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                    metrics={s:t.result() for s,t in totals.items()},timing=dict(median_ms=float(np.median(times)),p95_ms=float(np.percentile(times,95))),
                    scope='39 sparse reviewed images; detection only, not temporal tracking. Spatial crop schedule is paired across schemes. Threshold0.25 IoU0.5; identical640 input. Auxiliary/temporal/motion gates not used here.')
        results[name]=result;allrows[name]=rows
        (out/(name+'_frames.jsonl')).write_text(''.join(json.dumps(r)+'\n' for r in rows))
        print('FIELD_SCORED',name,{s:{k:m[k] for k in ('tp','targets','fp','precision','recall')} for s,m in result['metrics'].items()},flush=True)
        del detector;torch.cuda.empty_cache()
    (out/'summary.json').write_text(json.dumps(dict(results=results,images=len(accepted),uncertain_excluded=[r['id'] for r in batch if records[r['id']]['status']=='uncertain'],
        negative_images=sum(records[r['id']]['status']=='reviewed_negative' for r in accepted),
        limitations=['All accepted frames contain a positive target; no confirmed whole-frame negative subset, so background-only false-alarm rate unavailable.',
                     'Sparse annotation cannot measure first discovery delay, longest loss, identity switching or events/hour.',
                     'One field session, two clips in the same group; no field frame entered model selection or training.',
                     'Per-frame unmatched predictions include localisation errors; not all are background false alarms.'],
        deployment='Offline only; existing board model remains unchanged'),indent=2))
    for category in ('round2_miss','round2_fp','round1_hit_round2_miss','round2_hit'):
        row=None
        for i,candidate in enumerate(allrows['round2']):
            final=candidate['stages']['merged_crop'];oldframe=allrows['round1'][i]['stages']['merged_crop']
            yes={'round2_miss':len(final['hits'])<len(candidate['truth']),'round2_fp':final['fp']>0,
                 'round1_hit_round2_miss':bool(oldframe['hits']) and not final['hits'],'round2_hit':bool(final['hits'])}[category]
            if yes:row=(i,candidate);break
        if row is None:continue
        i,r=row;item=next(a for a in accepted if a['id']==r['id']);original=cv2.imread(str(review/item['image']));canvas,_,_=source_canvas(original,[]);views=[]
        for name in schemes:
            image=canvas.copy();s=allrows[name][i]
            for b in s['truth']:cv2.rectangle(image,tuple(map(round,b[:2])),tuple(map(round,b[2:])),(0,255,0),2)
            for x1,y1,x2,y2,score in s['stages']['merged_crop']['boxes']:
                cv2.rectangle(image,(round(x1),round(y1)),(round(x2),round(y2)),(0,0,255),2)
            image=cv2.resize(image,(640,480));cv2.putText(image,name,(10,25),cv2.FONT_HERSHEY_SIMPLEX,.7,(255,255,255),2);views.append(image)
        cv2.imwrite(str(out/(category+'.jpg')),np.hstack(views))
    print('FIELD_EVALUATION_COMPLETE',out,flush=True)


if __name__=='__main__':main()
