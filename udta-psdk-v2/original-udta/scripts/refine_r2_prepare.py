"""Prepare small-object/negative augmentation without touching field holdouts."""
from pathlib import Path
from collections import Counter,defaultdict
import argparse,json,hashlib,random,os
import cv2,numpy as np,yaml
from scripts.public_joint_eval import Detector,source_canvas

SOURCE=Path('/media/stafff/data2/UDTA_training/public_joint_20261208')
WORK=Path('/media/stafff/data2/UDTA_training/small_hardneg_20261208_r2')
TINY_HOLDOUT={'mavvid_train_1','mavvid_train_41','mavvid_val_8'}


def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()


def save_label(work,row):
    folder=work/'dataset/labels'/row['split'];folder.mkdir(parents=True,exist_ok=True)
    image=work/'dataset/images'/row['split']/(row['id']+'.jpg');image.parent.mkdir(parents=True,exist_ok=True)
    if not image.exists():image.symlink_to(row['image'])
    lines=[]
    for x1,y1,x2,y2 in row['boxes']:
        lines.append(f"0 {(x1+x2)/2/row['width']:.9f} {(y1+y2)/2/row['height']:.9f} {(x2-x1)/row['width']:.9f} {(y2-y1)/row['height']:.9f}")
    (folder/(row['id']+'.txt')).write_text('\n'.join(lines)+('\n' if lines else ''))


