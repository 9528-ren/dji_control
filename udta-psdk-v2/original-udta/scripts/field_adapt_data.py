"""Freeze same-flight splits and prepare the source frames for visual review."""

import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path

import cv2
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
PREVIOUS = Path("/media/stafff/data2/UDTA_training/public_refine_20261209")
WORK = PREVIOUS.with_name("field_adapt_20261209")
HISTORICAL = ROOT / "output/field_review_20261208_r2"
MEDIA = ROOT / "output/field_retrieval_20261208/media_manifest.json"
IOU = .5
OLD = ROOT / "output/field_p2_20261208/export/uav_p2.pt"
NEW = PREVIOUS / "runs/balanced_p2/weights/best.pt"


def read_json(path):
    return json.loads(path.read_text())


def write_json(path, value):
    temporary = path.with_name(path.name + ".partial")
    temporary.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n")
    temporary.replace(path)


def read_jsonl(path):
    with path.open() as stream:
        return [json.loads(line) for line in stream]


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest() if hasattr(hashlib, "file_digest") else sha_stream(stream)


def sha_stream(stream):
    digest = hashlib.sha256()
    for block in iter(lambda: stream.read(1024 * 1024), b""):
        digest.update(block)
    return digest.hexdigest()


def pixel_sha(frame):
    return hashlib.sha256(np.ascontiguousarray(frame)).hexdigest()


def split_policy():
    sources = read_json(MEDIA)
    short, long = sorted(sources, key=lambda source: source["frame_count"])
    return {
        "media": sources,
        "segments": [
            dict(source=short["camera_original_name"], split="train", start=0., end=short["duration_s"], scenario="road_and_building_near"),
            dict(source=long["camera_original_name"], split="train", start=0., end=18., scenario="road_to_field"),
            dict(source=long["camera_original_name"], split="validation", start=20., end=23.5, scenario="distant_trees"),
            dict(source=long["camera_original_name"], split="evaluation", start=28., end=42., scenario="distant_trees_and_approach"),
            dict(source=long["camera_original_name"], split="validation", start=48., end=52.5, scenario="return_to_road"),
            dict(source=long["camera_original_name"], split="train", start=54.5, end=long["duration_s"], scenario="road_and_building_return"),
        ],
        "sample": {
            "train": "2.5 Hz within assigned segments plus existing human-reviewed positive anchors",
            "validation": "2 Hz within assigned segments",
            "evaluation": "28 explicit timestamps at 2 Hz, 28.0 through 41.5 inclusive, nearest original frame",
            "uncertain": "Carry uncertain frames and areas to review. Keep them out of TP/FP/FN pending adjudication.",
        },
        "history": "Both clips and the sparse reviewed frames have previously appeared in offline diagnostics. This same-flight split assesses regression performance.",
        "near_duplicate": "Cross-split decoded hash plus 64x36 gray mean absolute difference <2.5. Remove flagged training images and all derivatives. Review validation/evaluation collisions before counting.",
        "matching_iou": IOU,
    }


def pick_indices(segment, fps):
    rate = 2.5 if segment["split"] == "train" else 2
    count = int(np.ceil((segment["end"] - segment["start"]) * rate - 1e-9))
    return [round((segment["start"] + offset / rate) * fps) for offset in range(count)]


def initial_records(policy):
    old_batch = read_json(HISTORICAL / "batch.json")
    old_reviews = read_json(HISTORICAL / "annotations/reviews.json")
    historical = {(row["source_id"], row["frame"]): row for row in old_batch}
    records = {}
    for source in policy["media"]:
        name = source["camera_original_name"]
        fps = source["fps"]
        for segment in policy["segments"]:
            if segment["source"] != name:
                continue
            indices = set(pick_indices(segment, fps))
            if segment["split"] == "train":
                indices.update(i for (clip, i), row in historical.items()
                               if clip == name and segment["start"] <= row["time_s"] < segment["end"]
                               and old_reviews[row["id"]]["status"] == "reviewed_positive")
            for frame in sorted(indices):
                previous = historical.get((name, frame))
                identity = f"{Path(name).stem}_{frame:06d}"
                legacy = old_reviews[previous["id"]] if previous else None
                records[(name, frame)] = dict(
                    id=identity, source=name, source_path=source["file"], frame=frame,
                    time_s=frame/fps, width=source["width"], height=source["height"],
                    split=segment["split"], scenario=segment["scenario"],
                    image=f"frames/{identity}.png", pixel_sha256=None,
                    review=dict(status="unreviewed", boxes=[], ignore=[], origin=None),
                    historical_review=legacy, legacy_id=previous["id"] if previous else None)
    return records, historical, old_reviews


