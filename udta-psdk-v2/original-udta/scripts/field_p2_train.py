"""Fine-tune the P2 extension with public native-pixel crops."""
import os
from pathlib import Path
import json
import time
from scripts.field_p2_prepare import WORK

def main():
    if (WORK/'runs/native_p2').exists():
        raise FileExistsError('Preserve the existing run. Set UDTA_FIELD_P2_WORK to a fresh prepared directory.')
    os.environ['YOLO_CONFIG_DIR']=str(WORK/'ultralytics_config')
    os.environ['WANDB_MODE']='disabled'
    import torch
    from ultralytics import YOLO
    torch.set_num_threads(6)
    parameters=dict(data=str(WORK/'dataset/data.yaml'),epochs=12,imgsz=640,batch=8,workers=4,
                    device=0,seed=20261208,deterministic=True,patience=4,project=str(WORK/'runs'),
                    name='native_p2',exist_ok=False,optimizer='AdamW',lr0=.00015,lrf=.1,
                    warmup_epochs=1.,amp=True,nbs=16,mosaic=0.,mixup=0.,degrees=3.,
                    translate=.04,scale=.15,fliplr=.5,hsv_h=.01,hsv_s=.35,hsv_v=.3,
                    plots=False,cache=False,save=True,save_period=3)
    (WORK/'training_parameters.json').write_text(json.dumps(dict(parameters=parameters,gpu=torch.cuda.get_device_name(0)),indent=2))
    start=time.time()
    YOLO(str(WORK/'init.pt')).train(**parameters)
    (WORK/'training_complete.json').write_text(json.dumps(dict(duration_s=time.time()-start,best=str(WORK/'runs/native_p2/weights/best.pt')),indent=2))

if __name__=='__main__':main()
