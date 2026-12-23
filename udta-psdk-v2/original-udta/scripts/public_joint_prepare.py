"""Prepare provenance-preserving UAV data with whole-sequence split isolation."""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import sys

import cv2
import numpy as np
import yaml

ROOT = Path(__file__).resolve().parents[1]
OLD = Path("/media/stafff/data2/UDTA_validation/complex_20261207")


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def clip(box, width, height):
    x1, y1, x2, y2 = box
    x1, y1, x2, y2 = max(0., x1), max(0., y1), min(float(width), x2), min(float(height), y2)
    return [x1, y1, x2, y2] if x2 - x1 >= 1 and y2 - y1 >= 1 else None


def halmstad_labels(path, count):
    import scipy.io
    sys.path.insert(0, str(next((OLD / "vendor").glob("mcos_decoder-*.whl"))))
    from mcos_decoder import MatStream
    stream = MatStream(scipy.io.loadmat(path)["__function_workspace__"].tobytes(), skip_header=8)
    cells = []

    def visit(element, depth=0):
        if element.type_id == 14 and depth == 5 and len(element.children) >= 2:
            flags, dims = element.children[0].as_array(), element.children[1].as_array()
            if flags is not None and dims is not None and int(flags[0]) & 255 == 6:
                shape = tuple(map(int, dims))
                if shape == (0, 0):
                    cells.append([])
                    return
                if len(shape) == 2 and shape[1] == 4:
                    data = [c.as_array() for c in element.children if c.type_id == 9]
                    if len(data) != 1 or data[0].size != shape[0] * 4:
                        raise ValueError(f"Invalid numeric frame cell: {path}")
                    boxes = np.asarray(data[0]).reshape(shape, order="F").astype(float)
                    boxes[:, :2] -= 1.
                    cells.append(boxes.tolist())
                    return
        for child in element.children:
            visit(child, depth + 1)

    for element in stream.walk():
        visit(element)
    if len(cells) != count * 4:
        raise ValueError(f"Label/frame mismatch {path}: {len(cells)} != {count}*4")
    # The four numeric columns are airplane, bird, drone, helicopter.
    # Bird/airplane boxes must NOT become UAV training positives.
    return [cells[i * 4 + 2] for i in range(count)]


def extract_halmstad(work):
    cache = work / "prepared/halmstad_rows.jsonl"
    cache.parent.mkdir(exist_ok=True)
    if cache.exists():
        return [json.loads(line) for line in cache.read_text().splitlines()]
    source_root=work/'raw/halmstad'
    if not source_root.exists():source_root=OLD/'raw/halmstad'
    videos = sorted(source_root.glob("V_DRONE_*.mp4"))
    videos += sorted((work / "raw/halmstad_extra").glob("*.mp4"))
    rows, quarantined = [], []
    for video in videos:
        cap = cv2.VideoCapture(str(video))
        count, fps = round(cap.get(cv2.CAP_PROP_FRAME_COUNT)), cap.get(cv2.CAP_PROP_FPS)
        if not cap.isOpened() or not count or fps <= 0:
            raise ValueError(video)
        try:
            truth = halmstad_labels(video.with_name(video.stem + "_LABELS.mat"), count)
        except ValueError as error:
            quarantined.append(dict(video=str(video), reason=str(error)))
            cap.release()
            continue
        chosen = set(round(i * (count - 1) / max(1, min(30, count) - 1)) for i in range(min(30, count)))
        folder = work / "raw/halmstad_frames" / video.stem
        folder.mkdir(parents=True, exist_ok=True)
        for index in range(count):
            if not cap.grab():
                raise ValueError(f"Truncated video {video}")
            if index not in chosen:
                continue
            ok, image = cap.retrieve()
            if not ok:
                raise ValueError(f"Cannot decode {video}:{index}")
            height, width = image.shape[:2]
            boxes = [clip([x, y, x + w, y + h], width, height) for x, y, w, h in truth[index]]
            if any(box is None for box in boxes):
                continue  # uncertain boundary annotation is never made into a negative
            dest = folder / f"{index:06d}.jpg"
            if not dest.exists() and not cv2.imwrite(str(dest), image, [cv2.IMWRITE_JPEG_QUALITY, 98]):
                raise OSError(dest)
            number = int(video.stem.split("_")[-1])
            category = video.stem.rsplit("_", 1)[0]
            rows.append(dict(id=f"halmstad__{video.stem}__{index:06d}", source="Halmstad",
                             sequence_id=video.stem, capture_group=f"halmstad_{category}_block{(number-1)//20}",
                             frame_index=index, timestamp_s=index / fps, original_video=str(video),
                             original_labels=str(video.with_name(video.stem + "_LABELS.mat")),
                             image=str(dest), width=width, height=height, boxes=boxes,
                             origin="native video frame; generated JPEG preserves native dimensions"))
        cap.release()
        print("HALMSTAD_PREPARED", video.stem, flush=True)
    cache.write_text("".join(json.dumps(row) + "\n" for row in rows))
    (work / "prepared/annotation_quarantine.json").write_text(json.dumps(quarantined, indent=2))
    return rows


