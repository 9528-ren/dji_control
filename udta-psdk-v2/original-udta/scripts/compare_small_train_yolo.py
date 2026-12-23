"""Train the official YOLO11s candidate on the frozen public R2 split."""
import hashlib
import json
import os
from pathlib import Path
import time

WORK = Path('/media/stafff/data2/UDTA_training/small_target_compare_20261208')
DATA = Path('/media/stafff/data2/UDTA_training/small_hardneg_20261208_r2')


def main():
    os.environ['YOLO_CONFIG_DIR'] = str(WORK / 'ultralytics_config')
    os.environ['WANDB_MODE'] = 'disabled'
    import torch
    from ultralytics import YOLO
    torch.set_num_threads(8)
    parameters = dict(data=str(DATA / 'dataset/data.yaml'), epochs=18,
                      imgsz=640, batch=8, workers=4, device=0, seed=20261208,
                      deterministic=True, patience=5, project=str(WORK / 'runs'),
                      name='yolo11s', optimizer='AdamW', lr0=.0003, lrf=.1,
                      warmup_epochs=1., amp=True, mosaic=.1, close_mosaic=3,
                      mixup=0., degrees=3., translate=.06, scale=.3, fliplr=.5,
                      hsv_h=.015, hsv_s=.5, hsv_v=.4, plots=False, cache=False,
                      save=True, save_period=3)
    manifest = DATA / 'prepared/trainval_manifest.jsonl'
    metadata = dict(parameters=parameters,
                    manifest_sha256=hashlib.sha256(manifest.read_bytes()).hexdigest(),
                    pretrained_sha256=hashlib.sha256((WORK/'yolo11s.pt').read_bytes()).hexdigest(),
                    hardware=torch.cuda.get_device_name(0),
                    policy='Public split only. Existing field footage reserved for final replay.')
    (WORK / 'yolo11s_training_parameters.json').write_text(json.dumps(metadata, indent=2))
    started = time.time()
    YOLO(str(WORK / 'yolo11s.pt')).train(**parameters)
    (WORK / 'yolo11s_complete.json').write_text(json.dumps(dict(duration_s=time.time()-started)))


if __name__ == '__main__':
    main()
