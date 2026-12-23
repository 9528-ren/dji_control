"""Evaluate the temporal stage using saved RGB detector outputs; preserve raw measurements."""
import csv
import json
import os
import time
from pathlib import Path
from tempfile import TemporaryDirectory

import cv2

from .evaluate import read_truth, tracking
from .final_model import OUT
from .matrix import OUTPUT
from .temporal import ShortTrack


def source(split,name):
    if split=="release_matrix":
        return OUTPUT/name
    folder="holdout" if split=="release_rooms" else "challenge_inputs"
    path=OUT/folder/name
    if (path/"manifest.json").is_file():
        return path
    return OUT.parent/"indoor_final"/folder/name


def run(split,directory):
    dest=OUT/"temporal"/split/directory.name
    if (dest/"metrics.json").is_file():
        return
    dest.parent.mkdir(parents=True,exist_ok=True)
    seq=source(split,directory.name)
    cap=cv2.VideoCapture(str(seq/"input.mp4"))
    fps=cap.get(cv2.CAP_PROP_FPS)
    tracker=ShortTrack()
    with TemporaryDirectory(dir=dest.parent) as tmp:
        stage=Path(tmp)/"run"
        stage.mkdir()
        try:
            with (directory/"frames.csv").open() as raw,(stage/"frames.csv").open("w") as f:
                out=csv.writer(f)
                out.writerow(["frame","x","y","w","h","pipeline_ms","state"])
                for row in csv.DictReader(raw):
                    ok,image=cap.read()
                    if not ok:
                        raise ValueError(seq)
                    box=[float(row[k]) for k in ("x","y","w","h")] if row["w"] else None
                    start=time.perf_counter()
                    estimate,state=tracker.update(image,box,fps)
                    elapsed=float(row["pipeline_ms"])+(time.perf_counter()-start)*1000
                    out.writerow([row["frame"],*(estimate or [""]*4),elapsed,state])
        finally:
            cap.release()
        metrics=tracking(read_truth(seq/"truth.jsonl"),stage/"frames.csv",.5,3,2)
        if metrics["missing_rows_as_no_box"]:
            raise ValueError(seq)
        (stage/"metrics.json").write_text(json.dumps(metrics,indent=2))
        os.rename(stage,dest)


if __name__=="__main__":
    cv2.setNumThreads(1)
    for split in ("release_rooms","release_matrix","challenge"):
        for path in sorted((OUT/split).glob("*/metrics.json")):
            run(split,path.parent)
