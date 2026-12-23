"""Train the second-round P2 checkpoint from pre-public-training weights."""
from pathlib import Path
import os,json,hashlib,time,argparse
from scripts.refine_r2_prepare import WORK


def main(w=WORK,name='refine_r2',epochs=18,batch=8):
    os.environ['YOLO_CONFIG_DIR']=str(w/'ultralytics_config');os.environ['MPLCONFIGDIR']=str(w/'mplconfig');os.environ['WANDB_MODE']='disabled'
    import torch
    from ultralytics import YOLO
    torch.set_num_threads(8)
    audit=json.loads((w/'prepared/split_audit.json').read_text())
    assert audit.get('visual_qc') and not audit['parent_group_leaks'] and torch.cuda.is_available()
    if (w/'runs'/name).exists():raise ValueError('Preserve existing training run; choose --name or a fresh --work')
    model=YOLO(str(w/'baseline/train_init.pt'))
    assert model.names=={0:'UAV'} and model.model.stride.tolist()==[4.,8.,16.,32.]
    params=dict(data=str(w/'dataset/data.yaml'),epochs=epochs,imgsz=640,batch=batch,workers=4,device=0,seed=20261208,
        deterministic=True,patience=5,project=str(w/'runs'),name=name,exist_ok=False,
        optimizer='AdamW',lr0=.0003,lrf=.1,warmup_epochs=1.,freeze=0,amp=True,
        mosaic=.1,close_mosaic=3,mixup=0.,degrees=3.,translate=.06,scale=.3,fliplr=.5,
        hsv_h=.015,hsv_s=.5,hsv_v=.4,plots=False,cache=False,save=True,save_period=3)
    sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
    (w/'training_parameters.json').write_text(json.dumps(dict(parameters=params,initial_sha256=sha(w/'baseline/train_init.pt'),
      manifest_sha256=sha(w/'prepared/trainval_manifest.jsonl'),gpu=torch.cuda.get_device_name(0),torch=torch.__version__,
      policy='No FRED or real-flight frame in training; prior fine-tuned checkpoint not used to initialize'),indent=2))
    start=time.time();model.train(**params)
    checkpoint=w/'runs'/name/'weights/best.pt'
    (w/'training_complete.json').write_text(json.dumps(dict(best=str(checkpoint),sha256=sha(checkpoint),duration_s=time.time()-start,
         provisional='Ultralytics mAP best; final saved checkpoint selection still requires small-object/precision validation'),indent=2))
    print('REFINE_TRAINING_COMPLETE',checkpoint,flush=True)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--work',type=Path,default=WORK);p.add_argument('--name',default='refine_r2');p.add_argument('--epochs',type=int,default=18);p.add_argument('--batch',type=int,default=8)
    a=p.parse_args();main(a.work,a.name,a.epochs,a.batch)
