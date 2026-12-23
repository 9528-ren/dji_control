"""Fine-tune the retained detector using only the audited public-data manifest."""
import hashlib
import json
import os
from time import perf_counter

from scripts.public_refine_prepare import WORK, INITIAL, read_rows


def main():
    os.environ['YOLO_CONFIG_DIR'] = str(WORK/'ultralytics_config')
    os.environ['WANDB_MODE'] = 'disabled'
    import torch
    from ultralytics import YOLO
    torch.set_num_threads(6)
    rows = read_rows(WORK/'manifest.jsonl')
    assert {r['source'] for r in rows} == {'MAV-VID','Halmstad','NPS-Drones'}
    assert not any('UDTA_field' in r['image'] for r in rows)
    if (WORK/'runs/balanced_p2').exists():
        raise FileExistsError(WORK/'runs/balanced_p2')
    parameters = dict(data=str(WORK/'dataset/data.yaml'),project=str(WORK/'runs'),name='balanced_p2',
        imgsz=640,epochs=8,batch=8,nbs=16,workers=4,device=0,seed=20261209,
        optimizer='AdamW',lr0=.00006,lrf=.2,warmup_epochs=.5,amp=True,deterministic=True,
        patience=8,mosaic=0.,mixup=0.,degrees=2.,translate=.04,scale=.15,fliplr=.5,
        hsv_h=.01,hsv_s=.3,hsv_v=.3,plots=False,save=True,save_period=2,cache=False)
    (WORK/'training_parameters.json').write_text(json.dumps(dict(parameters=parameters,
        initial=str(INITIAL),initial_sha256=hashlib.sha256(INITIAL.read_bytes()).hexdigest(),
        manifest_sha256=hashlib.sha256((WORK/'manifest.jsonl').read_bytes()).hexdigest(),
        gpu=torch.cuda.get_device_name()),indent=2))
    start = perf_counter()
    YOLO(str(INITIAL)).train(**parameters)
    (WORK/'training_complete.json').write_text(json.dumps(dict(elapsed_s=perf_counter()-start,
        best=str(WORK/'runs/balanced_p2/weights/best.pt'),last=str(WORK/'runs/balanced_p2/weights/last.pt')),indent=2))
    print('BALANCED_TRAINING_COMPLETE',flush=True)


if __name__ == '__main__':
    main()
