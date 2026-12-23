"""Prepare NPS sequence splits and mix the new small targets with prior training data."""
from collections import Counter, defaultdict
from pathlib import Path
import hashlib
import json
import random
import zipfile

import cv2
import numpy as np
import yaml

from scripts.field_p2_prepare import ROOT
from scripts.tiny_uav_fetch import WORK

PREVIOUS = ROOT / "output/field_p2_20261208"
NPS = WORK / "raw/nps"
SPLIT = {
    "train": (1, 3, 7, 13, 17, 20, 28, 32, 36, 50),
    "val": (5, 24, 44),
    "test": (10, 40, 48),
}

 
def file_sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024*1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def write_image(path, image):
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.exists() and not cv2.imwrite(str(path), image, [cv2.IMWRITE_JPEG_QUALITY, 96]):
        raise OSError(path)


def frame_annotations(archive, name):
    member = f"Video_Annotation-v2/refined_gt/{name}_refined.txt"
    frames = defaultdict(list)
    for line in archive.read(member).decode().splitlines():
        if not line.strip():
            continue
        number, identity, x, y, width, height, confidence, *_ = map(float, line.split(","))
        frames[int(number) - 1].append(([x, y, x + width, y + height], int(identity), confidence))
    return frames, member


def extract(archive, split, clip, rng):
    video, = (NPS / "videos").glob(f"Clip_{clip}.*")
    annotations, member = frame_annotations(archive, video.stem)
    capture = cv2.VideoCapture(str(video))
    count = round(capture.get(cv2.CAP_PROP_FRAME_COUNT))
    fps = capture.get(cv2.CAP_PROP_FPS)
    assert 20 < fps < 65 and max(annotations) < count
    # Test and validation retain frames with no author boxes. Unknown silent
    # intervals are excluded from negative training to limit unlabeled positives.
    step = max(1, round(fps / (4 if split == "train" else 6)))
    selected = set(range(0, count, step))
    rows = []
    clipped = 0
    discarded = 0
    for index in range(count):
        if not capture.grab():
            raise RuntimeError((video, index, count))
        if index not in selected:
            continue
        ok, frame = capture.retrieve()
        if not ok:
            raise RuntimeError((video, index))
        h, w = frame.shape[:2]
        boxes, identities, annotation_scores = [], [], []
        for (a, b, c, d), identity, confidence in annotations[index]:
            bounded = [max(0, a), max(0, b), min(w, c), min(h, d)]
            if bounded != [a, b, c, d]:
                clipped += 1
            a, b, c, d = bounded
            if c <= a or d <= b:
                discarded += 1
                continue
            boxes.append(bounded)
            identities.append(identity)
            annotation_scores.append(confidence)
        if split == "train" and not boxes:
            continue
        name = f"NPS_{clip:02d}_{index:05d}"
        image = WORK / "frames" / video.stem / f"{name}.jpg"
        write_image(image, frame)
        provenance = dict(id=name, image=str(image), boxes=boxes, width=w, height=h,
                          split=split, source="NPS-Drones", split_group=video.stem,
                          sequence_id=video.stem, frame_index=index, timestamp_s=index/fps,
                          original_video=str(video), annotation_member=member,
                          target_ids=identities, annotation_scores=annotation_scores, kind="native",
                          decoded_sha256=hashlib.sha256(frame.tobytes()).hexdigest())
        rows.append(provenance)
        if split != "train" or index % (2 * step):
            continue
        # Use source-resolution local crops to match the actual local detector input.
        a, b, c, d = min(boxes, key=lambda box: min(box[2]-box[0], box[3]-box[1]))
        side = rng.choice((384, 512, 640))
        x = max(0, min(w-side, round((a+c)/2 - side/2 + rng.uniform(-.18,.18)*side)))
        y = max(0, min(h-side, round((b+d)/2 - side/2 + rng.uniform(-.18,.18)*side)))
        crop_boxes = []
        for a, b, c, d in boxes:
            if min(c,x+side) <= max(a,x) or min(d,y+side) <= max(b,y):
                continue
            if a < x or b < y or c > x+side or d > y+side:
                break
            crop_boxes.append([a-x,b-y,c-x,d-y])
        else:
            if crop_boxes:
                crop = WORK / "frames" / video.stem / f"{name}_crop.jpg"
                write_image(crop, frame[y:y+side,x:x+side])
                rows.append({**provenance, "id": name+"_crop", "image": str(crop),
                             "boxes": crop_boxes, "width": side, "height": side,
                             "kind": "native_crop", "parent": name, "rect": [x,y,x+side,y+side],
                             "target_ids": None, "annotation_scores": None})
    capture.release()
    print(video.stem, split, len(rows), "clipped", clipped, "discarded", discarded, flush=True)
    return rows


