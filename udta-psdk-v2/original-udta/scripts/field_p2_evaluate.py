"""Select the P2 model on internal data, freeze, then score independent and field truth."""
from collections import defaultdict
from pathlib import Path
import hashlib
import json
from time import perf_counter
import cv2
import numpy as np
import torch
from ultralytics import YOLO
from scripts.field_p2_prepare import ROOT,WORK,BASE,PRETRAIN
from scripts.compare_small_eval import infer,summarize

THRESHOLDS=(.1,.15,.2,.25,.35,.45,.55,.65,.75)

class Detector:
    def __init__(self,weights,size):
        self.model=YOLO(str(weights))
        self.size=size
    def predict(self,image):
        r=self.model.predict(image,imgsz=self.size,conf=.05,iou=.45,device=0,
                             rect=False,verbose=False,max_det=300,nms=False)[0].boxes.data.cpu().numpy()
        return r[r[:,5]==0,:5].tolist()


def run(weights,size,mode,rows,filename):
    path=WORK/'evaluation'/filename
    if path.exists():return [json.loads(line) for line in path.read_text().splitlines()]
    detector=Detector(weights,size)
    results=[]
    partial=path.with_suffix('.partial')
    with partial.open('w') as output:
        for i,row in enumerate(rows):
            image=cv2.imread(row['image'])
            assert image is not None
            torch.cuda.synchronize()
            start=perf_counter()
            boxes,passes=infer(detector,image,mode)
            torch.cuda.synchronize()
            r=dict(id=row['id'],source=row.get('source'),sequence=row.get('sequence_id'),
                   width=image.shape[1],height=image.shape[0],truth=row['boxes'],predictions=boxes,
                   milliseconds=(perf_counter()-start)*1000,passes=passes)
            output.write(json.dumps(r)+'\n')
            results.append(r)
            if i%200==0:print(filename,i,len(rows),flush=True)
    partial.replace(path)
    del detector
    torch.cuda.empty_cache()
    return results


def main():
    torch.set_num_threads(4)
    (WORK/'evaluation').mkdir(exist_ok=True)
    val=[r for r in map(json.loads,BASE.read_text().splitlines()) if r['split']=='val']
    paths=list(dict.fromkeys([WORK/'runs/native_p2/weights/best.pt',WORK/'runs/native_p2/weights/last.pt']))
    candidates=[]
    for weights in paths:
        data=run(weights,640,'full640',val,weights.stem+'_internal640.jsonl')
        for t in THRESHOLDS:
            candidates.append(dict(weights=str(weights),size=640,mode='full640',threshold=t,metrics=summarize(data,t)))
    viable=[c for c in candidates if c['metrics']['precision']>=.9]
    best=max(viable or candidates,key=lambda c:c['metrics']['small_f2'])
    weights=Path(best['weights'])
    for size,mode,name in [(1280,'full1280','internal1280.jsonl'),(640,'tiles640_border','internal_tiles.jsonl')]:
        data=run(weights,size,mode,val,name)
        for t in THRESHOLDS:
            candidates.append(dict(weights=str(weights),size=size,mode=mode,threshold=t,metrics=summarize(data,t,mode)))
    passing=[c for c in candidates if c['metrics']['precision']>=.9 and c['metrics']['recall']>=.9]
    precision_only=[c for c in candidates if c['metrics']['precision']>=.9]
    best=max(passing or precision_only or candidates,key=lambda c:c['metrics']['small_f2'])
    best['weights_sha256']=hashlib.sha256(Path(best['weights']).read_bytes()).hexdigest()
    freeze=dict(choice=best,candidates=candidates,selection='Internal validation only. Prefer P>=.90 and R>=.90, maximize fixed640 small-target F2.',
                limitations='Source overlap of third-party pretraining not fully auditable. One already inspected field flight. New data changes and P2 architecture changed together.',
                model='YOLO26s with parallel stride4 P2 branch, pretrained P3/P4/P5 paths preserved.')
    (WORK/'frozen.json').write_text(json.dumps(freeze,indent=2))
    baseline=run(PRETRAIN,640,'full640',val,'source_internal640.jsonl')
    groups=defaultdict(list)
    for r in map(json.loads,(ROOT/'output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl').read_text().splitlines()):groups[r['sequence_id']].append(r)
    independent=[]
    for sequence,rows in sorted(groups.items()):
        if sequence=='187':continue
        rows.sort(key=lambda r:r['frame_index'])
        selected=set(round(t*30/12) for t in range(int((len(rows)-1)/30*12)+1))
        independent.extend(r for i,r in enumerate(rows) if i in selected)
    review=ROOT/'output/field_review_20261208_r2'
    truth=json.loads((review/'exports/field_test_20261208_120306/manifest.json').read_text())
    field=[dict(id=r['id'],image=str(review/r['image']),boxes=r['review']['boxes'],source=r['source_id']) for r in truth]
    metrics={'source_internal_fixed640':summarize(baseline,.25),'selected_internal':best['metrics']}
    for title,rows in [('independent_outdoor',independent),('field',field)]:
        original=run(PRETRAIN,640,'full640',rows,title+'_source640.jsonl')
        updated=run(Path(best['weights']),640,'full640',rows,title+'_new640.jsonl')
        final=run(Path(best['weights']),best['size'],best['mode'],rows,title+'_selected.jsonl')
        metrics[title]=dict(source_fixed640=summarize(original,.25),new_fixed640=summarize(updated,.25),
                            selected=summarize(final,best['threshold'],best['mode']),
                            desktop_median_ms=float(np.median([r['milliseconds'] for r in final])),
                            desktop_p95_ms=float(np.percentile([r['milliseconds'] for r in final],95)))
    (WORK/'results.json').write_text(json.dumps(metrics,indent=2))
    print('EVALUATION_COMPLETE',flush=True)

if __name__=='__main__':main()
