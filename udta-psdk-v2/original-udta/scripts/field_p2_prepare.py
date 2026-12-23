"""Prepare native-pixel crops and a P2 extension while preserving pretrained P3-P5."""
from collections import Counter
from pathlib import Path
import hashlib
import json
import random
import os
import cv2
import numpy as np
import torch
import yaml
from ultralytics import YOLO

ROOT=Path(__file__).resolve().parents[1]
WORK=Path(os.environ.get('UDTA_FIELD_P2_WORK','/media/stafff/data2/UDTA_training/field_p2_20261208'))
BASE=ROOT/'output/small_hardneg_20261208_r2/prepared/base_manifest.jsonl'
PRETRAIN=ROOT/'output/off_the_shelf_20261208/yolo26s-drone-1280.pt'


def save(row):
    split=row['split']
    path=WORK/'dataset/images'/split/(row['id']+Path(row['image']).suffix)
    path.parent.mkdir(parents=True,exist_ok=True)
    if not path.exists():path.symlink_to(row['image'])
    labels=WORK/'dataset/labels'/split/(row['id']+'.txt')
    labels.parent.mkdir(parents=True,exist_ok=True)
    labels.write_text(''.join(f"0 {(a+c)/2/row['width']:.8f} {(b+d)/2/row['height']:.8f} {(c-a)/row['width']:.8f} {(d-b)/row['height']:.8f}\n" for a,b,c,d in row['boxes']))


