"""Curate paired failure examples after the independent scores are frozen."""
import json
from pathlib import Path
import cv2,numpy as np
from scripts.public_joint_eval import source_canvas


def main():
    w=Path('/media/stafff/data2/UDTA_training/public_joint_20261208')
    config=json.loads((w/'freeze.json').read_text())['config']
    load=lambda c:[json.loads(x) for x in (w/'evaluation'/('test_'+c)/'frames.jsonl').read_text().splitlines()]
    old={r['id']:r for r in load('baseline_640')};new=load(config)
    source={r['id']:r for r in map(json.loads,(w/'prepared/test_manifest.jsonl').read_text().splitlines())}
    picked={}
    for row in new:
        before=old[row['id']];stages=row['stages'];truth=row['truth']
        small={i for i,b in enumerate(truth) if min(b[2]-b[0],b[3]-b[1])*.5<16}
        merged=set(stages['merged_crop']['hits']);temporal=set(stages['after_temporal']['hits']);final=set(stages['final']['hits'])
        checks={'small_recovered':bool((merged-set(before['stages']['merged_crop']['hits']))&small),
                'small_still_missed':bool(small-merged),
                'motion_gate_rejected':bool(temporal-final),
                'unmatched_box_negative_scene':not truth and bool(stages['merged_crop']['unmatched_predictions']) and row['sequence']!='195'}
        for name,yes in checks.items():
            if yes and name not in picked:picked[name]=row
    out=w/'review_cases';out.mkdir(exist_ok=True);report=[]
    for name,row in picked.items():
        base,_,_=source_canvas(cv2.imread(source[row['id']]['image']),[])
        views=[]
        for label,stage in [('Baseline candidate',old[row['id']]['stages']['merged_crop']),('Frozen candidate',row['stages']['merged_crop']),('Frozen after gates',row['stages']['final'])]:
            image=base.copy()
            for box in row['truth']:
                x1,y1,x2,y2=map(round,box);cv2.rectangle(image,(x1,y1),(x2,y2),(0,230,0),2)
            for x1,y1,x2,y2,score in stage['boxes']:
                cv2.rectangle(image,(round(x1),round(y1)),(round(x2),round(y2)),(0,0,255),2)
                cv2.putText(image,f'{score:.2f}',(round(x1),max(16,round(y1))),cv2.FONT_HERSHEY_SIMPLEX,.6,(0,0,255),1)
            image=cv2.resize(image,(640,480));cv2.rectangle(image,(0,0),(640,30),(20,30,40),-1)
            cv2.putText(image,label,(8,22),cv2.FONT_HERSHEY_SIMPLEX,.6,(255,255,255),1)
            views.append(image)
        dest=out/(name+'.jpg');cv2.imwrite(str(dest),np.hstack(views))
        report.append(dict(kind=name,file=str(dest),id=row['id'],sequence=row['sequence'],time_s=row['timestamp_s'],
                           original_image=source[row['id']]['image'],original_boxes=source[row['id']]['boxes'],
                           fixed640_input_wh=[[(b[2]-b[0])*.5,(b[3]-b[1])*.5] for b in row['truth']],
                           scope='GT green; predictions red. Full frames; automatic case category, visual review needed for semantic false-positive attribution.'))
    (out/'cases.json').write_text(json.dumps(report,indent=2));print('CASES_COMPLETE',len(report))


if __name__=='__main__':main()
