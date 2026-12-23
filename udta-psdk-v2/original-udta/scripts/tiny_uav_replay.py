"""Compare fixed search and a stateful local detector on identical field frames."""
from collections import defaultdict
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from time import perf_counter

import cv2
import imageio_ffmpeg
import numpy as np
import torch

from scripts.field_p2_evaluate import Detector
from scripts.tiny_uav_eval import field_rows, record, score, WORK, INITIAL, FIXED
from scripts.tiny_uav_focus import detect_global, FocusDetector


def plot(frame, predictions, threshold, label, mode, roi, timestamp):
    height, width = frame.shape[:2]
    preview = cv2.resize(frame,(960,540),interpolation=cv2.INTER_AREA)

    def point(x,y):
        return round(x*960/width), round(y*540/height)

    if roi:
        a,b,c,d = roi
        cv2.rectangle(preview,point(a,b),point(c,d),(240,195,0),2)
    for a,b,c,d,s in predictions:
        if s < threshold:
            continue
        x,y=point(a,b)
        cv2.rectangle(preview,(x,y),point(c,d),(0,220,255),2)
        cv2.putText(preview,f"{s:.2f}",(x,max(y-4,14)),cv2.FONT_HERSHEY_SIMPLEX,.48,(0,220,255),1)
    cv2.rectangle(preview,(0,0),(960,32),(30,30,30),-1)
    cv2.putText(preview,f"{label}  |  {mode}  |  {timestamp:.2f}s  |  conf {threshold:.2f}",
                (12,23),cv2.FONT_HERSHEY_SIMPLEX,.57,(255,255,255),1,cv2.LINE_AA)
    return preview


def measure(detector, focus, frame, timestamp, threshold):
    torch.cuda.synchronize()
    start=perf_counter()
    if focus is None:
        boxes, calls = detect_global(detector,frame,threshold)
        mode, roi = "global", None
    else:
        boxes, calls, mode, roi = focus.predict(frame,timestamp)
    torch.cuda.synchronize()
    return boxes, calls, mode, roi, perf_counter()-start


def replay(path, annotations, detector, policy, output):
    capture=cv2.VideoCapture(str(path))
    count=round(capture.get(cv2.CAP_PROP_FRAME_COUNT))
    fps=capture.get(cv2.CAP_PROP_FPS)
    assert 20 < fps < 65 and max(annotations)<count
    regular = {round(tick*fps/12) for tick in range(int(count/fps*12))}
    for anchor in annotations:
        near=min(regular,key=lambda index:abs(index-anchor))
        regular.remove(near)
    sample = regular | set(annotations)
    threshold=policy["new_threshold"]
    focused=FocusDetector(detector,threshold)
    file=output/(path.stem+".mp4")
    temporary=output/(path.stem+".partial.mp4")
    frames={"fixed":[],"focus":[]}
    ffmpeg=imageio_ffmpeg.get_ffmpeg_exe()
    command=[ffmpeg,"-hide_banner","-v","error","-y","-f","rawvideo","-pixel_format","bgr24",
             "-video_size","1920x540","-framerate","12","-i","-","-c:v","libx264",
             "-preset","fast","-crf","22","-pix_fmt","yuv420p","-movflags","+faststart",str(temporary)]
    with subprocess.Popen(command,stdin=subprocess.PIPE) as encoder:
        assert encoder.stdin is not None
        try:
            for index in range(count):
                if not capture.grab():
                    raise RuntimeError((path,index))
                if index not in sample:
                    continue
                ok,frame=capture.retrieve()
                if not ok:
                    raise RuntimeError((path,index))
                t=index/fps
                row=annotations.get(index,dict(id=f"{path.stem}_{index:06d}",sequence_id=path.name,
                                         frame_index=index,timestamp_s=t,boxes=None))
                previews=[]
                for name, focus, label in (("fixed",None,"Fixed tiled search"),("focus",focused,"AFOD-inspired ROI")):
                    predictions,calls,state,roi,seconds=measure(detector,focus,frame,t,threshold)
                    r=record(row,frame,predictions,seconds,calls,state=state,roi=roi)
                    frames[name].append(r)
                    previews.append(plot(frame,predictions,threshold,label,state,roi,t))
                encoder.stdin.write(np.hstack(previews).tobytes())
        finally:
            capture.release()
            encoder.stdin.close()
        if encoder.wait():
            raise RuntimeError(f"Video encode failed for {path}")
    temporary.replace(file)
    subprocess.run([ffmpeg,"-v","error","-xerror","-i",str(file),"-f","null","-"],check=True)
    assert all(sum(r["truth"] is not None for r in group)==len(annotations) for group in frames.values())
    (output/(path.stem+".json")).write_text(json.dumps(dict(source=str(path),fps=fps,policy=policy,frames=frames)))
    print("REPLAY",path.name,len(sample),flush=True)
    return frames


def main(baseline=False):
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    policy=json.loads((WORK/"policy.json").read_text())
    if baseline:
        policy=dict(checkpoint=str(INITIAL),new_threshold=FIXED,
                    sha256=hashlib.sha256(INITIAL.read_bytes()).hexdigest(),
                    provenance="Prior round weight and frozen tiling+refinement threshold")
    detector=Detector(Path(policy["checkpoint"]),640)
    by_video=defaultdict(dict)
    for row in field_rows():
        by_video[row["source_path"]][row["frame_index"]]=row
    output=WORK/("replay_prior_weight" if baseline else "replay")
    output.mkdir(exist_ok=True)
    combined=defaultdict(list)
    for path,rows in by_video.items():
        metadata=output/(Path(path).stem+".json")
        if metadata.exists():
            saved=json.loads(metadata.read_text())
            assert saved["policy"]==policy
            frames=saved["frames"]
        else:
            frames=replay(Path(path),rows,detector,policy,output)
        for name,records in frames.items():
            combined[name].extend(records)
    result={}
    for name,records in combined.items():
        labelled=[r for r in records if r["truth"] is not None]
        result[name]=dict(annotated=score(labelled,policy["new_threshold"]),
                          replayed_frames=len(records),local_frames=sum(r["state"]=="local" for r in records),
                          mean_model_calls=float(np.mean([r["passes"] for r in records])),
                          median_ms=float(np.median([r["milliseconds"] for r in records])),
                          p95_ms=float(np.percentile([r["milliseconds"] for r in records],95)))
    summary=WORK/("replay_prior_weight_summary.json" if baseline else "replay_summary.json")
    summary.write_text(json.dumps(result,indent=2))
    print("REPLAY_COMPLETE",flush=True)


if __name__=="__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--prior-weight",action="store_true")
    main(parser.parse_args().prior_weight)
