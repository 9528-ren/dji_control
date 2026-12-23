"""Render the frozen public-selected pipeline on the complete retained flight clips."""
import hashlib
import json
from pathlib import Path
import subprocess
from time import perf_counter

import cv2
import imageio_ffmpeg
import numpy as np
import torch

from scripts.compare_small_eval import infer
from scripts.field_focus_benchmark import field_frames
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.public_refine_prepare import ROOT,WORK
from scripts.tiny_uav_replay import plot


def main():
    frozen=json.loads((WORK/'freeze.json').read_text())
    choice=next(c for c in frozen['candidates'] if c['name']=='best' and c['variant']=='refined' and c['threshold']==.55)
    assert hashlib.sha256(Path(choice['weights']).read_bytes()).hexdigest()==choice['sha256']
    torch.set_num_threads(4);cv2.setNumThreads(2)
    detector=Detector(choice['weights'],640)
    output=WORK/'replay';output.mkdir(exist_ok=True)
    histories=[]
    metadata=ROOT/'output/tiny_uav_20261208/replay_prior_weight'
    for source in sorted(metadata.glob('*.json')):
        file=output/(source.stem+'.mp4')
        temporary=file.with_suffix('.partial.mp4')
        command=[imageio_ffmpeg.get_ffmpeg_exe(),'-v','error','-y','-f','rawvideo','-pixel_format','bgr24',
            '-video_size','1920x540','-framerate','12','-i','-','-c:v','libx264','-preset','fast',
            '-crf','22','-pix_fmt','yuv420p','-movflags','+faststart',str(temporary)]
        records=[]
        with subprocess.Popen(command,stdin=subprocess.PIPE) as encoder:
            try:
                for row,image in field_frames(source):
                    torch.cuda.synchronize();start=perf_counter()
                    proposals,views=infer(detector,image,'tiles640_border')
                    boxes,crops=refine(detector,image,proposals)
                    views+=len(crops)
                    torch.cuda.synchronize();elapsed=(perf_counter()-start)*1000
                    timestamp=row['time_s']
                    previous=plot(image,row['predictions'],.55,'Prior P2','fixed tiles',None,timestamp)
                    current=plot(image,boxes,.55,'Public-trained P2','fixed tiles',None,timestamp)
                    encoder.stdin.write(np.hstack([previous,current]).tobytes())
                    records.append(dict(id=row['id'],time_s=timestamp,frame_index=row['frame_index'],
                        truth=row['truth'],predictions=boxes,milliseconds=elapsed,views=views))
            finally:
                encoder.stdin.close()
            if encoder.wait():
                raise RuntimeError(file)
        temporary.replace(file)
        subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(),'-v','error','-xerror','-i',str(file),'-f','null','-'],check=True)
        (output/(source.stem+'.json')).write_text(json.dumps(dict(source=str(source),freeze=choice,frames=records)))
        histories.extend(records)
    assert len(histories)==871
    result=dict(frames=len(histories),labelled_frames=sum(r['truth'] is not None for r in histories),
        median_ms=float(np.median([r['milliseconds'] for r in histories])),
        p95_ms=float(np.percentile([r['milliseconds'] for r in histories],95)),hardware=torch.cuda.get_device_name(),
        timing='Training-only comparison at unchanged0.55. New pipeline preprocessing, inference and remapping. Excludes decode, rendering, transport and tracking.',
        limitation='Only the 39 human-reviewed frames support detection metrics. Unlabelled replay frames provide visual inspection.')
    (WORK/'replay_summary.json').write_text(json.dumps(result,indent=2))
    print('FROZEN_REPLAY_COMPLETE',result['frames'],flush=True)


if __name__=='__main__':
    main()
