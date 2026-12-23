"""Evaluate guarded AFOD and batched fixed search on the same offline frames."""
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

from scripts.field_candidate_consensus import OUTPUT
from scripts.field_p2_evaluate import Detector
from scripts.public_joint_eval import box_iou, match
from scripts.tiny_uav_eval import FIXED, INITIAL, WORK, fred_rows, score
from scripts.tiny_uav_focus import FocusDetector, detect_global
from scripts.tiny_uav_replay import plot

REFRESH_SECONDS = 1/3
LOCAL_MARGIN = .08
BATCH_LIMIT = 6


class BatchDetector(Detector):
    def predict_batch(self, views):
        boxes = []
        for index in range(0,len(views),BATCH_LIMIT):
            results = self.model.predict(views[index:index+BATCH_LIMIT],imgsz=self.size,conf=.05,iou=.45,
                                         device=0,rect=False,verbose=False,max_det=300,nms=False)
            for result in results:
                values = result.boxes.data.cpu().numpy()
                boxes.append(values[values[:,5]==0,:5].tolist())
        return boxes


def measure(method):
    torch.cuda.synchronize()
    start=perf_counter()
    output=method()
    torch.cuda.synchronize()
    return output, (perf_counter()-start)*1000


def field_frames(metadata):
    sequence=json.loads(metadata.read_text())
    reference={r["frame_index"]:r for r in sequence["frames"]["fixed"]}
    path=Path(sequence["source"])
    video=cv2.VideoCapture(str(path))
    try:
        for index in range(max(reference)+1):
            if not video.grab():
                raise ValueError((path,index))
            if index not in reference:
                continue
            ok,image=video.retrieve()
            if not ok:
                raise ValueError((path,index))
            yield reference[index],image
    finally:
        video.release()


def guarded(detector):
    return FocusDetector(detector,FIXED,refresh_seconds=REFRESH_SECONDS,local_margin=LOCAL_MARGIN)


def thresholded(boxes):
    return [r for r in boxes if r[4]>=FIXED]


def pair_check(a,b):
    a,b=thresholded(a),thresholded(b)
    if len(a)!=len(b):
        return dict(passed=False,left=len(a),right=len(b))
    if not a:
        return dict(passed=True,left=0,right=0,min_iou=1.,max_score_error=0.)
    ious=box_iou([p[:4] for p in a],[p[:4] for p in b])
    choices=ious.argmax(axis=1)
    minimum=float(ious[np.arange(len(a)),choices].min())
    maximum=max(abs(p[4]-b[i][4]) for p,i in zip(a,choices))
    return dict(passed=len(set(choices))==len(a) and minimum>=.99 and maximum<=.01,
                left=len(a),right=len(b),min_iou=minimum,max_score_error=maximum)


def timed_boxes(template,result,elapsed,state,roi=None):
    boxes,calls=result
    return {**template,"predictions":thresholded(boxes),"passes":calls,"state":state,"roi":roi,"milliseconds":elapsed}