def track_intervals(sample_frames, anchors):
    """Generate proposals from human anchors using two directions of template matching."""
    from bisect import bisect_left

    def propagate(indices, start):
        x1, y1, x2, y2 = anchors[start]
        widths = (x2-x1)/2, (y2-y1)/2
        center = np.array([(x1+x2)/4, (y1+y2)/4])
        half = np.maximum(4, np.rint(np.array(widths)*.39).astype(int))
        recent = None
        result = {}
        for i in indices:
            gray = sample_frames[i]
            cx, cy = np.rint(center).astype(int)
            x, y = max(0, cx-half[0]), max(0, cy-half[1])
            patch = gray[y:cy+half[1], x:cx+half[0]]
            if recent is None:
                recent = patch.copy()
                confidence = 1.
            else:
                gap = abs(i-last)
                radius = min(100, 13+8*gap)
                left, top = max(0, x-radius), max(0, y-radius)
                area = gray[top:min(gray.shape[0],cy+half[1]+radius),
                            left:min(gray.shape[1],cx+half[0]+radius)]
                response = cv2.matchTemplate(area, recent, cv2.TM_CCOEFF_NORMED)
                _, confidence, _, point = cv2.minMaxLoc(response)
                center = np.array([left+point[0]+recent.shape[1]/2, top+point[1]+recent.shape[0]/2])
                if confidence > .62:
                    patch = area[point[1]:point[1]+recent.shape[0], point[0]:point[0]+recent.shape[1]]
                    recent = cv2.addWeighted(recent, .75, patch, .25, 0)
            result[i] = (center.copy()*2, float(confidence))
            last = i
        return result

    points = sorted(anchors)
    proposals = {}
    indices = sorted(sample_frames)
    for start, stop in zip(points, points[1:]):
        window = [i for i in indices if start <= i <= stop]
        forward = propagate(window, start)
        backward = propagate(window[::-1], stop)
        a, b = np.array(anchors[start]), np.array(anchors[stop])
        for index in window:
            fraction = (index-start)/(stop-start)
            ci, c1 = forward[index]
            cj, c2 = backward[index]
            delta = float(np.linalg.norm(ci-cj))
            near = np.array(a*(1-fraction)+b*fraction)
            if delta < 45:
                center = ci*(1-fraction)+cj*fraction
            else:
                center = ci if (1-fraction)*c1 >= fraction*c2 else cj
            half = (near[2:]-near[:2])/2
            proposals[index] = dict(box=[*(center-half), *(center+half)], disagreement_px=delta,
                                    forward_score=c1, backward_score=c2)
    # Extend briefly before or after the nearest human anchor using past/future frames
    # for annotation assistance only. The detector never receives these proposals.
    for start, window in ((points[0], [i for i in indices if i <= points[0]][::-1]),
                          (points[-1], [i for i in indices if i >= points[-1]])):
        for index, (center, score) in propagate(window, start).items():
            if index in proposals:
                continue
            a, b, c, d = anchors[start]
            half = np.array([c-a, d-b])/2
            proposals[index] = dict(box=[*(center-half), *(center+half)], disagreement_px=None,
                                    forward_score=score, backward_score=None)
    for index, box in anchors.items():
        proposals[index] = dict(box=box, disagreement_px=0., forward_score=1., backward_score=1.)
    return proposals


