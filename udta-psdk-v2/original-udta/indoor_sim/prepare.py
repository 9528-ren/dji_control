"""Build paired indoor perception fixtures. Run as python -m indoor_sim.prepare."""
import argparse
import json
import math
import os
import shutil
import tempfile
from dataclasses import asdict, replace
from pathlib import Path

import cv2
import numpy as np

from .imaging import PRESETS, apply_imaging
from .scene import IndoorScene

ROOT = Path(__file__).resolve().parent
TARGETS = ("drone", "cart", "mannequin")
CLASS_NAMES = {4: "column", 5: "crate", 8: "barrier"}
FORMAT = "indoor-perception-v1"


def bounding_box(mask):
    x, y, w, h = cv2.boundingRect(mask.astype(np.uint8))
    return [x, y, w, h] if w and h else None


def write_png(path, image):
    if not cv2.imwrite(str(path), image):
        raise OSError(f"Could not write {path}")


def save_json(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False, allow_nan=False) + "\n")


def read_cases():
    return json.loads((ROOT / "cases.json").read_text())


def resolve_case(args):
    spec = read_cases()
    case = {**spec["defaults"], **spec["cases"][args.case]}
    if args.target not in case.get("targets", TARGETS):
        raise ValueError(f"{args.case} requires target in {case['targets']}")
    for key in ("fps", "seed", "width", "height", "seconds"):
        if getattr(args, key) is not None:
            case[key] = getattr(args, key)
    if not (1 <= case["fps"] <= 120 and 0.1 <= case["seconds"] <= 120 and
            128 <= case["width"] <= 1920 and 96 <= case["height"] <= 1080 and
            case["seed"] >= 0 and case["width"] % 2 == case["height"] % 2 == 0):
        raise ValueError("Use even dimensions 128..1920 by 96..1080, fps 1..120, seconds 0.1..120, seed >=0.")
    return case


def labels(frame, index, t, target_type, present, paths, range_factor):
    ids, semantic, depth = frame["instance"], frame["semantic"], frame["depth_m"]
    target = ids == 100
    amodal = frame["target_amodal"] if present else np.zeros_like(target)
    n_visible, n_projected = int(target.sum()), int(amodal.sum())
    if np.any(target & ~amodal):
        raise ValueError("Visible target pixels outside the in-view amodal silhouette")
    if not present:
        visibility = "absent"
    elif not n_projected:
        visibility = "out_of_view"
    elif not n_visible:
        visibility = "occluded"
    else:
        visibility = "visible" if n_visible == n_projected else "partial"
    obstacles = []
    foreground = np.isin(semantic, list(CLASS_NAMES))
    for object_id in np.unique(ids[foreground]):
        mask = ids == object_id
        cat = int(semantic[mask][0])
        z = depth[mask]
        slant = z * range_factor[mask]
        obstacles.append({"instance_id": int(object_id), "class_id": cat, "class_name": CLASS_NAMES[cat],
                          "bbox_xywh": bounding_box(mask), "mask_area_px": int(mask.sum()),
                          "distance_m": float(np.median(z)), "nearest_depth_m": float(z.min()),
                          "nearest_range_m": float(slant.min())})
    other = bounding_box(ids == 101)
    return {"frame": index, "time_s": t, "target_class": target_type, "target_present": present,
            "visible_bbox_xywh": bounding_box(target), "amodal_bbox_xywh": bounding_box(amodal),
            "visible_fraction": n_visible / n_projected if n_projected else 0.0,
            "visibility": visibility, "visible_px": n_visible, "projected_px": n_projected,
            "distractor_bboxes_xywh": [other] if other else [], "obstacles": obstacles,
            **paths, "geometry": frame["meta"]}