def link_row(row):
    split = row["split"]
    source = Path(row["image"])
    image = WORK / "dataset/images" / split / f"{row['id']}{source.suffix}"
    label = WORK / "dataset/labels" / split / f"{row['id']}.txt"
    image.parent.mkdir(parents=True, exist_ok=True)
    label.parent.mkdir(parents=True, exist_ok=True)
    if not image.exists():
        image.symlink_to(source)
    w, h = row["width"], row["height"]
    boxes = row["boxes"]
    assert all(0 <= a < c <= w + 1e-3 and 0 <= b < d <= h + 1e-3 for a,b,c,d in boxes), row["id"]
    label.write_text("".join(f"0 {(a+c)/(2*w):.9f} {(b+d)/(2*h):.9f} {(c-a)/w:.9f} {(d-b)/h:.9f}\n"
                             for a,b,c,d in boxes))


def main():
    cv2.setNumThreads(1)
    rng = random.Random(20261208)
    nps = []
    with zipfile.ZipFile(NPS / "Video_Annotation-v2.zip") as archive:
        for split, clips in SPLIT.items():
            for clip in clips:
                nps.extend(extract(archive, split, clip, rng))
    previous = [json.loads(line) for line in (PREVIOUS / "manifest.jsonl").read_text().splitlines()]
    positives = [r for r in previous if r["split"] == "train" and r["boxes"]]
    negatives = [r for r in previous if r["split"] == "train" and not r["boxes"]]
    replay = rng.sample(positives, 1250) + rng.sample(negatives, 400)
    train = [r for r in nps if r["split"] == "train"] + replay
    val = [r for r in nps if r["split"] == "val"]
    test = [r for r in nps if r["split"] == "test"]
    rows = train + val + test
    assert len(rows) == len({r["id"] for r in rows})
    groups = [{r["split_group"] for r in s} for s in (train, val, test)]
    assert not (groups[0] & groups[1] or groups[1] & groups[2] or groups[0] & groups[2])
    hashes = [{r["decoded_sha256"] for r in s if r["source"]=="NPS-Drones"} for s in (train,val,test)]
    assert not (hashes[0] & hashes[1] or hashes[1] & hashes[2] or hashes[0] & hashes[2])
    for row in train + val:
        link_row(row)
    (WORK / "manifest.jsonl").write_text("".join(json.dumps(r)+"\n" for r in rows))
    (WORK / "dataset/data.yaml").write_text(yaml.safe_dump(dict(path=str(WORK/"dataset"), train="images/train",
             val="images/val", names={0:"UAV"})))
    by_source = Counter((r["split"],r["source"],r.get("kind","unspecified")) for r in rows)
    size = [min(c-a,d-b) for r in nps if r["kind"]=="native" for a,b,c,d in r["boxes"]]
    audit = dict(sequence_split=SPLIT, counts=dict(Counter(r["split"] for r in rows)),
                 counts_by_source=[dict(split=s,source=d,kind=k,frames=n) for (s,d,k),n in sorted(by_source.items())],
                 video_sha256={p.name:file_sha256(p)
                               for p in sorted((NPS/"videos").glob("*.mov"))},
                 nps_original_short_side_percentiles=dict(zip(("p10","median","p90"),map(float,np.percentile(size,[10,50,90])))),
                 nps_native_boxes=len(size), nps_native_short_side_lt16=sum(x<16 for x in size),
                 source="https://charlesbouman.org/UAV_Dataset/", license="BSD-3-Clause, author's data license",
                 annotation_notes="One-based refined labels shifted to zero-based decoded index. No-label frames are author negatives only. Original clip split and exact decoded hash checks passed. Clips share terrain, camera conditions, and possibly flights.",
                 preservation="Existing training only used as rehearsal. FRED and both user recordings are held out.")
    (WORK / "data_audit.json").write_text(json.dumps(audit,indent=2))
    print("DATA_READY",audit["counts"],flush=True)


if __name__ == "__main__":
    main()
