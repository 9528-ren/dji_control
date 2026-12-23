"""Check the trained standard-NMS head as a separate inference factor."""
from pathlib import Path
import json
from time import perf_counter
import cv2
import torch
from scripts.field_p2_prepare import ROOT,WORK,BASE
from scripts.field_p2_evaluate import Detector,THRESHOLDS
from scripts.field_p2_verify_roi import refine
from scripts.compare_small_eval import infer,summarize

class StandardHead(Detector):
    def predict(self,image):
        r=self.model.predict(image,imgsz=self.size,conf=.05,iou=.45,device=0,
                             rect=False,verbose=False,max_det=300,nms=True)[0].boxes.data.cpu().numpy()
        return r[r[:,5]==0,:5].tolist()


def run(stage,rows,global_model,local):
    path=WORK/'evaluation'/('standard_'+stage+'.jsonl')
    if path.exists():return [json.loads(line) for line in path.read_text().splitlines()]
    results=[]
    with path.with_suffix('.partial').open('w') as output:
        for i,row in enumerate(rows):
            image=cv2.imread(row['image'])
            proposals,_=infer(global_model,image,'full1280')
            boxes,crops=refine(local,image,proposals)
            result=dict(id=row['id'],width=image.shape[1],height=image.shape[0],truth=row['boxes'],predictions=boxes)
            output.write(json.dumps(result)+'\n')
            results.append(result)
            if i%200==0:print(stage,i,len(rows),flush=True)
    path.with_suffix('.partial').replace(path)
    return results


def main():
    torch.set_num_threads(4)
    previous=json.loads((WORK/'frozen.json').read_text())['choice']
    global_model=StandardHead(Path(previous['weights']),1280)
    local=StandardHead(Path(previous['weights']),640)
    native=[r for r in map(json.loads,BASE.read_text().splitlines()) if r['split']=='val']
    internal=run('internal',native,global_model,local)
    curve={str(t):summarize(internal,t) for t in THRESHOLDS}
    eligible=[(float(t),m) for t,m in curve.items() if m['precision']>=.9 and m['recall']>=.9]
    precision_only=[(float(t),m) for t,m in curve.items() if m['precision']>=.9]
    threshold,metrics=max(eligible or precision_only or [(float(t),m) for t,m in curve.items()],key=lambda x:x[1]['small_f2'])
    (WORK/'standard_frozen.json').write_text(json.dumps(dict(weights=previous['weights'],head='one-to-many plus NMS0.45',threshold=threshold,internal=metrics,curve=curve),indent=2))
    source={r['id']:r for r in map(json.loads,(ROOT/'output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl').read_text().splitlines())}
    cached=[json.loads(line) for line in (WORK/'evaluation/independent_outdoor_selected.jsonl').read_text().splitlines()]
    independent=[source[r['id']] for r in cached]
    review=ROOT/'output/field_review_20261208_r2'
    field=[dict(id=r['id'],image=str(review/r['image']),boxes=r['review']['boxes']) for r in json.loads((review/'exports/field_test_20261208_120306/manifest.json').read_text())]
    result={name:summarize(run(name,rows,global_model,local),threshold) for name,rows in [('independent_outdoor',independent),('field',field)]}
    (WORK/'standard_results.json').write_text(json.dumps(result,indent=2))
    print('STANDARD_HEAD_COMPLETE',{k:(v['tp'],v['fp']) for k,v in result.items()},flush=True)

if __name__=='__main__':main()
