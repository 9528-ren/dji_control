"""Build a small real-image adaptation set while reserving the independent trial."""

import argparse
import csv
import json
from pathlib import Path
import random

import cv2


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "output/m4e_real"
TRAIN_CAPTURE = OUTPUT / "liveview_training_20261202"
PREVIOUS = OUTPUT / "liveview_ground_20261201"
DEVELOPMENT = OUTPUT / "liveview_return_20261201"
DUT = ROOT / "datasets/dut_anti_uav/prepared/yolo"


def samples(path, columns, coordinate_form):
    with path.open(newline="") as stream:
        for row in csv.DictReader(stream):
            if row[columns[0]]:
                x, y, w, h = (float(row[key]) for key in columns)
                box = (x, y, w, h) if coordinate_form == "xyxy" else (x, y, x+w, y+h)
                yield int(float(row.get("frame", 0)) or float(row["time_s"])*30), box


def save_video(root, split, prefix, source, frames, summary):
    cap = cv2.VideoCapture(str(source))
    if not cap.isOpened():
        raise ValueError(f"Unreadable source {source}")
    try:
        for index, box in sorted(frames):
            cap.set(cv2.CAP_PROP_POS_FRAMES, index)
            ok, image = cap.read()
            if not ok:
                raise RuntimeError(f"Could not read frame {index} of {source}")
            h, w = image.shape[:2]
            name = f"{prefix}_{index:05d}"
            image_path = root / "images" / split / f"{name}.jpg"
            if not cv2.imwrite(str(image_path), image, [cv2.IMWRITE_JPEG_QUALITY, 94]):
                raise RuntimeError(f"Failed to write {image_path}")
            label = ""
            if box:
                x1, y1, x2, y2 = box
                if not (0 <= x1 < x2 <= w and 0 <= y1 < y2 <= h):
                    raise ValueError(f"Invalid box in frame {index} of {source}")
                label = f"0 {(x1+x2)/(2*w):.7f} {(y1+y2)/(2*h):.7f} {(x2-x1)/w:.7f} {(y2-y1)/h:.7f}\n"
            (root / "labels" / split / f"{name}.txt").write_text(label)
            summary.append(dict(split=split, image=name, source=str(source.relative_to(ROOT)),
                                frame=index, box=box))
    finally:
        cap.release()


def save_dut(root, split, count, rng, summary):
    images = sorted((DUT / "images" / split).glob("*.jpg"))
    usable = [image for image in images
              if (DUT / "labels" / split / f"{image.stem}.txt").is_file()]
    for image in rng.sample(usable, count):
        name = f"dut_{image.stem}"
        (root / "images" / split / f"{name}.jpg").symlink_to(image)
        (root / "labels" / split / f"{name}.txt").symlink_to(
            DUT / "labels" / split / f"{image.stem}.txt"
        )
        summary.append(dict(split=split, image=name, source=str(image.relative_to(ROOT))))


def prepare(root):
    root.mkdir(parents=True, exist_ok=False)
    for split in ("train", "val"):
        for folder in ("images", "labels"):
            (root / folder / split).mkdir(parents=True)

    manifest = []
    prior = ("x", "y", "w", "h")
    save_video(root, "train", "new_pos", TRAIN_CAPTURE / "目标入画与姿态.mp4",
               samples(TRAIN_CAPTURE / "target_boxes_xyxy.csv", ("x1", "y1", "x2", "y2"), "xyxy"),
               manifest)
    save_video(root, "train", "prev_pos", PREVIOUS / "camera_decode_ready.mp4",
               samples(PREVIOUS / "manual_check.csv", prior, "xywh"), manifest)
    save_video(root, "train", "new_neg", TRAIN_CAPTURE / "空场与人员干扰.mp4",
               [(i, None) for i in range(12, 617, 15)], manifest)
    prior_negative = [(i, None) for i in (*range(150, 1800, 120), *range(1905, 2390, 30))]
    save_video(root, "train", "prev_neg", PREVIOUS / "camera_decode_ready.mp4", prior_negative, manifest)
    save_video(root, "val", "dev_pos", DEVELOPMENT / "ground_return_trial.mp4",
               samples(DEVELOPMENT / "manual_check.csv", prior, "xywh"), manifest)
    save_video(root, "val", "dev_neg", DEVELOPMENT / "ground_return_trial.mp4",
               [(i, None) for i in (*range(15, 140, 30), *range(490, 650, 30), *range(1035, 1310, 30))],
               manifest)
    rng = random.Random(20261202)
    save_dut(root, "train", 150, rng, manifest)
    save_dut(root, "val", 45, rng, manifest)
    (root / "dataset.yaml").write_text(f"path: {root}\ntrain: images/train\nval: images/val\nnames:\n  0: UAV\n")
    (root / "manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False)+"\n")
    print(f"Prepared {len(manifest)} images in {root}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    prepare(parser.parse_args().output.resolve())