def prepare(work):
    cv2.setNumThreads(2)
    work.mkdir(parents=True, exist_ok=True)
    for name in ("frames", "review", "audit"):
        (work/name).mkdir(exist_ok=True)
    policy = split_policy()
    path = work/"split_lock.json"
    if path.exists() and read_json(path) != policy:
        raise ValueError("Existing split lock differs. Use a fresh work directory.")
    write_json(path, policy)
    records, historical, old_reviews = initial_records(policy)
    historical_checks = []
    for source in policy["media"]:
        name = source["camera_original_name"]
        video = Path(source["file"])
        assert sha(video) == source["sha256"], video
        relevant = {i: r for (clip, i), r in records.items() if clip == name}
        history = {i: r for (clip, i), r in historical.items() if clip == name}
        anchors = {i: old_reviews[r["id"]]["boxes"][0] for i, r in history.items()
                   if old_reviews[r["id"]]["status"] == "reviewed_positive"}
        grays = {}
        cap = cv2.VideoCapture(str(video))
        for index in range(source["frame_count"]):
            ok, frame = cap.read()
            if not ok:
                raise RuntimeError((name, index))
            if index % 3 == 0 or index in history or index in relevant:
                gray = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)
                grays[index] = cv2.resize(gray, (frame.shape[1]//2, frame.shape[0]//2), interpolation=cv2.INTER_AREA)
            if index in history:
                item = history[index]
                original = HISTORICAL/item["image"]
                stored = cv2.imread(str(original))
                exact = bool(np.array_equal(stored, frame))
                assert exact and sha(original) == item["image_sha256"], item["id"]
                historical_checks.append(dict(id=item["id"], clip=name, frame=index, time_s=item["time_s"],
                                              exact_decoded_pixels=exact, pts_ms=cap.get(cv2.CAP_PROP_POS_MSEC)))
            if index in relevant:
                row = relevant[index]
                row["pixel_sha256"] = pixel_sha(frame)
                row["pts_ms"] = cap.get(cv2.CAP_PROP_POS_MSEC)
                image = work/row["image"]
                assert cv2.imwrite(str(image), frame, [cv2.IMWRITE_PNG_COMPRESSION, 1]), image
                row["image_sha256"] = sha(image)
        cap.release()
        for segment in policy["segments"]:
            if segment["source"] != name:
                continue
            within = {i for i in grays if segment["start"] <= i/source["fps"] < segment["end"]}
            # A sample requested at the exact boundary can round down by one frame.
            sampled = {i:r for i,r in relevant.items() if r["scenario"] == segment["scenario"]}
            within.update(sampled)
            local_anchors = {i: box for i, box in anchors.items() if i in within}
            suggestions = track_intervals({i:grays[i] for i in within}, local_anchors)
            for index, row in sampled.items():
                row["annotation_aid"] = suggestions[index]
        print("PREPARED", name, len(relevant), flush=True)
        del grays
    rows = list(records.values())
    thumbnails = {row["id"]: cv2.resize(cv2.imread(str(work/row["image"]), cv2.IMREAD_GRAYSCALE),
                  (64,36), interpolation=cv2.INTER_AREA).astype(np.float32) for row in rows}
    near = []
    for index, row in enumerate(rows):
        for other in rows[:index]:
            if row["split"] == other["split"]:
                continue
            error = float(np.abs(thumbnails[row["id"]]-thumbnails[other["id"]]).mean())
            exact = row["pixel_sha256"] == other["pixel_sha256"]
            if exact or error < 2.5:
                near.append(dict(first=row["id"], second=other["id"], splits=[row["split"],other["split"]],
                                 exact=exact, mae=error))
    write_json(work/"audit/frame_alignment.json", historical_checks)
    write_json(work/"audit/cross_split_duplicates.json", near)
    write_json(work/"batch.json", rows)
    print("SPLIT_READY", len(rows), "cross_split_candidates", len(near), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", type=Path, default=WORK)
    prepare(parser.parse_args().work)