def render_sequence(directory, case, name, target, scene=None):
    width, height = case["width"], case["height"]
    fps, count = case["fps"], max(1, round(case["fps"] * case["seconds"]))
    hfov = case["hfov_deg"]
    if scene is None:
        scene = IndoorScene(width=width, height=height, hfov_deg=hfov, layout=case["layout"])
    focal = width / (2 * math.tan(math.radians(hfov) / 2))
    y, x = np.ogrid[:height, :width]
    range_factor = np.sqrt(1 + ((x-(width-1)/2)/focal)**2 + ((y-(height-1)/2)/focal)**2)
    dirs = ("semantic", "instance", "depth", "amodal")
    for folder in dirs:
        (directory / folder).mkdir()
    video = cv2.VideoWriter(str(directory / "input.mp4"), cv2.VideoWriter_fourcc(*"mp4v"), fps, (width,height))
    if not video.isOpened():
        raise RuntimeError("Could not open mp4v output")
    counts = {}
    try:
        with (directory / "truth.jsonl").open("w") as file:
            for index in range(count):
                t = index / fps
                frame = scene.render(t, motion=case["motion"], camera=case["camera"],
                                     distractor=case["distractor"], texture=case["texture"],
                                     target_present=case["target_present"], target_type=target,
                                     target_y_offset_m=case.get("target_y_offset_m", 0.0))
                image = apply_imaging(frame["bgr"], case["imaging"], t_s=t, seed=case["seed"],
                                      frame_index=index, light_xy=case.get("light_xy"), overrides=case.get("effects"))
                video.write(image)
                filename = f"{index:06}.png"
                paths = {f"{folder}_path": f"{folder}/{filename}" for folder in dirs}
                z = frame["depth_m"]
                depth_mm = np.zeros(z.shape, np.uint16)
                valid = np.isfinite(z) & (z > 0)
                depth_mm[valid] = np.rint(1000 * z[valid]).clip(1, 65535).astype(np.uint16)
                for folder, arr in zip(dirs, (frame["semantic"], frame["instance"], depth_mm,
                                             frame["target_amodal"].astype(np.uint8)*255)):
                    write_png(directory / paths[f"{folder}_path"], arr)
                row = labels(frame, index, t, target, case["target_present"], paths, range_factor)
                counts[row["visibility"]] = counts.get(row["visibility"], 0) + 1
                file.write(json.dumps(row, allow_nan=False, separators=(",", ":")) + "\n")
    finally:
        video.release()
    capture = cv2.VideoCapture(str(directory / "input.mp4"))
    try:
        decoded = sum(iter(capture.grab, False))
    finally:
        capture.release()
    if decoded != count:
        raise RuntimeError(f"MP4 round trip yielded {decoded} frames instead of {count}")
    save_json(directory / "manifest.json",
              {"format": FORMAT, "case": name, "target_type": target, "frames": count,
               "settings": case, "visibility_counts": counts,
               "effective_imaging": asdict(replace(PRESETS[case["imaging"]], **case.get("effects", {}))),
               "encoding": "mp4v", "opencv": cv2.__version__, "numpy": np.__version__})
    return counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("list")
    generate = sub.add_parser("generate")
    generate.add_argument("--case", choices=read_cases()["cases"], default="reference")
    generate.add_argument("--target", choices=TARGETS, default="drone")
    generate.add_argument("--out", type=Path, required=True)
    for key in ("fps", "width", "height", "seed"):
        generate.add_argument("--" + key, type=int)
    generate.add_argument("--seconds", type=float)
    args = parser.parse_args()
    if args.action == "list":
        for name, case in read_cases()["cases"].items():
            print(f"{name:16s} {case['title']}  ({', '.join(case.get('targets', TARGETS))})")
        return
    case = resolve_case(args)
    dest = args.out.resolve()
    if dest.exists():
        parser.error(f"Output already exists: {dest}. Choose a new directory.")
    dest.parent.mkdir(parents=True, exist_ok=True)
    temporary = Path(tempfile.mkdtemp(prefix=f".{dest.name}-", dir=dest.parent))
    try:
        counts = render_sequence(temporary, case, args.case, args.target)
        os.rename(temporary, dest)
    finally:
        if temporary.exists():
            shutil.rmtree(temporary)
    print(f"{dest}  {counts}")


if __name__ == "__main__":
    main()
