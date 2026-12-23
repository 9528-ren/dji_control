"""Offline replay for recorded camera imagery, optional rectified-camera calibration."""
import argparse
import csv
import json
import math
import os
from tempfile import NamedTemporaryFile
from pathlib import Path

import cv2
import torch

from .components import FILTER
from .fallback import Fallback
from .final_eval import predict, configure_delivery
from .temporal import ShortTrack
from .final_model import WEIGHTS, TARGETS, Segmenter
from .health import CameraHealth


@torch.inference_mode()
def run(args):
    cap=cv2.VideoCapture(str(args.video))
    fps=cap.get(cv2.CAP_PROP_FPS)
    if not cap.isOpened() or not math.isfinite(fps) or fps<=0:
        raise ValueError("Unreadable input or missing frame rate")
    cal=json.loads(args.calibration.read_text()) if args.calibration else {}
    if args.calibration and (not {"width","height","fy","cy","height_m","pitch_down_deg"} <= cal.keys()
            or not all(math.isfinite(cal[k]) for k in ("fy","cy","height_m","pitch_down_deg"))
            or min(cal["fy"],cal["height_m"])<=0):
        raise ValueError("Invalid rectified camera calibration")
    times=None
    if args.timestamps:
        with args.timestamps.open() as f:
            times=[float(row["time_s"]) for row in csv.DictReader(f)]
    health=CameraHealth(fps)
    torch.set_num_threads(2)
    model=Segmenter().eval()
    model.load_state_dict(torch.load(WEIGHTS,map_location="cpu",weights_only=True))
    configure_delivery(model)
    bridge=ShortTrack()
    prior=None
    missed=0
    index=0
    if args.output.exists():
        cap.release()
        raise FileExistsError(args.output)
    temporary=None
    try:
        with NamedTemporaryFile(mode="w",dir=args.output.parent,delete=False) as f:
            temporary=Path(f.name)
            while True:
                ok,image=cap.read()
                if not ok:
                    break
                if cal and image.shape[:2]!=(cal["height"],cal["width"]):
                    raise ValueError("Resolution differs from calibration")
                if times is not None and index>=len(times):
                    raise ValueError("Missing timestamp")
                stamp=times[index] if times is not None else index/fps
                status=health.check(image,stamp)
                target=None
                objects=[]
                if status=="ok":
                    _,_,objects,match=predict(model,image,args.target,cal.get("fy"),prior,
                                              mount_height=cal.get("height_m"),cy=cal.get("cy"),
                                              pitch_down=math.radians(cal.get("pitch_down_deg",0)))
                    if match is None:
                        missed+=1
                        if missed>=4:
                            prior=None
                    else:
                        target,prior=match
                        missed=0
                    if args.target!="drone":
                        target,state=bridge.update(image,target,fps)
                    else:
                        state="observed" if target is not None else "search"
                else:
                    bridge=ShortTrack()
                    state="invalid_input"
                    prior=None
                    missed=0
                f.write(json.dumps(dict(frame=index,time_s=stamp if math.isfinite(stamp) else None,
                                       camera_status=status,target_state=state,target_box=target,obstacles=objects),
                                   allow_nan=False)+"\n")
                index+=1
        if not index or (times is not None and len(times)!=index):
            raise ValueError("Frame and timestamp counts differ")
        os.link(temporary,args.output)
    finally:
        cap.release()
        if temporary is not None:
            temporary.unlink(missing_ok=True)
    print(f"Decoded {index} frames to {args.output}")


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("video",type=Path)
    p.add_argument("--target",choices=TARGETS,required=True)
    p.add_argument("--output",type=Path,required=True)
    p.add_argument("--calibration",type=Path)
    p.add_argument("--timestamps",type=Path)
    run(p.parse_args())
