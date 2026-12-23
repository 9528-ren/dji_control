"""Evaluate a frozen synthetic model on the original matrix and unseen randomized rooms."""
import csv
import json
import math
import os
import time
from pathlib import Path
from tempfile import TemporaryDirectory

import cv2
import numpy as np
import torch

from .temporal import ShortTrack
from .fallback import Fallback
from .components import FILTER, filter_mask
from .benchmark import OUTPUT
from .evaluate import read_truth, tracking, score_objects, obstacle_perception
from .final_model import OUT, WEIGHTS, TARGETS, SIZE, Segmenter
from .prepare import read_cases, render_sequence
from .scene import IndoorScene

CATEGORIES = {1:4, 2:5, 3:8}


def holdouts(extra=False,combined=False):
    catalog = read_cases()
    seeds = ((8101,8102,8103,8211,8212,8213,9301,9302,9303) if extra else (8101,8102,8103))
    for seed in seeds + ((9401,9402,9403) if combined else ()):
        for target in TARGETS:
            name = f"{target}_room{seed}"
            dest = OUT / "holdout" / name
            existing = OUT.parent / "indoor_final" / "holdout" / name
            if (existing / "manifest.json").is_file():
                yield existing
                continue
            if not (dest / "manifest.json").is_file():
                case = dict(catalog["defaults"], layout="clutter", camera="translate", fps=12,
                            width=480,height=270,seed=seed, motion="turn", target_present=seed%10!=3,
                            imaging={1:"low_light",2:"motion_blur",3:"glare"}[seed%10])
                rng = np.random.default_rng(seed)
                scene = IndoorScene(480,270,layout="clutter")
                changes = {}
                moved = []
                for pos,size,idx,kind,color in scene.objects:
                    if idx not in changes:
                        changes[idx] = (np.array([rng.uniform(-1.6,1.6),rng.uniform(-1.4,1.8),0]),
                                        rng.uniform(.85,1.15,3))
                    shift,tint = changes[idx]
                    moved.append((pos+shift,size,idx,kind,np.clip(color*tint,0,255)))
                scene.objects = moved
                dest.parent.mkdir(parents=True,exist_ok=True)
                with TemporaryDirectory(dir=dest.parent) as tmp:
                    stage=Path(tmp)/"room"
                    stage.mkdir()
                    render_sequence(stage,case,name,target,scene)
                    os.rename(stage,dest)
            yield dest


def predict(model, image, target, focal, previous, *, mount_height=1.65, cy=None, pitch_down=0.):
    h,w = image.shape[:2]
    x = cv2.resize(image,SIZE,interpolation=cv2.INTER_AREA)
    x = torch.from_numpy(x).permute(2,0,1).unsqueeze(0).float()/255
    logits = model(x)[0]
    forest = getattr(model,"component_filter",None)
    mask = filter_mask(logits,forest) if forest is not None else logits.argmax(0).numpy().astype(np.uint8)
    mask = cv2.resize(mask,(w,h),interpolation=cv2.INTER_NEAREST)
    label = np.zeros_like(mask)
    depth = np.zeros((h,w),np.uint16)
    objects, candidates = [], []
    target_class = 4+TARGETS.index(target)
    target_mask=mask
    if hasattr(model,"target_model"):
        target_logits=model.target_model(x)[0]
        small=filter_mask(target_logits,model.target_filter)
        target_mask=cv2.resize(small,(w,h),interpolation=cv2.INTER_NEAREST)
    for cls in (*CATEGORIES,target_class):
        count, ids, stats, centers = cv2.connectedComponentsWithStats(((target_mask if cls==target_class else mask)==cls).astype(np.uint8))
        for i in range(1,count):
            x,y,bw,bh,area = map(int,stats[i])
            if area < max(5,w*h*.00008):
                continue
            if cls == target_class:
                candidates.append(([x,y,bw,bh],centers[i]))
                continue
            category = CATEGORIES[cls]
            pixels = ids==i
            label[pixels] = category
            obj = dict(class_id=category,bbox_xywh=[x,y,bw,bh])
            offset = y+bh-.5-(h/2 if cy is None else cy)
            vertical_ray = (math.sin(pitch_down) + math.cos(pitch_down)*offset/focal
                            if focal is not None else 0.)
            if vertical_ray>0 and focal is not None and vertical_ray*focal>2 and y+bh<h:
                z = mount_height/vertical_ray
                if 0.3<=z<=30:
                    depth[pixels]=round(1000*z)
                    obj["distance_m"]=z
            objects.append(obj)
    match=None
    if previous is not None and candidates:
        box,center=min(candidates,key=lambda item:np.linalg.norm(item[1]-previous))
        if np.linalg.norm(center-previous)<w*.18:
            match=(box,center)
    elif len(candidates)==1:
        match=candidates[0]
    if match is None and hasattr(model,"fallback"):
        match=model.fallback.find(image,target,previous)
    return label,depth,objects,match


