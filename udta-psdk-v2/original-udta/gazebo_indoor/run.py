"""Generate Gazebo sequences and score the frozen desktop perception release."""
import argparse
import fcntl
import hashlib
import re
import json
import math
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

import cv2
import numpy as np
import torch

from indoor_sim.final_eval import configure_delivery, evaluate
from indoor_sim.final_model import OUT, WEIGHTS, Segmenter
from indoor_sim.imaging import apply_imaging
from indoor_sim.prepare import bounding_box, write_png

from .world import CASES, CLASSES, FOV, FPS, HEIGHT, KINDS, TARGET, WIDTH

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "output/gazebo_indoor/sequences"
SPLIT = "gazebo_harmonic"


def label_map(rgb):
    if not (np.array_equal(rgb[:,:,0],rgb[:,:,1]) and np.array_equal(rgb[:,:,0],rgb[:,:,2])):
        raise ValueError("Expected grayscale Gazebo semantic labels_map")
    result = rgb[:,:,0]
    if not set(np.unique(result)).issubset({0, TARGET, *CLASSES}):
        raise ValueError("Unexpected Gazebo label IDs")
    return result


def package(directory, case, target, count):
    with np.load(directory / "capture.npz") as raw:
        rgb, labels, depths, stamps = (raw[key] for key in ("rgb","labels","depth","stamp_ns"))
    present = case != "empty"
    if present:
        with np.load(directory / "amodal.npz") as raw:
            amodal = raw["labels"]
            if not np.array_equal(stamps,raw["stamp_ns"]):
                raise ValueError("Amodal capture simulation timestamps differ")
    else:
        amodal=np.zeros_like(labels)
    if len(stamps)!=count or np.any(np.diff(stamps)<=0):
        raise ValueError("Missing or out-of-order Gazebo frames")
    rows=[]
    for folder in ("semantic","depth","instance","amodal"):
        (directory/folder).mkdir()
    video=cv2.VideoWriter(str(directory/"input.mp4"),cv2.VideoWriter_fourcc(*"mp4v"),FPS,(WIDTH,HEIGHT))
    if not video.isOpened():
        raise RuntimeError("Could not open MP4 encoder")
    try:
        for index, (image, annotated, unobstructed, depth) in enumerate(zip(rgb,labels,amodal,depths)):
            ids=label_map(annotated)
            visible, full=ids==TARGET,label_map(unobstructed)==TARGET
            if np.any(visible & ~full):
                raise ValueError(f"Visible silhouette outside amodal reference at frame {index}")
            t=(int(stamps[index])-int(stamps[0]))/1e9
            image=cv2.cvtColor(image,cv2.COLOR_RGB2BGR)
            if case=="smear":
                image=apply_imaging(image,"motion_blur",t_s=t,seed=42,frame_index=index)
            video.write(image)
            semantic=np.zeros_like(ids)
            mm=np.zeros(ids.shape,np.uint16)
            valid=np.isfinite(depth)&(depth>0)
            mm[valid]=np.rint(depth[valid]*1000).clip(1,65535).astype(np.uint16)
            obstacles=[]
            for instance,cls in CLASSES.items():
                mask=ids==instance
                if not mask.any():
                    continue
                if not valid[mask].all():
                    raise ValueError(f"Incomplete depth for label {instance} in frame {index}")
                semantic[mask]=cls
                obstacles.append(dict(instance_id=instance,class_id=cls,bbox_xywh=bounding_box(mask),
                                      distance_m=float(np.median(depth[mask]))))
            semantic[visible]=6
            paths={}
            for folder,data in (("semantic",semantic),("depth",mm),("instance",ids),
                                ("amodal",full.astype(np.uint8)*255)):
                path=f"{folder}/{index:06d}.png"
                write_png(directory/path,data)
                paths[f"{folder}_path"]=path
            vb,ab=bounding_box(visible),bounding_box(full)
            state="absent"
            if present:
                state="out_of_view" if ab is None else "occluded"
                if vb is not None:
                    state="visible" if np.array_equal(visible,full) else "partial"
            rows.append(dict(frame=index,time_s=t,visibility=state,visible_bbox_xywh=vb,
                             amodal_bbox_xywh=ab,obstacles=obstacles,**paths))
    finally:
        video.release()
    (directory/"truth.jsonl").write_text("".join(json.dumps(row)+"\n" for row in rows))
    settings=dict(width=WIDTH,height=HEIGHT,fps=FPS,hfov_deg=math.degrees(FOV),
                  mount_height=1.10 if case=="near" else 1.65)
    (directory/"manifest.json").write_text(json.dumps(dict(target_type=target,case=case,frames=count,
                                                settings=settings,source="Gazebo Sim 8"),indent=2))


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--case",choices=CASES,nargs="+",default=CASES)
    parser.add_argument("--target",choices=KINDS,nargs="+",default=KINDS)
    parser.add_argument("--run-id", help="Create or resume an independent run.")
    args=parser.parse_args()
    if args.run_id and not re.fullmatch(r"[a-zA-Z0-9_-]+", args.run_id):
        parser.error("--run-id accepts letters, digits, hyphens and underscores")
    split = f"{SPLIT}_{args.run_id}" if args.run_id else SPLIT
    data = DATA.parent / split if args.run_id else DATA
    data.mkdir(parents=True,exist_ok=True)
    with (data/".run.lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        run(args, data, split)


def run(args, data, split):
    manifest=json.loads((OUT/"release_manifest.json").read_text())
    for path, digest in manifest["sha256"].items():
        if not path.endswith(".torchscript") and hashlib.sha256((ROOT/path).read_bytes()).hexdigest()!=digest:
            raise ValueError(f"Weights differ from release manifest: {path}")
    torch.set_num_threads(2)
    cv2.setNumThreads(1)
    model=Segmenter().eval()
    model.load_state_dict(torch.load(WEIGHTS,map_location="cpu",weights_only=True))
    configure_delivery(model)
    for case in args.case:
        for target in args.target:
            directory=data/f"{target}_{case}"
            if not (directory/"manifest.json").is_file():
                print(f"Capturing {directory.name}",flush=True)
                with TemporaryDirectory(dir=data,prefix=f".{directory.name}-") as tmp:
                    stage=Path(tmp)
                    command=["/usr/bin/python3","-m","gazebo_indoor.capture",str(stage),
                             "--case",case,"--target",target]
                    try:
                        subprocess.run(command,check=True,timeout=100)
                        if case!="empty":
                            subprocess.run(command+["--amodal"],check=True,timeout=100)
                        package(stage,case,target,40)
                    except Exception:
                        for log in stage.glob("*.log"):
                            print(log.read_text()[-4000:],flush=True)
                        raise
                    stage.rename(directory)
            with torch.inference_mode():
                evaluate(directory,model,split)
    from .report import write_report
    write_report(data,OUT/split)


if __name__=="__main__":
    main()