def mavvid(work):
    raw = work / "raw/mavvid"
    if not (raw / "download_manifest.json").exists():
        raise ValueError("MAV-VID subset download has not completed")
    rows = []
    for image in sorted(raw.glob("*/*.jpg")):
        split, seq = image.parent.name, image.stem.split("_")[0]
        frame = int(image.stem.split("_")[1])
        data = cv2.imread(str(image))
        if data is None:
            raise ValueError(image)
        h, w = data.shape[:2]
        boxes = []
        for line in image.with_suffix(".txt").read_text().splitlines():
            values = list(map(float, line.split()))
            if len(values) != 5 or values[0] != 0 or not all(np.isfinite(values)):
                raise ValueError(f"Invalid MAV-VID annotation: {image}")
            _, x, y, bw, bh = values
            box = clip([(x-bw/2)*w, (y-bh/2)*h, (x+bw/2)*w, (y+bh/2)*h], w, h)
            if box is None:
                raise ValueError(f"Empty MAV-VID target: {image}")
            boxes.append(box)
        rows.append(dict(id=f"mavvid__{split}_{seq}__{frame:08d}", source="MAV-VID",
                         sequence_id=f"{split}_{seq}", capture_group=f"mavvid_{split}_{seq}",
                         frame_index=frame, timestamp_s=None, image=str(image), width=w, height=h,
                         boxes=boxes, original_labels=str(image.with_suffix('.txt')),
                         origin="author's original YOLO ZIP; sequence IDs scoped by original split"))
    return rows


def fingerprint(row):
    image = cv2.imread(row["image"])
    row["decoded_sha256"] = hashlib.sha256(image.tobytes()).hexdigest()
    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    small = cv2.resize(gray, (32, 32), interpolation=cv2.INTER_AREA)
    dct = cv2.dct(small.astype(np.float32))[:8, :8]
    phash = int.from_bytes(np.packbits(dct > np.median(dct)).tobytes(), "big")
    row["phash"] = f"{phash:016x}"
    return small, phash


def export(work, rows, split):
    image_dir, label_dir = work / "dataset/images" / split, work / "dataset/labels" / split
    image_dir.mkdir(parents=True, exist_ok=True)
    label_dir.mkdir(parents=True, exist_ok=True)
    for row in rows:
        image = image_dir / (row["id"] + ".jpg")
        if not image.exists():
            image.symlink_to(row["image"])
        labels = []
        for x1, y1, x2, y2 in row["boxes"]:
            labels.append(f"0 {(x1+x2)/2/row['width']:.9f} {(y1+y2)/2/row['height']:.9f} "
                          f"{(x2-x1)/row['width']:.9f} {(y2-y1)/row['height']:.9f}")
        (label_dir / (row["id"] + ".txt")).write_text("\n".join(labels) + ("\n" if labels else ""))


