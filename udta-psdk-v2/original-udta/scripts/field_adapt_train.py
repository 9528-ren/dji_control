"""Fine-tune only on reviewed development frames and existing public rehearsal data."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import random
from time import perf_counter

import cv2
import numpy as np
import yaml

from scripts.compare_small_eval import positions
from scripts.field_adapt_data import PREVIOUS, WORK, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_eval import reviewed_rows
from scripts.public_joint_eval import box_iou, source_canvas
from scripts.public_joint_prepare import export
from scripts.refine_r2_prepare import positive_guard


def intersect(box, rect):
    a,b,c,d=box
    left,top,right,bottom=rect
    return min(c,right)>max(a,left) and min(d,bottom)>max(b,top)


def remap_crop(boxes, rect):
    left,top,right,bottom=rect
    selected=[]
    for a,b,c,d in boxes:
        if not intersect((a,b,c,d),rect):
            continue
        if a<left or b<top or c>right or d>bottom:
            return None
        selected.append([a-left,b-top,c-left,d-top])
    return selected


def centered_rect(image, box, side, dx=0., dy=0.):
    height,width=image.shape[:2]
    a,b,c,d=box[:4]
    cw,ch=min(width,side),min(height,side)
    left=max(0,min(width-cw,round((a+c-cw)/2+dx*cw)))
    top=max(0,min(height-ch,round((b+d-ch)/2+dy*ch)))
    return left,top,left+cw,top+ch


def mine(work):
    rows=reviewed_rows(work,"train")
    images=work/"review/hard_negatives"
    images.mkdir(exist_ok=True)
    banks={name:{r["id"]:r for r in read_jsonl(work/"predictions"/f"train_{name}.jsonl")}
           for name in ("old","public")}
    # Sample across the development time range and keep a few spatially distinct
    # false proposals per frame. Final negative truth comes from visual review.
    collection=[]
    recent=[]
    for row in rows[::2]:
        image=cv2.imread(str(work/row["image"]))
        truth=row["truth"]+row["review"]["ignore"]
        predictions=sorted((p for bank in banks.values() for p in bank[row["id"]]["predictions"]["tiles1920"]["boxes"]),
                           key=lambda p:p[4],reverse=True)
        local=[]
        for prediction in predictions:
            if prediction[4]<.32:
                break
            side=max(210,min(768,round(4*max(prediction[2]-prediction[0],prediction[3]-prediction[1]))))
            rect=centered_rect(image,prediction,side)
            if not positive_guard(truth,rect):
                continue
            if local and max(box_iou([rect],local)[0])>.3:
                continue
            previous=[r["rect"] for r in recent if r["source"]==row["source"]
                      and row["time_s"]-r["time_s"]<1.4]
            if previous and max(box_iou([rect],previous)[0])>.5:
                continue
            local.append(rect)
            a,b,c,d=rect
            key=f"neg_{len(collection):03d}"
            pane=cv2.resize(image[b:d,a:c],(248,248),interpolation=cv2.INTER_AREA)
            x1,y1,x2,y2,confidence=prediction
            cv2.rectangle(pane,(round((x1-a)*248/(c-a)),round((y1-b)*248/(d-b))),
                (round((x2-a)*248/(c-a)),round((y2-b)*248/(d-b))),(30,210,240),1)
            pane=cv2.copyMakeBorder(pane,24,0,0,0,cv2.BORDER_CONSTANT)
            cv2.putText(pane,f'{key}  {row["time_s"]:.2f}s  {confidence:.2f}',(4,17),
                        cv2.FONT_HERSHEY_SIMPLEX,.49,(230,230,230),1,cv2.LINE_AA)
            cv2.imwrite(str(images/f"{key}.jpg"),pane)
            record=dict(id=key,parent=row["id"],source=row["source"],frame=row["frame"],time_s=row["time_s"],
                        rect=rect,prediction=prediction)
            collection.append(record)
            recent.append(record)
            if len(local)>=2:
                break
    write_json(work/"review/hard_negative_candidates.json",collection)
    panels=[cv2.imread(str(images/f"{row['id']}.jpg")) for row in collection]
    for start in range(0,len(panels),20):
        page=panels[start:start+20]
        page += [np.zeros_like(page[0])]*((-len(page))%5)
        name=images/f"sheet_{start//20}.jpg"
        cv2.imwrite(str(name),np.vstack([np.hstack(page[i:i+5]) for i in range(0,len(page),5)]))
    print("HARD_NEGATIVE_PROPOSALS",len(collection),flush=True)


def save_patch(folder, row, suffix, image, boxes, kind, rect=None):
    path=folder/f'{row["id"]}_{suffix}.jpg'
    if not cv2.imwrite(str(path),image,[cv2.IMWRITE_JPEG_QUALITY,96]):
        raise OSError(path)
    return dict(id=path.stem, parent=row["id"], image=str(path), width=image.shape[1],height=image.shape[0],
                boxes=boxes, source=row["source"], frame=row["frame"], time_s=row["time_s"],
                split="train" if row["split"]=="train" else "val", kind=kind, rect=rect)


def build_dataset(work):
    if (work/"training_manifest.jsonl").exists():
        raise FileExistsError(work/"training_manifest.jsonl")
    rng=random.Random(20261209)
    folder=work/"patches"
    folder.mkdir(exist_ok=True)
    approved=read_json(work/"review/hard_negative_reviews.json")
    candidates=read_json(work/"review/hard_negative_candidates.json")
    assert set(approved)=={row["id"] for row in candidates}
    mined={}
    for candidate in candidates:
        if approved[candidate["id"]]["status"]=="reviewed_negative":
            mined.setdefault(candidate["parent"],[]).append(candidate)
    rows=reviewed_rows(work,"train")
    permitted={r["id"] for r in rows}
    assert set(mined)<=permitted
    pool=[]
    for row in rows:
        image=cv2.imread(str(work/row["image"]))
        truth=row["truth"]
        canvas, boxes, _=source_canvas(image,truth)
        pool.append(save_patch(folder,row,"global",canvas,boxes,"flight_global"))
        for width in (1280,1920):
            gain=min(1.,width/row["width"])
            proxy=cv2.resize(image,(round(row["width"]*gain),round(row["height"]*gain)))
            scaled=(np.asarray(truth)*gain).tolist()
            tiles=[]
            for y in positions(proxy.shape[0],640):
                for x in positions(proxy.shape[1],640):
                    rect=(x,y,x+640,y+640)
                    boxes=remap_crop(scaled,rect)
                    if boxes:
                        tiles.append((rect,boxes))
            rng.shuffle(tiles)
            for i,(rect,boxes) in enumerate(tiles[:2]):
                x,y,c,d=rect
                pool.append(save_patch(folder,row,f"tile{width}_{i}",proxy[y:d,x:c],boxes,
                                       f"flight_tiles{width}",[v/gain for v in rect]))
        for n, box in enumerate(truth):
            # Address the target sizes visible to the board and to local refinement.
            for side in (max(220,round(4*max(box[2]-box[0],box[3]-box[1]))),1024):
                rect=centered_rect(image,box,side,rng.uniform(-.24,.24),rng.uniform(-.24,.24))
                boxes=remap_crop(truth,rect)
                if boxes:
                    a,b,c,d=rect
                    pool.append(save_patch(folder,row,f"target_{n}_{side}",image[b:d,a:c],boxes,"flight_local",rect))
        for candidate in mined.get(row["id"],[]):
            rect=candidate["rect"]
            assert positive_guard(truth+row["review"]["ignore"],rect)
            a,b,c,d=rect
            pool.append(save_patch(folder,row,candidate["id"],image[b:d,a:c],[],"flight_confirmed_hard_negative",rect))
    validation=reviewed_rows(work,"validation")
    for row in validation:
        image=cv2.imread(str(work/row["image"]))
        canvas,boxes,_=source_canvas(image,row["truth"])
        pool.append(save_patch(folder,row,"global",canvas,boxes,"flight_validation_global"))
    public=[row for row in read_jsonl(PREVIOUS/"manifest.jsonl") if row["split"]=="train"]
    for positive,count in ((True,320),(False,160)):
        samples=rng.sample([row for row in public if bool(row["boxes"])==positive],count)
        pool.extend({**row,"id":"public_"+row["id"],"kind":"public_rehearsal"} for row in samples)
    assert len(pool)==len({row["id"] for row in pool})
    assert not any(row["split"]=="train" and row["kind"].startswith("flight") and row["parent"] not in permitted
                   for row in pool)
    for row in pool:
        assert all(0<=a<c<=row["width"] and 0<=b<d<=row["height"] for a,b,c,d in row["boxes"]),row["id"]
    for split in ("train","val"):
        export(work,[row for row in pool if row["split"]==split],split)
    (work/"training_manifest.jsonl").write_text("".join(json.dumps(row)+"\n" for row in pool))
    (work/"dataset/data.yaml").write_text(yaml.safe_dump(dict(path=str(work/"dataset"),
        train="images/train",val="images/val",names={0:"UAV"})))
    write_json(work/"training_data_audit.json",dict(confirmed_flight_train_frames=len(rows),
        validation_frames=len(validation),kinds=dict(Counter(row["kind"] for row in pool)),
        labels_sha256=sha(work/"review/train.json"),hard_negative_reviews_sha256=sha(work/"review/hard_negative_reviews.json"),
        split_lock_sha256=sha(work/"split_lock.json"),evaluation_parents_in_training=0,
        origins="4K flight training only. Existing public training samples used as rehearsal. Source crop parents retained."))
    print("TRAINING_DATA_READY",dict(Counter((row["split"],row["kind"]) for row in pool)),flush=True)


def train(work):
    import torch
    from ultralytics import YOLO

    os.environ["YOLO_CONFIG_DIR"]=str(work/"ultralytics_config")
    os.environ["WANDB_MODE"]="disabled"
    torch.set_num_threads(6)
    prior=read_json(work/"first_experiment.json")["choice"]
    weights=Path(prior["weights"])
    assert sha(weights)==prior["sha256"]
    if (work/"runs/adapt").exists():
        raise FileExistsError(work/"runs/adapt")
    params=dict(data=str(work/"dataset/data.yaml"),project=str(work/"runs"),name="adapt",
        imgsz=640,epochs=14,batch=8,workers=4,device=0,seed=20261209,optimizer="AdamW",
        nbs=16,lr0=.0002,lrf=.15,warmup_epochs=.75,amp=True,deterministic=True,patience=14,
        mosaic=0.,mixup=0.,degrees=3.,translate=.08,scale=.3,fliplr=.5,hsv_h=.012,hsv_s=.30,
        hsv_v=.30,plots=False,save=True,save_period=4,cache=False,nms=False)
    write_json(work/"training_parameters.json",dict(initial=str(weights),sha256=sha(weights),
        parameters=params,training_manifest_sha256=sha(work/"training_manifest.jsonl"),
        hardware=torch.cuda.get_device_name()))
    started=perf_counter()
    YOLO(str(weights)).train(**params)
    files=[work/"runs/adapt/weights"/f"{name}.pt" for name in ("best","last")]
    write_json(work/"training_complete.json",dict(seconds=perf_counter()-started,
                                                  weights={str(path):sha(path) for path in files}))
    print("FIELD_ADAPT_TRAINED",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stage",choices=("mine","prepare","train"),required=True)
    parser.add_argument("--work",type=Path,default=WORK)
    args=parser.parse_args()
    cv2.setNumThreads(2)
    {"mine":mine,"prepare":build_dataset,"train":train}[args.stage](args.work)
