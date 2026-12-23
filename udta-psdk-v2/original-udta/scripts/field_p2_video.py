"""Replay both original field clips with the frozen detector at timestamped 12Hz."""
from pathlib import Path
import json
import subprocess
import argparse
import cv2
import torch
from scripts.field_p2_prepare import WORK,ROOT
from scripts.field_p2_evaluate import Detector
from scripts.compare_small_eval import infer


def main(policy=None,output=None):
    if policy:
        choice=json.loads(policy.read_text())
        choice['size']=choice['global_size']
        choice['mode']=choice.get('first_stage_mode','full1280')
        from scripts.field_p2_verify_roi import refine
        local=Detector(Path(choice['weights']),choice['local_size'])
    else:
        choice=json.loads((WORK/'frozen.json').read_text())['choice']
    detector=Detector(Path(choice['weights']),choice['size'])
    output=output or WORK/('replay_final' if policy else 'replay')
    output.mkdir(exist_ok=True)
    raw=ROOT/'output/field_retrieval_20261208/videos'
    for path in sorted(raw.glob('*.MP4')):
        destination=output/(path.stem+'.mp4')
        if destination.exists() and destination.with_suffix('.json').exists():continue
        capture=cv2.VideoCapture(str(path))
        fps=capture.get(cv2.CAP_PROP_FPS)
        count=round(capture.get(cv2.CAP_PROP_FRAME_COUNT))
        selected={round(i*fps/12) for i in range(int(count/fps*12))}
        temporary=output/(path.stem+'.avi')
        writer=cv2.VideoWriter(str(temporary),cv2.VideoWriter_fourcc(*'MJPG'),12,(1920,1080))
        assert writer.isOpened()
        frames=[]
        for index in range(count):
            ok,image=capture.read()
            if not ok:raise RuntimeError((path,index))
            if index not in selected:continue
            predictions,passes=infer(detector,image,choice['mode'])
            if policy:
                predictions,_=refine(local,image,predictions)
            accepted=[p for p in predictions if p[4]>=choice['threshold']]
            frames.append(dict(source_frame=index,timestamp_s=index/fps,predictions_original=accepted))
            preview=cv2.resize(image,(1920,1080))
            for a,b,c,d,score in accepted:
                cv2.rectangle(preview,(round(a/2),round(b/2)),(round(c/2),round(d/2)),(0,210,255),2)
                cv2.putText(preview,f'{score:.2f}',(round(a/2),max(20,round(b/2)-5)),cv2.FONT_HERSHEY_SIMPLEX,.6,(0,210,255),2)
            cv2.putText(preview,f'{index/fps:.2f}s conf {choice["threshold"]:.2f}',(20,35),cv2.FONT_HERSHEY_SIMPLEX,.8,(255,255,255),2)
            writer.write(preview)
        writer.release()
        capture.release()
        ffmpeg=ROOT/'.venv/lib/python3.10/site-packages/imageio_ffmpeg/binaries/ffmpeg-linux-x86_64-v7.0.2'
        subprocess.run([str(ffmpeg),'-v','error','-y','-i',str(temporary),'-c:v','libx264','-crf','22','-pix_fmt','yuv420p','-movflags','+faststart',str(destination)],check=True)
        subprocess.run([str(ffmpeg),'-v','error','-i',str(destination),'-f','null','-'],check=True)
        temporary.unlink()
        destination.with_suffix('.json').write_text(json.dumps(dict(source=str(path.resolve()),fps=fps,frames=frames,choice=choice,
            scope='Detection only. Sparse field labels do not establish tracking identity, discovery delay or false-alarm event count.'),indent=2))
        print('REPLAY_COMPLETE',path.name,len(frames),flush=True)

if __name__=='__main__':
    torch.set_num_threads(4)
    parser=argparse.ArgumentParser()
    parser.add_argument('--policy',type=Path)
    parser.add_argument('--output',type=Path)
    args=parser.parse_args()
    main(args.policy,args.output)