def prepare_train(work):
    (work / "prepared").mkdir(exist_ok=True)
    rows = extract_halmstad(work) + mavvid(work)
    groups = sorted({r["capture_group"] for r in rows})
    parent = {g: g for g in groups}

    def find(g):
        while parent[g] != g:
            parent[g] = parent[parent[g]]
            g = parent[g]
        return g

    def union(a, b):
        a, b = find(a), find(b)
        parent[max(a, b)] = min(a, b)

    background_path=work/'prepared/background_group_edges.json'
    background=json.loads(background_path.read_text()) if background_path.exists() else {'edges':[]}
    for edge in background['edges']:
        union(*edge['groups'])
    seen, fingerprints, duplicates, near_edges, buckets = {}, [], [], [], defaultdict(list)
    keep = []
    for row in rows:
        small, phash = fingerprint(row)
        digest = row["decoded_sha256"]
        if digest in seen:
            other = seen[digest]
            union(row["capture_group"], other["capture_group"])
            duplicates.append(dict(image=row["id"], matches=other["id"], kind="exact_decoded_pixels"))
            continue
        seen[digest] = row
        # Near-duplicate grouping is intentionally strict. Featureless skies are
        # not sufficient evidence that two independently recorded videos coincide.
        if np.std(small) >= 12:
            candidates = set()
            for band in range(8):
                candidates.update(buckets[(band, (phash >> (band * 8)) & 255)][-100:])
            for index in candidates:
                other, thumb, old_hash = fingerprints[index]
                if find(row["capture_group"]) == find(other["capture_group"]) or (phash ^ old_hash).bit_count() > 2:
                    continue
                if len(row["boxes"]) != len(other["boxes"]):
                    continue
                if abs(row["width"] / row["height"] - other["width"] / other["height"]) > .01:
                    continue
                if float(np.abs(small.astype(float)-thumb).mean()) < .7:
                    a = np.asarray(row["boxes"], float).reshape(-1, 4) / ([row["width"], row["height"]]*2)
                    b = np.asarray(other["boxes"], float).reshape(-1, 4) / ([other["width"], other["height"]]*2)
                    if a.shape == b.shape and (not a.size or np.abs(a-b).max() < .002):
                        union(row["capture_group"], other["capture_group"])
                        near_edges.append([row["id"], other["id"]])
            for band in range(8):
                buckets[(band, (phash >> (band * 8)) & 255)].append(len(fingerprints))
        fingerprints.append((row, small, phash))
        keep.append(row)
    # Allocate whole capture groups, aiming for 20% of each source/category's
    # images. Large scene components are never split merely to hit the ratio.
    units=defaultdict(list)
    for row in keep:units[find(row['capture_group'])].append(row)
    strata=defaultdict(list)
    for group,items in units.items():
        key=items[0]['source']+('positive' if any(r['boxes'] for r in items) else 'negative')
        strata[key].append(group)
    val_groups=set()
    for key,candidates in strata.items():
        target=sum(len(units[g]) for g in candidates)*.2
        picked=0
        for group in sorted(candidates,key=lambda g:(len(units[g]),hashlib.sha256(('20261208|'+g).encode()).hexdigest())):
            if len(candidates)>1 and abs(picked+len(units[group])-target)<abs(picked-target):
                val_groups.add(group);picked+=len(units[group])
    counts = Counter()
    for row in keep:
        group = find(row["capture_group"])
        row["split_group"] = group
        row["split"] = "val" if group in val_groups else "train"
        counts[(row["source"], row["split"])]+=1
    for source in ("MAV-VID", "Halmstad"):
        if not counts[(source,"train")] or not counts[(source,"val")]:
            raise ValueError(f"Missing source/split after grouped deduplication: {source}")
    for split in ("train", "val"):
        export(work, [r for r in keep if r["split"] == split], split)
    (work / "prepared/trainval_manifest.jsonl").write_text("".join(json.dumps(r) + "\n" for r in keep))
    audit = dict(counts={str(k):v for k,v in counts.items()}, exact_duplicates_removed=duplicates,
                 near_duplicate_group_edges=near_edges, groups_before=len(groups),
                 background_group_edges=background['edges'],
                 groups_after=len({find(g) for g in groups}),
                 rules="Whole MAV-VID videos; Halmstad category blocks of 20; exact/near duplicates and repeated scene groups merged before size-stratified deterministic 80/20 split",
                 limitation="Perceptual search is bounded to last 100 candidates per 8-bit band and skips featureless scenes; undocumented source-video overlap cannot be ruled out by image hashes alone.")
    (work / "prepared/split_audit.json").write_text(json.dumps(audit, indent=2))
    (work / "dataset/data.yaml").write_text(yaml.safe_dump(dict(path=str(work / "dataset"), train="images/train", val="images/val", names={0:"UAV"}), sort_keys=False))
    print(json.dumps(audit["counts"]), flush=True)


