"""Use visually confirmed tower areas from the existing development split."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
import torch
import yaml

from scripts.field_adapt_data import read_json, read_jsonl, sha, write_json
from scripts.field_adapt_edge import R2, WORK, begin, development, initial
from scripts.field_adapt_scale import frame_rows
from scripts.field_adapt_scale_data import extra_rows
from scripts.field_adapt_train import centered_rect, save_patch
from scripts.public_joint_prepare import export
from scripts.refine_r2_prepare import positive_guard

# Marked on training/development source frames, with no boxes from the regression set.
TRAIN_ANCHORS = ((372,565),(418,956),(456,943),(492,972),(533,960))
VALIDATION_ANCHORS = ((599,1390),(637,1422),(702,1728))
VALIDATION_FRAMES = (599,607,617,622,632,637,647,652,662,667,677,692,697,702)


def patch(row, x, size, offset, folder, kind):
    image=cv2.imread(row["image"])
    if image is None:
        raise FileNotFoundError(row["image"])
    y=228+offset
    matched=[x-3,y-3,x+3,y+3]
    rect=centered_rect(image,matched,size)
    if not positive_guard(row["truth"]+row["review"]["ignore"],rect):
        return None
    a,b,c,d=rect
    crop=image[b:d,a:c]
    max_side=960
    if max(crop.shape[:2])>max_side:
        factor=max_side/max(crop.shape[:2])
        crop=cv2.resize(crop,(round(crop.shape[1]*factor),round(crop.shape[0]*factor)),interpolation=cv2.INTER_AREA)
    result=save_patch(folder,row,f"pylon_{size}",crop,[],kind,rect)
    result["annotation_origin"]="Visually reviewed transmission tower, confirmed no UAV within crop."
    return result


def make_sheets(work, manifest):
    panels=[]
    for row in manifest:
        image=cv2.imread(row["image"])
        pane=cv2.resize(image,(208,208),interpolation=cv2.INTER_AREA)
        pane=cv2.copyMakeBorder(pane,20,0,0,0,cv2.BORDER_CONSTANT)
        cv2.putText(pane,f"{row['split']} {row['frame']} {row['rect'][2]-row['rect'][0]}px",
                    (5,15),cv2.FONT_HERSHEY_SIMPLEX,.46,(255,255,255),1,cv2.LINE_AA)
        panels.append(pane)
    for offset in range(0,len(panels),20):
        bank=panels[offset:offset+20]
        bank.extend([np.zeros_like(bank[0])]*(-len(bank)%5))
        page=np.vstack([np.hstack(bank[i:i+5]) for i in range(0,len(bank),5)])
        assert cv2.imwrite(str(work/"review"/f"pylon_{offset//20}.jpg"),page)


def prepare(work):
    begin(work)
    (work/"review").mkdir(exist_ok=True)
    folder=work/"pylon_crops"
    folder.mkdir(exist_ok=True)
    train=frame_rows("train")+extra_rows(R2,"train")
    allowed={row["id"] for row in train}
    cases=[]
    for split,rows,anchors in (("train",train,TRAIN_ANCHORS),("validation",development(),VALIDATION_ANCHORS)):
        frames,coordinates=zip(*anchors)
        rows=[row for row in rows if "0007" in row["source"]]
        if split=="train":
            chosen=[row for row in rows if row["frame"] in frames or 443<=row["frame"]<=533]
        else:
            chosen=[row for row in rows if row["frame"] in VALIDATION_FRAMES]
        for row in sorted(chosen,key=lambda r:r["frame"]):
            x=float(np.interp(row["frame"],frames,coordinates))
            sizes=(512,784,1120,1440) if split=="train" else (784,)
            offsets=(0,70,-30,50)
            for size,offset in zip(sizes,offsets):
                result=patch(row,x,size,offset,folder,"flight_pylon_train" if split=="train" else "flight_pylon_validation")
                if result is not None:
                    cases.append(result)
    assert all(row["parent"] in allowed for row in cases if row["split"]=="train")
    write_json(work/"pylon_crops.json",cases)
    make_sheets(work,cases)
    print("PYLON_CROPS",dict(Counter(row["kind"] for row in cases)),flush=True)


def validated_crops(work):
    cases=read_json(work/"pylon_crops.json")
    human_checked=read_json(work/"review/pylon_review.json")
    assert set(human_checked["checked_ids"])=={row["id"] for row in cases}
    rejected=set(human_checked["excluded"])
    assert rejected<=set(human_checked["checked_ids"])
    return [row for row in cases if row["id"] not in rejected]


def tower_development(work):
    return [{**row,"truth":[],"review":{"status":"reviewed_negative","ignore":[]},
             "scenario":"transmission_tower_development"} for row in validated_crops(work) if row["split"]=="val"]


def train(work):
    from ultralytics import YOLO

    begin(work)
    source,_=initial()
    crops=validated_crops(work)
    added=[row for row in crops if row["split"]=="train"]
    valid=[row for row in crops if row["split"]=="val"]
    carries=read_jsonl(R2/"training_manifest.jsonl")
    rows=carries+added+valid
    assert len(rows)==len({r["id"] for r in rows})
    assert not (work/"runs/pylon").exists()
    for split in ("train","val"):
        export(work,[row for row in rows if row["split"]==split],split)
    (work/"dataset/data.yaml").write_text(yaml.safe_dump(dict(path=str(work/"dataset"),
         train="images/train",val="images/val",names={0:"UAV"})))
    manifest=work/"training_manifest.jsonl"
    manifest.write_text("".join(json.dumps(r)+"\n" for r in rows))
    os.environ["WANDB_MODE"]="disabled"
    os.environ["YOLO_CONFIG_DIR"]=str(work/"ultralytics_config")
    torch.set_num_threads(6)
    parameters=dict(data=str(work/"dataset/data.yaml"),project=str(work/"runs"),name="pylon",
        device=0,imgsz=640,batch=8,epochs=5,seed=20261209,deterministic=True,workers=4,amp=True,
        optimizer="AdamW",lr0=.00006,lrf=.2,nbs=16,warmup_epochs=.55,patience=5,
        mosaic=0.,mixup=0.,hsv_h=.012,hsv_s=.18,hsv_v=.22,degrees=1.5,
        translate=.045,scale=.21,fliplr=.5,plots=False,save=True,nms=False)
    write_json(work/"training_audit.json",dict(source=str(source),source_sha256=sha(source),
        training_crops=len(added),development_crops=len(valid),training_frames=len({r["parent"] for r in added}),
        development_frames=len({r["parent"] for r in valid}),parameters=parameters,
        split_sha256=sha(manifest),review_sha256=sha(work/"review/pylon_review.json")))
    started=perf_counter()
    YOLO(str(source)).train(**parameters)
    weights=[work/"runs/pylon/weights"/f"{kind}.pt" for kind in ("best","last")]
    write_json(work/"training_complete.json",dict(seconds=perf_counter()-started,
        weights={str(path):sha(path) for path in weights}))
    print("PYLON_TRAINING_DONE",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("prepare","train"),required=True)
    args=parser.parse_args()
    cv2.setNumThreads(2)
    {"prepare":prepare,"train":train}[args.stage](args.work)
