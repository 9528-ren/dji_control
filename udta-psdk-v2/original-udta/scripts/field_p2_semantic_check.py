"""Reuse a pretrained COCO detector to veto strongly overlapping foreground distractors."""
import json
from pathlib import Path
import cv2
import torch
from ultralytics import YOLO
from scripts.field_p2_prepare import ROOT,WORK,BASE
from scripts.public_joint_eval import box_iou
from scripts.compare_small_eval import summarize

CLASSES=[0,1,2,3,5,7,9,10,11,12,13,56,57,58,60,62]

def main():
    torch.set_num_threads(4)
    model=YOLO(str(ROOT/'yolo11n.pt'))
    policy=json.loads((WORK/'roi_tiled_frozen.json').read_text())
    settings=dict(classes={i:model.names[i] for i in CLASSES},confidence=.5,overlap_iou=.42,network_input=1280,
                  weights=str(ROOT/'yolo11n.pt'),policy='Fixed existing semantic-veto confidence/overlap, extended known foreground classes. No motion prerequisite.')
    (WORK/'semantic_frozen.json').write_text(json.dumps(settings,indent=2))
    review=ROOT/'output/field_review_20261208_r2'
    sources={r['id']:r['image'] for r in map(json.loads,BASE.read_text().splitlines())}
    sources.update({r['id']:r['image'] for r in map(json.loads,(ROOT/'output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl').read_text().splitlines())})
    sources.update({r['id']:str(review/r['image']) for r in json.loads((review/'batch.json').read_text())})
    results={}
    for stage in ['internal','independent_outdoor','field']:
        cache=WORK/'evaluation'/('semantic_'+stage+'.jsonl')
        if cache.exists():records=[json.loads(line) for line in cache.read_text().splitlines()]
        else:
            records=[]
            raw=WORK/'evaluation'/('roi_tiled_'+stage+'.jsonl')
            with cache.with_suffix('.partial').open('w') as output:
                for i,r in enumerate(map(json.loads,raw.read_text().splitlines())):
                    image=cv2.imread(sources[r['id']])
                    auxiliary=model.predict(image,imgsz=1280,conf=.5,iou=.45,device=0,rect=False,classes=CLASSES,verbose=False)[0].boxes.data.cpu().numpy().tolist()
                    kept=[p for p in r['predictions'] if not auxiliary or max(box_iou([p[:4]],[a[:4] for a in auxiliary])[0])<.42]
                    row={**r,'predictions':kept,'semantic_auxiliary':auxiliary}
                    output.write(json.dumps(row)+'\n')
                    records.append(row)
                    if i%200==0:print('semantic',stage,i,flush=True)
            cache.with_suffix('.partial').replace(cache)
        results[stage]=summarize(records,policy['threshold'],'tiles640_border')
    (WORK/'semantic_results.json').write_text(json.dumps(results,indent=2))
    print('SEMANTIC_COMPLETE',{k:(v['tp'],v['fp']) for k,v in results.items()},flush=True)

if __name__=='__main__':main()