def prepare_base(work):
    (work/'prepared').mkdir(parents=True,exist_ok=True);(work/'baseline').mkdir(exist_ok=True)
    rows=[json.loads(x) for x in (SOURCE/'prepared/trainval_manifest.jsonl').read_text().splitlines()]
    for r in rows:
        r['boxes']=list(map(list,dict.fromkeys(map(tuple,r['boxes']))))
        r['legacy_split']=r['split'];r['kind']='native'
        if r['split_group'] in TINY_HOLDOUT:r['split']='val'
        r['validation_cohort']='legacy' if r['legacy_split']=='val' else 'new_tiny' if r['split']=='val' else None
    (work/'prepared/base_manifest.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in rows))
    for r in rows:save_label(work,r)
    for name in ('train_init.pt','deployed_field_server.py','local_tiled_field_server.py'):
        p=work/'baseline'/name
        if not p.exists():p.symlink_to(SOURCE/'baseline'/name)
    p=work/'baseline/person.onnx'
    if not p.exists():p.symlink_to('/home/stafff/my_work/UDTA/output/field_retrieval_20261208/models/person.onnx')
    plan=dict(seed=20261208,training_sources=['MAV-VID','Halmstad RGB'],
              initial_checkpoint='Original pre-public-training deployment checkpoint; avoids warm-start leakage into newly held-out tiny sequences',
              extra_validation_groups=sorted(TINY_HOLDOUT),legacy_validation='Original 872 images retained unchanged',
              prior_round_comparison='Prior fine-tuned checkpoint may be compared fairly only on legacy validation; it has seen the newly held-out tiny groups',
              field_policy='Both real-flight clips from20261208_1034 held out together; no training or prediction until independent human truth is saved',
              selection='At fixed conf0.25/IoU0.5, choose saved checkpoint maximizing .6*F2(small<16px)+.4*F1(all) among precision>=0.80. If none qualifies, report gate failure and retain best diagnostic checkpoint. New independent footage not used to select.',
              augmentations='Source-GT-excluded background crops, extra 2x2 small-object mosaics and mild compression; provenance retained. No FRED or real-flight image used to train.',
              backend='YOLO26n-P2, same640 input and class0 UAV; deployment/tracker/control unchanged')
    (work/'plan.json').write_text(json.dumps(plan,indent=2))
    print('BASE',dict(Counter((r['source'],r['split']) for r in rows)),flush=True)
    return rows


def positive_guard(boxes,rect):
    x1,y1,x2,y2=rect
    for a,b,c,d in boxes:
        margin=max(24,.5*max(c-a,d-b))
        if min(x2,c+margin)>max(x1,a-margin) and min(y2,d+margin)>max(y1,b-margin):return False
    return True


def make_negatives(work,rows):
    saved=work/'prepared/negative_manifest.jsonl'
    if saved.exists():return [json.loads(x) for x in saved.read_text().splitlines()]
    import torch
    torch.set_num_threads(4);cv2.setNumThreads(2)
    detector=Detector(SOURCE/'runs/joint_yolo26n_p2/weights/best.pt',640)
    rng=random.Random(20261208);out=[]
    folder=work/'derived/negative';folder.mkdir(parents=True,exist_ok=True)
    train=[r for r in rows if r['split']=='train'];rng.shuffle(train)
    # Cover all training capture groups, prioritizing MAV building/industrial backgrounds.
    candidates=[r for r in train if r['source']=='MAV-VID'][:2200]
    candidates += [r for r in train if r['source']=='Halmstad'][:900]
    for n,r in enumerate(candidates):
        image=cv2.imread(r['image']);h,w=image.shape[:2]
        rects=[]
        if n<2200 and r['source']=='MAV-VID':
            canvas,_,content=source_canvas(image,[]);gain=min(1280/w,960/h)
            for _,(x,y,bw,bh),score in detector.detect(canvas):
                if score<.25:continue
                cx=(x+bw/2-content[0])/gain;cy=(y+bh/2-content[1])/gain
                cw=min(w,max(320,round(bw/gain*4)));ch=min(h,max(240,round(cw*.75)))
                left=round(max(0,min(w-cw,cx-cw/2)));top=round(max(0,min(h-ch,cy-ch/2)))
                rects.append(([left,top,left+cw,top+ch],'model_mined_source_gt_excluded',score))
        # Random proposals never derive negative truth from model silence.
        for _ in range(8):
            cw=min(w,rng.choice((480,640,800,960)));ch=min(h,round(cw*.75))
            left=rng.randint(0,w-cw);top=rng.randint(0,h-ch)
            rects.append(([left,top,left+cw,top+ch],'source_gt_excluded_background',None))
        used=0
        for rect,kind,score in rects:
            if not positive_guard(r['boxes'],rect):continue
            if used>=1 and kind!='model_mined_source_gt_excluded':continue
            x1,y1,x2,y2=rect;crop=image[y1:y2,x1:x2]
            if min(crop.shape[:2])<200 or crop.std()<10:continue
            identity=f"neg_{len(out):05d}";dest=folder/(identity+'.jpg')
            cv2.imwrite(str(dest),crop,[cv2.IMWRITE_JPEG_QUALITY,98])
            out.append(dict(id=identity,split='train',source=r['source'],kind=kind,image=str(dest),width=x2-x1,height=y2-y1,boxes=[],
                            parents=[r['id']],parent_groups=[r['split_group']],split_group=r['split_group'],rect=rect,mining_confidence=score,
                            truth_basis='Crop has zero intersection with any author UAV box expanded by max24px/half max-side; not model-generated negative truth'))
            used+=1
            if len(out)>=1800:break
        if n%300==0:print('NEGATIVE_MINING',n,len(out),flush=True)
        if len(out)>=1800:break
    saved.write_text(''.join(json.dumps(r)+'\n' for r in out));del detector;torch.cuda.empty_cache()
    return out


def mosaics(work,base,negatives):
    saved=work/'prepared/mosaic_manifest.jsonl'
    if saved.exists():return [json.loads(x) for x in saved.read_text().splitlines()]
    rng=random.Random(20261209);eligible=[]
    for r in base:
        if r['split']!='train' or not r['boxes']:continue
        gain=min(640/r['width'],480/r['height'])
        sides=[min(b[2]-b[0],b[3]-b[1])*gain for b in r['boxes']]
        if min(sides)>=6 and min(sides)<40:eligible.append(r)
    folder=work/'derived/mosaic';folder.mkdir(parents=True,exist_ok=True);out=[]
    for i in range(1400):
        chosen=rng.sample(eligible,3)+[rng.choice(negatives)];rng.shuffle(chosen)
        image=np.full((960,1280,3),114,np.uint8);boxes=[];sizes=[]
        for j,r in enumerate(chosen):
            frame=cv2.imread(r['image']);h,w=frame.shape[:2];gain=min(640/w,480/h)
            nw,nh=round(w*gain),round(h*gain);x=j%2*640+(640-nw)//2;y=j//2*480+(480-nh)//2
            image[y:y+nh,x:x+nw]=cv2.resize(frame,(nw,nh),interpolation=cv2.INTER_AREA)
            for a,b,c,d in r['boxes']:
                boxes.append([a*gain+x,b*gain+y,c*gain+x,d*gain+y]);sizes.append([.5*(c-a)*gain,.5*(d-b)*gain])
        assert all(min(wh)>=3 for wh in sizes)
        dest=folder/f'mosaic_{i:05d}.jpg';cv2.imwrite(str(dest),image,[cv2.IMWRITE_JPEG_QUALITY,85 if i%3==0 else 95])
        out.append(dict(id=f'mosaic_{i:05d}',split='train',source='MAV-VID+Halmstad',kind='2x2_small_object_augmentation',image=str(dest),width=1280,height=960,boxes=boxes,
                        parents=[r['id'] for r in chosen],parent_groups=[g for r in chosen for g in r.get('parent_groups',[r['split_group']])],split_group='train_augmentation',network640_target_wh=sizes))
    saved.write_text(''.join(json.dumps(r)+'\n' for r in out));return out


def main(work):
    cv2.setNumThreads(2);os.environ['YOLO_CONFIG_DIR']=str(work/'ultralytics_config')
    base=prepare_base(work);negative=make_negatives(work,base);mixed=mosaics(work,base,negative)
    rows=base+negative+mixed
    train_groups={r['split_group'] for r in base if r['split']=='train'};val_groups={r['split_group'] for r in base if r['split']=='val'}
    assert not train_groups&val_groups
    for r in negative+mixed:assert set(r['parent_groups'])<=train_groups
    for r in negative+mixed:save_label(work,r)
    (work/'prepared/trainval_manifest.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in rows))
    (work/'dataset/data.yaml').write_text(yaml.safe_dump(dict(path=str(work/'dataset'),train='images/train',val='images/val',names={0:'UAV'}),sort_keys=False))
    audit=dict(counts=dict(Counter(r['split'] for r in rows)),kinds=dict(Counter(r['kind'] for r in rows)),native_train_groups=len(train_groups),validation_groups=len(val_groups),parent_group_leaks=[],
               new_tiny_validation_groups=sorted(TINY_HOLDOUT),legacy_validation_images=sum(r['validation_cohort']=='legacy' for r in base),
               label_limits='Background negatives derived from author GT with exclusion margin; manually inspect representative crops. No new human labels claimed.',
               inherited_group_audit=str(SOURCE/'prepared/quality_audit.json'))
    (work/'prepared/split_audit.json').write_text(json.dumps(audit,indent=2));print('PREPARATION_COMPLETE',audit,flush=True)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--work',type=Path,default=WORK);main(p.parse_args().work)
