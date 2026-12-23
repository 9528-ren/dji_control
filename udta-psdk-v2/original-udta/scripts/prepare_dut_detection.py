#!/usr/bin/env python3
"""Convert DUT Anti-UAV VOC annotations to YOLO and COCO layouts.

The original train/val/test split is preserved. Images are linked rather than
copied so the conversion adds little disk usage.
"""
from __future__ import annotations

import argparse
import json
import os
import xml.etree.ElementTree as ET
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
RAW = ROOT / "datasets" / "dut_anti_uav" / "raw"
OUT = ROOT / "datasets" / "dut_anti_uav" / "prepared"
SPLITS = ("train", "val", "test")


def parse_xml(path: Path) -> tuple[int, int, list[list[float]]]:
    root = ET.parse(path).getroot()
    width = int(root.findtext("size/width"))
    height = int(root.findtext("size/height"))
    boxes = []
    for obj in root.findall("object"):
        box = obj.find("bndbox")
        xmin = float(box.findtext("xmin"))
        ymin = float(box.findtext("ymin"))
        xmax = float(box.findtext("xmax"))
        ymax = float(box.findtext("ymax"))
        boxes.append([xmin, ymin, xmax, ymax])
    return width, height, boxes


def link(src: Path, dst: Path) -> None:
    dst.parent.mkdir(parents=True, exist_ok=True)
    if dst.exists() or dst.is_symlink():
        return
    os.symlink(os.path.relpath(src, dst.parent), dst)


def convert_split(split: str, limit: int | None) -> dict:
    images = sorted((RAW / split / "img").glob("*.jpg"))
    if limit:
        images = images[:limit]
    coco = {
        "info": {"description": "DUT Anti-UAV Detection"},
        "licenses": [],
        "categories": [{"id": 1, "name": "UAV", "supercategory": "aircraft"}],
        "images": [],
        "annotations": [],
    }
    ann_id = 1
    for image_id, src in enumerate(images, 1):
        width, height, boxes = parse_xml(RAW / split / "xml" / f"{src.stem}.xml")
        yolo_img = OUT / "yolo" / "images" / split / src.name
        link(src, yolo_img)
        label_path = OUT / "yolo" / "labels" / split / f"{src.stem}.txt"
        label_path.parent.mkdir(parents=True, exist_ok=True)
        lines = []
        for xmin, ymin, xmax, ymax in boxes:
            bw, bh = xmax - xmin, ymax - ymin
            cx, cy = xmin + bw / 2, ymin + bh / 2
            lines.append(f"0 {cx / width:.8f} {cy / height:.8f} {bw / width:.8f} {bh / height:.8f}")
            coco["annotations"].append({
                "id": ann_id,
                "image_id": image_id,
                "category_id": 1,
                "bbox": [xmin, ymin, bw, bh],
                "area": bw * bh,
                "iscrowd": 0,
            })
            ann_id += 1
        label_path.write_text("\n".join(lines) + ("\n" if lines else ""), encoding="utf-8")
        coco_img = OUT / "coco" / split / src.name
        link(src, coco_img)
        coco["images"].append({"id": image_id, "file_name": src.name, "width": width, "height": height})

    ann_dir = OUT / "coco" / "annotations"
    ann_dir.mkdir(parents=True, exist_ok=True)
    (ann_dir / f"instances_{split}.json").write_text(
        json.dumps(coco, ensure_ascii=False), encoding="utf-8"
    )
    # RF-DETR expects Roboflow-style COCO folders and this exact filename.
    (OUT / "coco" / split / "_annotations.coco.json").write_text(
        json.dumps(coco, ensure_ascii=False), encoding="utf-8"
    )
    return {"split": split, "images": len(images), "annotations": len(coco["annotations"])}


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--limit", type=int, default=None, help="Optional per-split pilot limit")
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    summaries = [convert_split(split, args.limit) for split in SPLITS]
    # RF-DETR's Roboflow loader names the validation split "valid".
    link(OUT / "coco" / "val", OUT / "coco" / "valid")
    yaml = (
        f"path: {OUT / 'yolo'}\n"
        "train: images/train\nval: images/val\ntest: images/test\n"
        "names:\n  0: UAV\n"
    )
    (OUT / "dut_uav.yaml").write_text(yaml, encoding="utf-8")
    (OUT / "manifest.json").write_text(json.dumps(summaries, indent=2), encoding="utf-8")
    print(json.dumps(summaries, indent=2))


if __name__ == "__main__":
    main()
