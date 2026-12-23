"""Freeze a ready-trained detector on internal validation before field scoring."""
import hashlib
import json
from pathlib import Path
from time import perf_counter
import cv2
import numpy as np
import torch
from ultralytics import YOLO
from scripts.public_joint_eval import source_canvas, box_iou, match
from scripts.compare_small_eval import positions, summarize

ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT/'output/off_the_shelf_20261208/validation'
DATA = ROOT/'output/small_hardneg_20261208_r2/prepared/base_manifest.jsonl'
WEIGHT = ROOT/'output/off_the_shelf_20261208/yolo26s-drone-1280.pt'
MODES = ('board1280','native1280','native_tiles1280')
THRESHOLDS = (.1,.15,.2,.25,.35,.4,.45,.55,.65,.75,.85)

def predict(model, image):
    result = model.predict(image, imgsz=1280, conf=.05, iou=.7, device=0,
                           rect=False, verbose=False, max_det=300, nms=True)[0]
    rows = result.boxes.data.cpu().numpy()
    return rows[rows[:,5]==0,:5].tolist()


def infer(model, image, mode):
    h,w = image.shape[:2]
    if mode == 'board1280':
        canvas,_,content = source_canvas(image,[])
        gain = min(1280/w,960/h)
        boxes = predict(model, canvas)
        return [[(a-content[0])/gain,(b-content[1])/gain,
                 (c-content[0])/gain,(d-content[1])/gain,s] for a,b,c,d,s in boxes],1
    boxes = predict(model,image)
    if mode == 'native1280':
        return boxes,1
    passes = 1
    for y in positions(h,1280):
        for x in positions(w,1280):
            crop = image[y:y+1280,x:x+1280]
            for a,b,c,d,s in predict(model,crop):
                if ((x>0 and a<2) or (y>0 and b<2)
                    or (x+crop.shape[1]<w and c>crop.shape[1]-2)
                    or (y+crop.shape[0]<h and d>crop.shape[0]-2)):
                    continue
                boxes.append([a+x,b+y,c+x,d+y,s])
            passes += 1
    keep = []
    for p in sorted(boxes,key=lambda b:b[4],reverse=True):
        if not keep or max(box_iou([p[:4]],[b[:4] for b in keep])[0]) < .45:
            keep.append(p)
    return keep,passes


def records(model, rows, mode, path):
    if path.exists():
        return [json.loads(line) for line in path.read_text().splitlines()]
    results=[]
    partial = path.with_suffix('.partial')
    with partial.open('w') as output:
        for i,row in enumerate(rows):
            image=cv2.imread(row['image'])
            assert image is not None
            start=perf_counter()
            predictions,passes=infer(model,image,mode)
            result=dict(id=row['id'],truth=row['boxes'],predictions=predictions,
                        width=image.shape[1],height=image.shape[0],passes=passes,
                        milliseconds=(perf_counter()-start)*1000)
            output.write(json.dumps(result)+'\n')
            results.append(result)
            if i%200==0:
                print(mode,i,len(rows),flush=True)
    partial.replace(path)
    return results


def main():
    WORK.mkdir(parents=True,exist_ok=True)
    torch.set_num_threads(4)
    model=YOLO(str(WEIGHT))
    assert model.names == {0:'drone',1:'bird',2:'airplane',3:'helicopter'}
    rows=[r for r in map(json.loads,DATA.read_text().splitlines()) if r['split']=='val']
    curves={}
    eligible=[]
    for mode in MODES:
        data=records(model,rows,mode,WORK/(mode+'_internal.jsonl'))
        curves[mode]={str(t):summarize(data,t) for t in THRESHOLDS}
        for t,m in curves[mode].items():
            if m['precision']>=.9:
                eligible.append(dict(mode=mode,threshold=float(t),metrics=m))
    policy=dict(weight_sha256=hashlib.sha256(WEIGHT.read_bytes()).hexdigest(),
                validation_manifest_sha256=hashlib.sha256(DATA.read_bytes()).hexdigest(),
                validation_count=len(rows),precision_floor=.9,curves=curves,
                selected=max(eligible,key=lambda e:(e['metrics']['small_f2'],e['metrics']['recall'])) if eligible else None,
                selection='public internal only, fixed640 size bins, maximize small F2 at precision >=0.9',
                scope='GPU FP32 offline detector, upstream trained weights without adaptation. Existing flight is regression material.',
                deployment_status='Offline candidate only. Source resolution differs between modes.')
    (WORK/'frozen.json').write_text(json.dumps(policy,indent=2))
    review=ROOT/'output/field_review_20261208_r2'
    raw=json.loads((review/'exports/field_test_20261208_120306/manifest.json').read_text())
    field=[dict(id=r['id'],image=str(review/r['image']),boxes=r['review']['boxes']) for r in raw]
    scores={}
    for mode in MODES:
        data=records(model,field,mode,WORK/(mode+'_field.jsonl'))
        scores[mode]=dict(author_threshold=summarize(data,.4),
                          median_ms=float(np.median([r['milliseconds'] for r in data])),
                          p95_ms=float(np.percentile([r['milliseconds'] for r in data],95)),
                          mean_passes=float(np.mean([r['passes'] for r in data])))
        if policy['selected'] and mode==policy['selected']['mode']:
            scores[mode]['frozen_threshold']=summarize(data,policy['selected']['threshold'])
    (WORK/'field.json').write_text(json.dumps(scores,indent=2))
    print('FINISHED',policy['selected'],flush=True)
    print({k:v['author_threshold']['tp'] for k,v in scores.items()},flush=True)

if __name__=='__main__':
    main()
