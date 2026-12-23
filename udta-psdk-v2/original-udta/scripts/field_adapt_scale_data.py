"""Prepare reviewed development frames and target-size examples for a second adaptation."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import random
from time import perf_counter

import cv2
import numpy as np
import torch
import yaml

from scripts.field_adapt_data import PREVIOUS as PUBLIC, pixel_sha, read_json, read_jsonl, sha, track_intervals, write_json
from scripts.field_adapt_scale import PREVIOUS, WORK, frame_rows, original_configuration, verify_plan
from scripts.field_adapt_train import centered_rect, remap_crop, save_patch
from scripts.public_joint_eval import source_canvas
from scripts.public_joint_prepare import export

SEED = 20261209
EXTRA_SEGMENTS = (("train",14.4,17.8),("validation",20.,23.5))


def review_pages(work, rows):
    for offset in range(0,len(rows),20):
        tiles = []
        for row in rows[offset:offset+20]:
            image = cv2.imread(row["image"])
            a,b,c,d = row["annotation_aid"]["box"]
            x,y,u,v = centered_rect(image,[a,b,c,d],182)
            crop = cv2.resize(image[y:v,x:u],(220,220))
            mark = lambda p,q:(round((p-x)*220/(u-x)),round((q-y)*220/(v-y)))
            cv2.rectangle(crop,mark(a,b),mark(c,d),(35,215,235),1)
            crop = cv2.copyMakeBorder(crop,24,0,0,0,cv2.BORDER_CONSTANT)
            cv2.putText(crop,f'{row["split"][0]} {row["frame"]:04d}  t={row["time_s"]:.3f}s',
                        (5,16),cv2.FONT_HERSHEY_SIMPLEX,.49,(220,220,220),1,cv2.LINE_AA)
            tiles.append(crop)
        tiles.extend([np.zeros_like(tiles[0])]*(-len(tiles)%5))
        panel = np.vstack([np.hstack(tiles[i:i+5]) for i in range(0,len(tiles),5)])
        assert cv2.imwrite(str(work/"review"/f"extra_{offset//20}.jpg"),panel)


def extract(work):
    verify_plan(work)
    for folder in ("frames","review"):
        (work/folder).mkdir(exist_ok=True)
    path = work/"extra_frames.json"
    if path.exists():
        return
    source = max(read_json(PREVIOUS/"split_lock.json")["media"],key=lambda row:row["frame_count"])
    clip = source["camera_original_name"]
    video = Path(source["file"])
    assert sha(video)==source["sha256"]
    fps = source["fps"]
    additions = []
    cap = cv2.VideoCapture(str(video))
    try:
        for split,start,end in EXTRA_SEGMENTS:
            refs = {r["frame"]:r for r in frame_rows(split) if r["source"]==clip and start-.55<=r["time_s"]<=end+.55}
            frame_ids = [round(t*fps) for t in np.arange(start+.075,end,1/6)]
            frame_ids = [i for i in frame_ids if all(abs(i-j)>=3 for j in refs)]
            assert frame_ids and len(refs)>=2
            members = set(refs)|set(frame_ids)
            first,last = min(members),max(members)
            cap.set(cv2.CAP_PROP_POS_FRAMES,first)
            grays = {}
            new_rows = {}
            for i in range(first,last+1):
                ok, frame = cap.read()
                if not ok:
                    raise RuntimeError((clip,i))
                if i not in members:
                    continue
                gray = cv2.cvtColor(frame,cv2.COLOR_BGR2GRAY)
                grays[i] = cv2.resize(gray,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA)
                if i in refs:
                    assert pixel_sha(frame)==refs[i]["pixel_sha256"],i
                    continue
                identity = f"{Path(clip).stem}_{i:06d}"
                target = work/"frames"/f"{identity}.png"
                assert cv2.imwrite(str(target),frame,[cv2.IMWRITE_PNG_COMPRESSION,1])
                new_rows[i] = dict(id=identity,source=clip,frame=i,time_s=i/fps,
                    width=frame.shape[1],height=frame.shape[0],split=split,image=str(target),
                    pixel_sha256=pixel_sha(frame),image_sha256=sha(target),source_path=str(video),
                    pts_ms=cap.get(cv2.CAP_PROP_POS_MSEC),scenario="small_target_flight")
            proposals = track_intervals(grays,{i:r["truth"][0] for i,r in refs.items()})
            for i,row in sorted(new_rows.items()):
                row["annotation_aid"] = proposals[i]
                additions.append(row)
    finally:
        cap.release()
    old = [r for split in ("train","validation","evaluation") for r in frame_rows(split)]
    hashes = {r["pixel_sha256"] for r in old}
    assert not any(r["pixel_sha256"] in hashes for r in additions)
    def thumb(row):
        return cv2.resize(cv2.imread(row["image"],cv2.IMREAD_GRAYSCALE),(64,36),
                          interpolation=cv2.INTER_AREA).astype(np.float32)

    originals = [(r,thumb(r)) for r in old]
    new_thumbs = [(r,thumb(r)) for r in additions]
    cross = []
    for row, image in new_thumbs:
        others = originals + new_thumbs
        for other, compared in others:
            if row["split"]==other["split"]:
                continue
            difference = float(np.abs(image-compared).mean())
            if difference<2.5:
                cross.append(dict(id=row["id"],other=other["id"],grayscale_mae=difference))
    assert not cross,cross
    write_json(work/"extra_frame_audit.json",dict(images=len(additions),cross_split_candidates=cross,
                                                extra_segments=EXTRA_SEGMENTS))
    review_pages(work,additions)
    write_json(path,additions)
    print("EXTRA_FRAMES",dict(Counter(row["split"] for row in additions)),flush=True)


def extra_rows(work, split):
    items = read_json(work/"extra_frames.json")
    reviews = read_json(work/"review/extra_reviews.json")
    assert set(reviews)=={row["id"] for row in items}
    rows = []
    for row in items:
        if row["split"]!=split:
            continue
        review = reviews[row["id"]]
        if review["status"]!="reviewed_positive":
            continue
        assert len(review["boxes"])==1
        x,y,u,v = review["boxes"][0]
        assert 0<=x<u<=row["width"] and 0<=y<v<=row["height"]
        rows.append({**row,"truth":review["boxes"],"review":review})
    return rows


def short_edge(box):
    return min(box[2]-box[0],box[3]-box[1])


def small_context(image, box, target_size, rng):
    height,width = image.shape[:2]
    a,b,c,d = box
    crop_width = min(width,max(240,round(short_edge(box)*640/target_size)))
    crop_height = min(height,crop_width)
    x = max(0,min(width-crop_width,round((a+c-crop_width)/2+rng.uniform(-.31,.31)*crop_width)))
    y = max(0,min(height-crop_height,round((b+d-crop_height)/2+rng.uniform(-.31,.31)*crop_height)))
    rect = x,y,x+crop_width,y+crop_height
    boxes = remap_crop([box],rect)
    if not boxes:
        raise ValueError((box,rect))
    gain = min(1.,1024/max(crop_width,crop_height))
    w,h = round(gain*crop_width),round(gain*crop_height)
    crop = cv2.resize(image[y:y+crop_height,x:x+crop_width],(w,h),interpolation=cv2.INTER_AREA)
    mapped = [[a*w/crop_width,b*h/crop_height,c*w/crop_width,d*h/crop_height] for a,b,c,d in boxes]
    return crop,mapped,rect


def additional_public(existing,rng):
    rows = [row for row in read_jsonl(PUBLIC/"manifest.jsonl")
            if row["split"]=="train" and row["boxes"] and row["image"] not in existing]
    rng.shuffle(rows)
    counts = Counter()
    chosen = []
    for lower,upper in ((5,10),(10,16),(16,22)):
        found = 0
        for row in rows:
            short = min(map(short_edge,row["boxes"]))*640/max(row["width"],row["height"])
            group = row["source"],row["sequence_id"]
            if lower<=short<upper and counts[group]<16:
                chosen.append({**row,"id":"small_public_"+row["id"],"kind":"small_public"})
                counts[group] += 1
                found += 1
                if found==56:
                    break
    return chosen


def build_dataset(work):
    verify_plan(work)
    manifest = work/"training_manifest.jsonl"
    if manifest.exists():
        raise FileExistsError(manifest)
    rng = random.Random(SEED)
    train_frames = frame_rows("train")+extra_rows(work,"train")
    validation = frame_rows("validation")+extra_rows(work,"validation")
    prior_rows = read_jsonl(PREVIOUS/"training_manifest.jsonl")
    dataset = [r for r in prior_rows if r["split"]=="train"]
    train_ids = {r["id"] for r in train_frames}
    assert all(r["parent"] in train_ids for r in dataset if r["kind"].startswith("flight"))
    existing = {r["image"] for r in dataset}
    dataset.extend(additional_public(existing,rng))
    patches = work/"patches"
    patches.mkdir(exist_ok=True)
    focus = [row for row in train_frames if len(row["truth"])==1 and short_edge(row["truth"][0])<=62]
    for row in focus:
        image = cv2.imread(row["image"])
        for size in (8,11,14,18,23):
            crop,boxes,rect = small_context(image,row["truth"][0],size,rng)
            example = save_patch(patches,row,f"focus{size}",crop,boxes,"flight_small_context",rect)
            example["target_short_edge_at_640"] = short_edge(boxes[0])*640/max(crop.shape[:2])
            dataset.append(example)
    for row in validation:
        image = cv2.imread(row["image"])
        canvas,boxes,_ = source_canvas(image,row["truth"])
        dataset.append(save_patch(patches,row,"small_val",canvas,boxes,"flight_validation_global"))
    assert len({row["id"] for row in dataset})==len(dataset)
    for row in dataset:
        assert all(0<=x<u<=row["width"] and 0<=y<v<=row["height"] for x,y,u,v in row["boxes"])
    for split in ("train","val"):
        export(work,[row for row in dataset if row["split"]==split],split)
    (work/"dataset/data.yaml").write_text(yaml.safe_dump(dict(path=str(work/"dataset"),
        train="images/train",val="images/val",names={0:"UAV"})))
    manifest.write_text("".join(json.dumps(row)+"\n" for row in dataset))
    size_bins = Counter()
    for row in dataset:
        if row["kind"]!="flight_small_context":
            continue
        edge = row["target_short_edge_at_640"]
        size_bins["<8" if edge<8 else "8–16" if edge<16 else "16–24" if edge<24 else "≥24"] += 1
    counts = Counter(row["kind"] for row in dataset)
    write_json(work/"training_audit.json",dict(kinds=counts,focused_source_frames=len(focus),
        extra_train=len(extra_rows(work,"train")),extra_validation=len(extra_rows(work,"validation")),
        focused_edge_bins=size_bins,extra_review_sha256=sha(work/"review/extra_reviews.json"),
        dataset_sha256=sha(manifest)))
    print("SMALL_TARGET_DATA",len(dataset),dict(counts),dict(size_bins),flush=True)


def train(work):
    from ultralytics import YOLO

    verify_plan(work)
    baseline = original_configuration()
    manifest = work/"training_manifest.jsonl"
    assert read_json(work/"training_audit.json")["dataset_sha256"]==sha(manifest)
    assert not (work/"runs/small_target").exists()
    os.environ["YOLO_CONFIG_DIR"] = str(work/"ultralytics_config")
    os.environ["WANDB_MODE"] = "disabled"
    torch.set_num_threads(6)
    params = dict(data=str(work/"dataset/data.yaml"),project=str(work/"runs"),name="small_target",
        imgsz=640,device=0,batch=8,epochs=8,workers=4,seed=SEED,deterministic=True,
        optimizer="AdamW",lr0=.00012,lrf=.20,nbs=16,warmup_epochs=.60,amp=True,
        mosaic=0.,mixup=0.,hsv_h=.012,hsv_s=.20,hsv_v=.25,degrees=2.,translate=.05,
        scale=.25,fliplr=.5,plots=False,save=True,patience=8,nms=False)
    write_json(work/"training_parameters.json",dict(weights=baseline["weights"],
        weight_sha256=baseline["sha256"],dataset_sha256=sha(manifest),parameters=params,
        hardware=torch.cuda.get_device_name()))
    started = perf_counter()
    YOLO(baseline["weights"]).train(**params)
    weights = [work/"runs/small_target/weights"/f"{name}.pt" for name in ("best","last")]
    write_json(work/"training_complete.json",dict(weights={str(path):sha(path) for path in weights},
                                                seconds=perf_counter()-started))
    print("SMALL_TARGET_TRAINING_DONE",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("extract","prepare","train"),default="extract")
    cv2.setNumThreads(2)
    options = parser.parse_args()
    {"extract":extract,"prepare":build_dataset,"train":train}[options.stage](options.work)
