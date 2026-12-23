"""Replay the complete existing flight with the public-validation-selected detector."""
import json
from pathlib import Path
import subprocess
import cv2
from scripts.compare_small_eval import WORK, Detector, infer


def main():
    frozen=json.loads((WORK/'frozen_selection.json').read_text())
    eligible=[c for c in frozen['choices'] if c['metrics']['precision']>=.8]
    choice=max(eligible or frozen['choices'],key=lambda c:c['metrics']['small_f2'])
    strict=next(c for c in json.loads((WORK/'strict_selection.json').read_text())['choices'] if c['name']==choice['name'])
    backend='rtm' if choice['name']=='rtmdet_s' else 'yolo'
    detector=Detector(backend,Path(choice['weights']),960 if choice['mode']=='full960' else 640)
    output=WORK/'continuous_replay'
    output.mkdir(exist_ok=False)
    (output/'frozen_choice.json').write_text(json.dumps(choice,indent=2))
    source=Path('/media/stafff/data2/UDTA_field/20261208_1034/raw')
    for video in sorted(source.glob('*.MP4')):
        capture=cv2.VideoCapture(str(video))
        fps=capture.get(cv2.CAP_PROP_FPS)
        assert capture.isOpened() and fps>0
        intermediate=output/(video.stem+'.working.mp4')
        writer=cv2.VideoWriter(str(intermediate),cv2.VideoWriter_fourcc(*'mp4v'),12,(1280,720))
        assert writer.isOpened()
        index=0; next_time=0.; rows=[]
        while capture.grab():
            timestamp=index/fps
            if timestamp+1e-6>=next_time:
                ok,image=capture.retrieve()
                assert ok
                predictions,passes=infer(detector,image,choice['mode'])
                predictions=[p for p in predictions if p[4]>=choice['threshold']]
                rows.append(dict(frame=index,time_s=timestamp,predictions=predictions,passes=passes))
                preview=cv2.resize(image,(1280,720))
                for x1,y1,x2,y2,score in predictions:
                    left,top,right,bottom=[round(v/3) for v in (x1,y1,x2,y2)]
                    color=(0,255,0) if score>=strict['threshold'] else (0,165,255)
                    cv2.rectangle(preview,(left,top),(right,bottom),color,2)
                    cv2.putText(preview,f'{score:.2f}',(left,max(20,top-5)),cv2.FONT_HERSHEY_SIMPLEX,.5,color,1)
                cv2.putText(preview,f'{choice["name"]} {choice["mode"]} {timestamp:.2f}s green>={strict["threshold"]}',(12,28),cv2.FONT_HERSHEY_SIMPLEX,.6,(255,255,255),2)
                writer.write(preview)
                next_time+=1/12
            index+=1
        writer.release();capture.release()
        repository=Path(__file__).resolve().parents[1]
        ffmpeg=next((repository/'.venv/lib').glob('python*/site-packages/imageio_ffmpeg/binaries/ffmpeg-linux-*'))
        subprocess.run([str(ffmpeg),'-hide_banner','-loglevel','error','-i',str(intermediate),
                        '-c:v','libx264','-preset','fast','-crf','20','-movflags','+faststart',
                        str(output/(video.stem+'.mp4'))],check=True)
        intermediate.unlink()
        (output/(video.stem+'.json')).write_text(json.dumps(dict(source=str(video),source_frames=index,
            source_fps=fps,sampled_frames=len(rows),frames=rows,strict_threshold=strict['threshold'],
            scope='Detection replay at 12Hz. Continuous identity and target visibility have no manual ground truth.')))
        print('REPLAY_COMPLETE',video.name,len(rows),flush=True)


if __name__=='__main__':
    main()