def evaluate(sequence,model,split):
    dest=OUT/split/sequence.name
    if (dest/"metrics.json").is_file():
        return
    dest.parent.mkdir(exist_ok=True)
    meta=json.loads((sequence/"manifest.json").read_text())
    settings=meta["settings"]
    focal=settings["width"]/(2*math.tan(math.radians(settings["hfov_deg"])/2))
    with TemporaryDirectory(dir=dest.parent) as tmp:
        stage=Path(tmp)/"run"
        masks,depths=stage/"class",stage/"depth"
        masks.mkdir(parents=True)
        depths.mkdir()
        cap=cv2.VideoCapture(str(sequence/"input.mp4"))
        video=cv2.VideoWriter(str(stage/"preview.mp4"),cv2.VideoWriter_fourcc(*"mp4v"),
                              settings["fps"],(settings["width"],settings["height"]))
        if not video.isOpened():
            raise RuntimeError("preview encoder")
        previous=None
        bridge=ShortTrack() if hasattr(model,"target_model") and meta["target_type"]!="drone" else None
        missed=index=0
        try:
            with (stage/"frames.csv").open("w") as f,(stage/"objects.jsonl").open("w") as g:
                writer=csv.writer(f)
                writer.writerow(["frame","x","y","w","h","pipeline_ms","state"])
                while True:
                    start=time.perf_counter()
                    ok,image=cap.read()
                    if not ok:
                        break
                    labels,depth,objects,match=predict(
                        model, image, meta["target_type"], focal, previous,
                        mount_height=settings.get("mount_height", 1.65),
                    )
                    box=[""]*4
                    if match is not None:
                        box,previous=match
                        missed=0
                    else:
                        missed+=1
                        if missed>=4:
                            previous=None
                    state="observed" if match is not None else "search"
                    if bridge is not None:
                        tracked,state=bridge.update(image,box if match else None,settings["fps"])
                        box=tracked or [""]*4
                    elapsed=(time.perf_counter()-start)*1000
                    writer.writerow([index,*box,elapsed,state])
                    g.write(json.dumps(dict(frame=index,obstacles=objects))+"\n")
                    for folder,data in ((masks,labels),(depths,depth)):
                        if not cv2.imwrite(str(folder/f"{index:06}.png"),data):
                            raise IOError(folder)
                    for obj in objects:
                        x,y,bw,bh=obj["bbox_xywh"]
                        cv2.rectangle(image,(x,y),(x+bw,y+bh),(230,145,45),1)
                    if box[0]!="":
                        x,y,bw,bh=box
                        cv2.rectangle(image,(x,y),(x+bw,y+bh),(55,230,90) if state=="observed" else (30,180,250),2)
                    video.write(image)
                    index+=1
        finally:
            cap.release()
            video.release()
        truth=read_truth(sequence/"truth.jsonl")
        if len(truth)!=index:
            raise ValueError(f"Incomplete sequence {sequence}")
        metrics=dict(tracking=tracking(truth,stage/"frames.csv",.5,3,2),
                     objects=score_objects(truth,stage/"objects.jsonl",[4,5,8]),
                     perception=obstacle_perception(truth,sequence,None,depths,[4,5,8],masks,2))
        (stage/"metrics.json").write_text(json.dumps(metrics,indent=2))
        os.rename(stage,dest)
    print(f"Verified {split}/{sequence.name}",flush=True)


def configure_delivery(model):
    model.target_model=Segmenter().eval()
    model.target_model.load_state_dict(torch.load(OUT/"target_perception.pt",map_location="cpu",weights_only=True))
    model.target_filter=cv2.ml.RTrees_load(str(OUT/"target_components.xml"))
    model.component_filter=cv2.ml.RTrees_load(str(FILTER))
    model.fallback=Fallback()


def main(refined=False, fusion=False, delivery=False):
    torch.set_num_threads(2)
    cv2.setNumThreads(1)
    model=Segmenter().eval()
    model.load_state_dict(torch.load(WEIGHTS,map_location="cpu",weights_only=True))
    if fusion:
        model.fallback=Fallback()
    if refined or fusion:
        model.component_filter = cv2.ml.RTrees_load(str(FILTER))
    if delivery:
        configure_delivery(model)
    with torch.inference_mode():
        for sequence in holdouts(extra=refined or fusion or delivery,combined=delivery):
            evaluate(sequence,model,"delivery_rooms" if delivery else "release_rooms" if fusion else ("validated_rooms" if refined else "independent"))
        for path in sorted(OUTPUT.glob("*/manifest.json")):
            evaluate(path.parent,model,"delivery_matrix" if delivery else "release_matrix" if fusion else ("validated_matrix" if refined else "matrix"))


if __name__=="__main__":
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--refined",action="store_true")
    parser.add_argument("--fusion",action="store_true")
    parser.add_argument("--delivery",action="store_true")
    args=parser.parse_args()
    main(args.refined,args.fusion,args.delivery)