def run_field(detector, single):
    folder=OUTPUT/"replay"
    folder.mkdir(exist_ok=True)
    traces={"fixed":[],"afod":[],"guarded":[]}
    checks=[]
    ffmpeg=imageio_ffmpeg.get_ffmpeg_exe()
    for metadata in sorted((WORK/"replay_prior_weight").glob("*.json")):
        old_focus={r["frame_index"]:r for r in json.loads(metadata.read_text())["frames"]["focus"]}
        output=folder/(metadata.stem+".mp4")
        temporary=output.with_suffix(".partial.mp4")
        local=guarded(detector)
        command=[ffmpeg,"-v","error","-y","-f","rawvideo","-pixel_format","bgr24","-video_size","1920x540",
                 "-framerate","12","-i","-","-c:v","libx264","-preset","fast","-crf","22","-pix_fmt","yuv420p",
                 "-movflags","+faststart",str(temporary)]
        clip={name:[] for name in traces}
        with subprocess.Popen(command,stdin=subprocess.PIPE) as encoder:
            try:
                for index,(source,image) in enumerate(field_frames(metadata)):
                    if index==0:
                        detect_global(detector,image,FIXED)
                        detect_global(single,image,FIXED)
                    timestamp=source["time_s"]
                    fixed,elapsed=measure(lambda:detect_global(detector,image,FIXED))
                    clip["fixed"].append(timed_boxes(source,fixed,elapsed,"global"))
                    if source["truth"] is not None or index%24==0:
                        reference,single_ms=measure(lambda:detect_global(single,image,FIXED))
                        checks.append(dict(id=source["id"],single_ms=single_ms,batch_ms=elapsed,
                                           **pair_check(reference[0],fixed[0])))
                    (boxes,calls,state,roi),elapsed=measure(lambda:local.predict(image,timestamp))
                    clip["guarded"].append(timed_boxes(source,(boxes,calls),elapsed,state,roi))
                    clip["afod"].append(old_focus[source["frame_index"]])
                    reference=plot(image,fixed[0],FIXED,"Fixed tiled search","global",None,timestamp)
                    result=plot(image,boxes,FIXED,"Guarded AFOD",state,roi,timestamp)
                    encoder.stdin.write(np.hstack((reference,result)).tobytes())
                    if index%150==0:
                        print(metadata.stem,index,flush=True)
            finally:
                encoder.stdin.close()
            if encoder.wait():
                raise RuntimeError(f"Video encode failed: {output}")
        subprocess.run([ffmpeg,"-v","error","-xerror","-i",str(temporary),"-f","null","-"],check=True)
        temporary.replace(output)
        (folder/(metadata.stem+".json")).write_text(json.dumps(clip))
        for name in traces:
            traces[name].extend(clip[name])
    assert all(len(r)==871 for r in traces.values())
    assert sum(r["truth"] is not None for r in traces["fixed"])==39
    report={}
    for name,rows in traces.items():
        out=score([r for r in rows if r["truth"] is not None],FIXED)
        out["video_frames"]=len(rows)
        out["video_median_ms"]=float(np.median([r["milliseconds"] for r in rows]))
        out["video_p95_ms"]=float(np.percentile([r["milliseconds"] for r in rows],95))
        out["video_mean_calls"]=float(np.mean([r["passes"] for r in rows]))
        out["states"]={state:sum(r["state"]==state for r in rows) for state in ("local","global","fallback")}
        report[name]=out
    reference_hits=[]
    for a,b in zip(traces["fixed"],traces["guarded"],strict=True):
        if a["truth"] is None:
            continue
        left,_=match(a["truth"],thresholded(a["predictions"]))
        right,_=match(b["truth"],thresholded(b["predictions"]))
        if left-right or right-left:
            reference_hits.append(dict(sequence=a["sequence"],time_s=a["time_s"],lost=len(left-right),
                                       gained=len(right-left),state=b["state"],roi=b["roi"]))
    (OUTPUT/"field.json").write_text(json.dumps(dict(metrics=report,changed_matches=reference_hits,parity=checks),indent=2))
    print("FIELD_COMPLETE", {name:(r["tp"],r["fp"]) for name,r in report.items()},flush=True)


def run_fred(detector):
    results={name:[] for name in ("fixed","afod","guarded")}
    previous=None
    for index,row in enumerate(fred_rows()):
        frame=cv2.imread(row["image"])
        if frame is None:
            raise FileNotFoundError(row["image"])
        if row["sequence_id"]!=previous:
            focus=FocusDetector(detector,FIXED)
            cautious=guarded(detector)
            previous=row["sequence_id"]
        timestamp=row["timestamp_s"]
        template=dict(id=row["id"],sequence=previous,width=row["width"],height=row["height"],truth=row["boxes"],time_s=timestamp)
        fixed,elapsed=measure(lambda:detect_global(detector,frame,FIXED))
        results["fixed"].append(timed_boxes(template,fixed,elapsed,"global"))
        for name,method in [("afod",focus),("guarded",cautious)]:
            (boxes,calls,state,roi),elapsed=measure(lambda:method.predict(frame,timestamp))
            results[name].append(timed_boxes(template,(boxes,calls),elapsed,state,roi))
        if index%200==0:
            print("FRED",index,flush=True)
    metrics={name:score(records,FIXED) for name,records in results.items()}
    (OUTPUT/"fred.json").write_text(json.dumps(metrics,indent=2))
    for name,rows in results.items():
        (OUTPUT/f"fred_{name}.jsonl").write_text("".join(json.dumps(r)+"\n" for r in rows))
    print("FRED_COMPLETE", {name:(v["tp"],v["fp"]) for name,v in metrics.items()},flush=True)


def main(stage):
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    settings=dict(weights=str(INITIAL),sha256=hashlib.sha256(INITIAL.read_bytes()).hexdigest(),
                  conf=FIXED,refresh_seconds=REFRESH_SECONDS,local_margin=LOCAL_MARGIN,batch_limit=BATCH_LIMIT,
                  policy="Same confidence and prior weight. Verify guarded fallback and batching without using field truth to select settings.")
    (OUTPUT/"settings.json").write_text(json.dumps(settings,indent=2))
    detector=BatchDetector(INITIAL,640)
    if stage in ("all","field"):
        run_field(detector,Detector(INITIAL,640))
    if stage in ("all","fred"):
        run_fred(detector)


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--stage",choices=("all","field","fred"),default="all")
    main(parser.parse_args().stage)
