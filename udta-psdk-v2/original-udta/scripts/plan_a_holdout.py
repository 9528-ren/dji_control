"""Fixed systematic NPS sample excluding development clips. Never fit on these rows."""
import json
import argparse
from pathlib import Path
from time import perf_counter
import cv2
from scripts.plan_a_candidates import records, source_canvas, GuardedUav

ROOT = Path("output/plan_a_localization_20261215")
MANIFEST = Path("/media/stafff/data2/UDTA_training/tiny_uav_20261208/manifest.jsonl")


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--offset",action="store_true",help="Separate within-video sample shifted by six records")
    args=p.parse_args()
    cv2.setNumThreads(1)
    ROOT.mkdir(parents=True, exist_ok=True)
    guard = GuardedUav(Path("output/vision_0247/manifest.json"),False)
    with (ROOT/("offset.jsonl" if args.offset else "holdout.jsonl")).open("w") as f:
        for clip in ("Clip_10","Clip_40","Clip_48"):
            rows = sorted((r for r in records(MANIFEST) if r.get("sequence_id")==clip
                           and r["split"]=="test"),key=lambda r:r["frame_index"])
            for r in rows[6 if args.offset else 0::12]:
                image, labels, area = source_canvas(cv2.imread(r["image"]),r["boxes"])
                start = perf_counter()
                boxes, trace = guard.detect(image,area)
                ms = (perf_counter()-start)*1000
                f.write(json.dumps(dict(group=clip,id=r["id"],gt=labels,boxes={"r3":boxes},ms=ms))+"\n")
                f.flush()


if __name__=="__main__":
    main()
