"""Indoor RGB baseline using chromaticity, component shapes and nominal heights."""
import faulthandler
import json
import math
import os
from pathlib import Path
from tempfile import TemporaryDirectory

import cv2
import numpy as np

from .benchmark import OUTPUT, RUNS
from .evaluate import obstacle_perception, read_truth, score_objects


def infer(image, focal):
    blue, green, red = cv2.split(image.astype(np.float32))
    brightness = np.maximum(1, blue + green + red)
    b, r = blue / brightness, red / brightness
    masks = {4: (b > .29) & (b < .325) & (r > .34) & (r < .37),
             5: (b > .19) & (b < .26) & (r > .39) & (r < .46),
             8: (b < .18) & (r > .42)}
    labels = np.zeros(blue.shape, np.uint8)
    depth = np.zeros(blue.shape, np.uint16)
    objects = []
    for category, raw in masks.items():
        mask = cv2.morphologyEx(raw.astype(np.uint8), cv2.MORPH_CLOSE, np.ones((3, 3), np.uint8))
        count, components, stats, _ = cv2.connectedComponentsWithStats(mask)
        for i in range(1, count):
            x, y, w, h, area = map(int, stats[i])
            if area < 20 or (category == 4 and h < 2*w):
                continue
            z = focal * {4: 5., 5: 1.8, 8: 1.1}[category] / h
            component = components == i
            labels[component] = category
            depth[component] = np.clip(round(z * 1000), 1, 65535)
            objects.append(dict(class_id=category, bbox_xywh=[x,y,w,h], distance_m=z))
    return labels, depth, objects


def run(sequence):
    dest = RUNS / "obstacles" / sequence.name
    if (dest / "metrics.json").is_file():
        return
    dest.parent.mkdir(parents=True, exist_ok=True)
    settings = json.loads((sequence / "manifest.json").read_text())["settings"]
    focal = settings["width"] / (2*math.tan(math.radians(settings["hfov_deg"])/2))
    with TemporaryDirectory(dir=dest.parent) as tmp:
        stage = Path(tmp) / "run"
        masks, depths = stage / "class", stage / "depth"
        masks.mkdir(parents=True)
        depths.mkdir()
        stream = cv2.VideoCapture(str(sequence / "input.mp4"))
        try:
            with (stage / "objects.jsonl").open("w") as log:
                index = 0
                while True:
                    ok, image = stream.read()
                    if not ok:
                        break
                    labels, depth, objects = infer(image, focal)
                    for directory, data in ((masks, labels), (depths, depth)):
                        if not cv2.imwrite(str(directory / f"{index:06}.png"), data):
                            raise OSError(directory)
                    log.write(json.dumps(dict(frame=index, obstacles=objects)) + "\n")
                    index += 1
        finally:
            stream.release()
        truth = read_truth(sequence / "truth.jsonl")
        if index != len(truth):
            raise ValueError(sequence)
        metrics = obstacle_perception(truth, sequence, None, depths, [4,5,8], masks, 2)
        metrics["objects"] = score_objects(truth, stage / "objects.jsonl", [4,5,8])
        (stage / "metrics.json").write_text(json.dumps(metrics, indent=2))
        os.rename(stage, dest)
    print(f"Complete obstacles {sequence.name}", flush=True)


if __name__ == "__main__":
    for manifest in sorted(OUTPUT.glob("*/manifest.json")):
        faulthandler.dump_traceback_later(300, exit=True)
        run(manifest.parent)
        faulthandler.cancel_dump_traceback_later()