def main():
    WORK.mkdir(parents=True,exist_ok=False)
    (WORK/'derived').mkdir()
    rng=random.Random(20261208)
    base=[json.loads(line) for line in BASE.read_text().splitlines()]
    validation=[r for r in base if r['split']=='val']
    train=[r for r in base if r['split']=='train' and r['boxes']]
    rng.shuffle(train)
    generated=[]
    # Stratified round-robin across source sequences, preserving all held-out groups.
    groups={}
    for r in train:groups.setdefault(r['split_group'],[]).append(r)
    candidates=[]
    while groups and len(candidates)<2200:
        for group in list(groups):
            candidates.append(groups[group].pop())
            if not groups[group]:del groups[group]
            if len(candidates)>=2200:break
    for i,row in enumerate(candidates):
        image=cv2.imread(row['image'])
        h,w=image.shape[:2]
        target=rng.choice(row['boxes'])
        for size in (640,1280):
            cw,ch=min(size,w),min(size,h)
            cx=(target[0]+target[2])/2+rng.uniform(-.15,.15)*cw
            cy=(target[1]+target[3])/2+rng.uniform(-.15,.15)*ch
            left=max(0,min(w-cw,round(cx-cw/2)))
            top=max(0,min(h-ch,round(cy-ch/2)))
            boxes=[]
            truncated=False
            for a,b,c,d in row['boxes']:
                if min(c,left+cw)<=max(a,left) or min(d,top+ch)<=max(b,top):continue
                if a<left or b<top or c>left+cw or d>top+ch:
                    truncated=True
                    break
                boxes.append([a-left,b-top,c-left,d-top])
            if truncated or not boxes:continue
            crop=image[top:top+ch,left:left+cw]
            # Mild compression and linear motion blur represent onboard video degradation.
            if (i+size)%5==0:
                kernel=np.zeros((3,3),np.float32)
                kernel[1,:]=1/3
                crop=cv2.filter2D(crop,-1,kernel)
            identity=f"crop_{i:05d}_{size}"
            path=WORK/'derived'/(identity+'.jpg')
            assert cv2.imwrite(str(path),crop,[cv2.IMWRITE_JPEG_QUALITY,88 if i%3==0 else 97])
            generated.append(dict(id=identity,image=str(path),width=cw,height=ch,boxes=boxes,split='train',
                                  parent=row['id'],split_group=row['split_group'],source=row['source'],
                                  rect=[left,top,left+cw,top+ch],original_video=row.get('original_video'),
                                  frame_index=row['frame_index'],timestamp_s=row['timestamp_s']))
    native=candidates[::4]
    for r in native:generated.append(r)
    negative_manifest=ROOT/'output/small_hardneg_20261208_r2/prepared/negative_manifest.jsonl'
    negatives=[r for r in map(json.loads,negative_manifest.read_text().splitlines()) if r['split_group'] in {r['split_group'] for r in train}]
    rng.shuffle(negatives)
    generated.extend(negatives[:800])
    allrows=generated+validation
    assert not {r['split_group'] for r in generated}&{r['split_group'] for r in validation}
    assert not any('fred' in r['image'].lower() or 'UDTA_field' in r['image'] for r in allrows)
    for r in allrows:save(r)
    (WORK/'manifest.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in allrows))
    (WORK/'dataset/data.yaml').write_text(yaml.safe_dump(dict(path=str(WORK/'dataset'),train='images/train',val='images/val',names={0:'UAV'})))
    import ultralytics
    original=Path(ultralytics.__file__).parent/'cfg/models/26/yolo26.yaml'
    config=yaml.safe_load(original.read_text())
    config.update(nc=1,scale='s')
    config['head']=config['head'][:-1]+[[16,1,'nn.Upsample',[None,2,'nearest']],[[23,2],1,'Concat',[1]],[-1,2,'C3k2',[256,True]],[[25,16,19,22],1,'Detect',['nc']]]
    architecture=WORK/'yolo26s_field_p2.yaml'
    architecture.write_text(yaml.safe_dump(config,sort_keys=False))
    torch.set_num_threads(4)
    source=YOLO(str(PRETRAIN)).model
    target=YOLO(str(architecture))
    state=target.model.state_dict()
    transferred=[]
    for key,value in source.state_dict().items():
        pieces=key.split('.')
        index=int(pieces[1])
        if index==23:
            pieces[1]='26'
            if pieces[2] in ('cv2','cv3','one2one_cv2','one2one_cv3'):
                pieces[3]=str(int(pieces[3])+1)
        destination='.'.join(pieces)
        if destination not in state:continue
        current=state[destination]
        if current.shape==value.shape:
            state[destination]=value.clone()
            transferred.append((key,destination,value.numel()))
        elif current.shape[0]==1 and value.shape[0]==4 and current.shape[1:]==value.shape[1:]:
            state[destination]=value[:1].clone()
            transferred.append((key,destination,current.numel()))
    target.model.load_state_dict(state,strict=True)
    assert target.model.stride.tolist()==[4.,8.,16.,32.]
    assert all(torch.equal(source.state_dict()[k],target.model.state_dict()[k]) for k in source.state_dict() if int(k.split('.')[1])<23)
    target.save(str(WORK/'init.pt'))
    audit=dict(counts=dict(Counter(r['split'] for r in allrows)),validation_native_frames=len(validation),
               train_groups=len({r['split_group'] for r in generated}),validation_groups=len({r['split_group'] for r in validation}),
               transferred_tensor_elements=sum(r[2] for r in transferred),model_tensor_elements=sum(t.numel() for t in state.values()),
               transfer=transferred,pretrained_sha256=hashlib.sha256(PRETRAIN.read_bytes()).hexdigest(),
               manifest_sha256=hashlib.sha256((WORK/'manifest.jsonl').read_bytes()).hexdigest(),
               provenance='P2 high-resolution branch based on the small-target idea. Existing pretrained P3/P4/P5 paths retained. Not an author SPAE implementation.',
               class_mapping='Publisher drone0 retained as UAV0. Other source classes removed from output.',
               limitations='Training crop boxes from public authors. Background truth is annotation-excluded, not manually verified. Source-web reuse in third-party pretrain not exhaustively audited.')
    (WORK/'audit.json').write_text(json.dumps(audit,indent=2))
    print(audit['counts'],audit['transferred_tensor_elements'],audit['model_tensor_elements'],flush=True)

if __name__=='__main__':main()