def prepare_fred(work):
    selections = json.loads((work / "sources/fred_selection.json").read_text())["sequences"]
    rows = []
    for entry in selections:
        seq = Path(entry["path"]).stem
        folder = work / "raw/fred_rgb" / seq
        metadata = json.loads((folder / "canonical_manifest.json").read_text())
        labels = defaultdict(list)
        for line in (folder / "coordinates_rgb.txt").read_text().splitlines():
            timestamp, values = line.split(":", 1)
            parts = values.strip().split(",", 5)
            if len(parts) != 6:
                raise ValueError(f"Invalid FRED RGB annotation: {line}")
            x1, y1, x2, y2, identity = map(float, parts[:5])
            labels[round(float(timestamp) * 1e6)].append(([x1, y1, x2, y2], int(identity), parts[5].strip()))
        for item in metadata["frames"]:
            image = folder / item["file"]
            data = cv2.imread(str(image))
            if data is None:
                raise ValueError(image)
            h, w = data.shape[:2]
            timestamp = float(item["annotation_timestamp"])
            truths = labels[round(timestamp * 1e6)]
            boxes = [clip(box, w, h) for box, _, _ in truths]
            if any(box is None for box in boxes):
                continue
            row = dict(id=f"fred__{seq}__{item['frame_index']:06d}", source="FRED", split="test",
                       sequence_id=seq, capture_group=f"fred_{seq}", split_group=f"fred_{seq}",
                       frame_index=item["frame_index"], timestamp_s=timestamp, image=str(image),
                       original_member=item["file"], original_labels=str(folder / "coordinates_rgb.txt"),
                       width=w, height=h, boxes=boxes, target_ids=[identity for _, identity, _ in truths],
                       target_models=[model for _, _, model in truths],
                       annotation_policy="RGB-only labels; absent RGB timestamp treated as no visible annotated drone")
            fingerprint(row)
            rows.append(row)
    training = [json.loads(l) for l in (work / "prepared/trainval_manifest.jsonl").read_text().splitlines()]
    known = {r["decoded_sha256"]:r["id"] for r in training}
    duplicate = [dict(test=r["id"], training=known[r["decoded_sha256"]]) for r in rows if r["decoded_sha256"] in known]
    if duplicate:
        raise ValueError(f"Independent test overlaps training: {duplicate[:3]}")
    export(work, rows, "test")
    (work / "prepared/test_manifest.jsonl").write_text("".join(json.dumps(r)+"\n" for r in rows))
    (work / "prepared/test_audit.json").write_text(json.dumps(dict(
        images=len(rows), targets=sum(len(r["boxes"]) for r in rows),
        negative_images=sum(not r["boxes"] for r in rows),
        sequences=sorted({r["sequence_id"] for r in rows}), exact_training_overlaps=duplicate,
        scope="Fixed middle 12 seconds of eight author test videos, up to 360 consecutive frames each; not full FRED benchmark",
        temporal_scope="Native contiguous frames retained; deployment replay resamples at 12Hz using original frame timestamps",
        sources_independent="FRED is a separate Florence RGB/event sensor collection; MAV-VID/Halmstad are separate authors and acquisition programmes",
        limitation="Exact decoded-image hashes checked; matching source-video identities are unavailable across publishers"), indent=2))
    data = yaml.safe_load((work / "dataset/data.yaml").read_text())
    data["test"] = "images/test"
    (work / "dataset/data.yaml").write_text(yaml.safe_dump(data, sort_keys=False))
    print("FRED_PREPARED",len(rows),flush=True)


def prepare_val_streams(work):
    training = [json.loads(l) for l in (work / "prepared/trainval_manifest.jsonl").read_text().splitlines()]
    videos = {r["sequence_id"]:r for r in training if r["source"]=="Halmstad" and r["split"]=="val"}
    rows = []
    for sequence, seed in sorted(videos.items()):
        video = Path(seed["original_video"])
        cap = cv2.VideoCapture(str(video))
        count, fps = round(cap.get(cv2.CAP_PROP_FRAME_COUNT)), cap.get(cv2.CAP_PROP_FPS)
        labels = halmstad_labels(Path(seed["original_labels"]), count)
        indices = set(round(tick * fps / 12) for tick in range(int((count-1)/fps*12)+1))
        folder = work / "raw/halmstad_val_streams" / sequence
        folder.mkdir(parents=True, exist_ok=True)
        for index in range(count):
            if not cap.grab():
                raise ValueError(video)
            if index not in indices:
                continue
            ok, frame = cap.retrieve()
            if not ok:
                raise ValueError(video)
            h,w=frame.shape[:2]
            boxes=[clip([x,y,x+bw,y+bh],w,h) for x,y,bw,bh in labels[index]]
            if any(b is None for b in boxes):
                continue
            dest=folder/f"{index:06d}.jpg"
            if not dest.exists() and not cv2.imwrite(str(dest),frame,[cv2.IMWRITE_JPEG_QUALITY,98]):
                raise OSError(dest)
            row=dict(seed,id=f"halmstad__{sequence}__eval{index:06d}",image=str(dest),frame_index=index,
                     timestamp_s=index/fps,boxes=boxes,split="val_stream",width=w,height=h)
            rows.append(row)
        cap.release()
    (work/'prepared/val_stream_manifest.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in rows))
    print('VAL_STREAMS_PREPARED',len(rows),len(videos),flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kind", choices=("train", "halmstad", "test", "val-stream"), default="train")
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_training/public_joint_20261208"))
    args = parser.parse_args()
    cv2.setNumThreads(2)
    {"train":prepare_train,"halmstad":extract_halmstad,"test":prepare_fred,"val-stream":prepare_val_streams}[args.kind](args.work)
