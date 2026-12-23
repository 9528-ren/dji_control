"""Human-box-centered crops are diagnostic only, never field acceptance scores."""
from pathlib import Path
import json,os,hashlib
import cv2,numpy as np
from scripts.refine_r2_prepare import WORK,SOURCE
from scripts.public_joint_eval import Detector,Totals
from scripts.refine_r2_eval import filtered


def main():
    import torch
    torch.set_num_threads(4);cv2.setNumThreads(2);os.environ['YOLO_CONFIG_DIR']=str(WORK/'ultralytics_config')
    snapshot=json.loads((WORK/'field_evaluation/human_truth_snapshot.json').read_text())
    review=Path('/media/stafff/data2/UDTA_field/20261208_1034/blind_review40')
    selection=json.loads((WORK/'selection.json').read_text());results={};frames={}
    for name,weights in [('deployment',WORK/'baseline/train_init.pt'),('round1',SOURCE/'runs/joint_yolo26n_p2/weights/best.pt'),('round2',Path(selection['weights']))]:
        model=Detector(weights,640);total=Totals();logs=[]
        for item in snapshot['items']:
            truths=snapshot['reviews'][item['id']]['boxes'];assert len(truths)==1
            b=truths[0];cx=(b[0]+b[2])/2;cy=(b[1]+b[3])/2
            left=round(max(0,min(item['width']-1280,cx-640)));top=round(max(0,min(item['height']-960,cy-480)))
            image=cv2.imread(str(review/item['image']))[top:top+960,left:left+1280]
            local=[[x1-left,y1-top,x2-left,y2-top] for x1,y1,x2,y2 in truths];pred=filtered(model.detect(image),.25)
            hits,_=total.add(local,pred,640,(0,0,1280,960))
            logs.append(dict(id=item['id'],time_s=item['time_s'],source=item['source_id'],roi=[left,top,left+1280,top+960],truth=local,predictions=pred,hits=sorted(hits),input_wh=[(b[2]-b[0])*.5,(b[3]-b[1])*.5]))
        results[name]=total.result();frames[name]=logs;print('DIAGNOSTIC_CROP',name,results[name]['tp'],'/',results[name]['targets'],flush=True)
        del model;torch.cuda.empty_cache()
    (WORK/'field_evaluation/crop_diagnostic.json').write_text(json.dumps(dict(scope='Uses human GT to position1280x960 crop from original4K. Conf0.25, network640. This is NOT an automatic search or deployable benchmark; cannot select model from field results.',results=results,frames=frames),indent=2))


if __name__=='__main__':main()
