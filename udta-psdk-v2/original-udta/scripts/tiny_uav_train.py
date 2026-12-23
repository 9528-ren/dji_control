"""Fine-tune the previous P2 model on NPS small targets and positive/background rehearsal."""
import hashlib
import json
from time import perf_counter

import torch
from ultralytics import YOLO
from scripts.tiny_uav_prepare import PREVIOUS, WORK

INITIAL = PREVIOUS / "export/uav_p2.pt"
RUN = WORK / "runs/nps_p2"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    if RUN.exists():
        raise FileExistsError(f"Training run already exists: {RUN}")
    torch.set_num_threads(6)
    model = YOLO(str(INITIAL))
    assert model.names == {0:"UAV"} and model.model.stride.tolist() == [4,8,16,32]
    args = dict(data=str(WORK/"dataset/data.yaml"), project=str(RUN.parent), name=RUN.name,
                imgsz=640, epochs=6, batch=8, nbs=16, workers=4, device=0, seed=20261208,
                optimizer="AdamW", lr0=.0001, lrf=.2, warmup_epochs=.75,
                amp=True, deterministic=True, patience=6, mosaic=0., mixup=0., degrees=2.,
                translate=.03, scale=.12, fliplr=.5, hsv_h=.01, hsv_s=.25, hsv_v=.25,
                plots=False, save=True, save_period=2)
    (WORK/"train_parameters.json").write_text(json.dumps(dict(settings=args, initial=str(INITIAL),
        initial_sha256=sha(INITIAL), data_manifest_sha256=sha(WORK/"manifest.jsonl"),
        hardware=torch.cuda.get_device_name(0)),indent=2))
    started = perf_counter()
    model.train(**args)
    best = RUN/"weights/best.pt"
    last = RUN/"weights/last.pt"
    assert best.is_file() and last.is_file()
    (WORK/"training_complete.json").write_text(json.dumps(dict(best=str(best),best_sha256=sha(best),
        last=str(last),last_sha256=sha(last),elapsed_s=perf_counter()-started),indent=2))
    print("TRAINING_COMPLETE",best,flush=True)


if __name__=="__main__":
    main()
