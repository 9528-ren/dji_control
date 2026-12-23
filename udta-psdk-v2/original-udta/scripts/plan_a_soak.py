"""Local paced soak, sampled parent/decoder RSS and actual R3 service times."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import subprocess
from threading import Event
from time import monotonic
from types import SimpleNamespace
import cv2
import numpy as np
import psutil
from scripts.plan_a_concurrency import Paced,LatestInput,GuardedUav,observer,clear_preview_padding

OUT=Path("output/plan_a_audit_20261215")


def monitor(done,decoder,stream,path):
    parent=psutil.Process()
    child=psutil.Process(decoder.pid)
    start=monotonic()
    with path.open('w') as f:
        while not done.is_set():
            try:
                rss=child.memory_info().rss
            except psutil.NoSuchProcess:
                rss=0
            print(json.dumps(dict(s=monotonic()-start,frames=len(stream.stamps),
                                  rss=parent.memory_info().rss,decoder=rss,threads=parent.num_threads(),
                                  fds=parent.num_fds())),file=f,flush=True)
            done.wait(1)


def run(path,count,enabled,guard):
    cmd=['ffmpeg','-nostdin','-loglevel','error','-threads','2',
         '-fflags','+genpts','-framerate','30','-f','h264','-i','concat:'+'|'.join([str(path)]*3),'-an','-filter_threads','1',
         '-vf','fps=12,scale=1280:960:force_original_aspect_ratio=decrease,pad=1280:960:(ow-iw)/2:(oh-ih)/2:color=magenta',
         '-frames:v',str(count),'-pix_fmt','bgr24','-f','rawvideo','pipe:1']
    prefix='on' if enabled else 'off'
    done=Event()
    results=[]
    with subprocess.Popen(cmd,stdout=subprocess.PIPE) as proc,ThreadPoolExecutor(2) as pool:
        stream=Paced(proc.stdout)
        memory=pool.submit(monitor,done,proc,stream,OUT/(prefix+'_rss.jsonl'))
        source=LatestInput(None,SimpleNamespace(stdout=stream),cache_decoded=enabled)
        job=pool.submit(observer,source) if enabled else None
        after=-1
        try:
            while True:
                frame=source.get(after,lambda:True)
                if not frame:
                    break
                after,_,raw,ts=frame
                start=monotonic()
                im,area=clear_preview_padding(raw)
                boxes,_=guard.detect(im,area)
                results.append(dict(index=after,start_age_ms=(start-ts)*1000,compute_ms=(monotonic()-start)*1000))
            events=job.result() if job else []
            if proc.wait() or len(stream.stamps)!=count:
                raise ValueError(f"Incomplete stream {len(stream.stamps)} / {count}")
        finally:
            done.set()
            memory.result()
    (OUT/(prefix+'.json')).write_text(json.dumps(dict(source=str(path),cmd=cmd,cache=enabled,
          r3=results,observer=events,decoded=count,stamps=[x-stream.stamps[0] for x in stream.stamps])))
    print(prefix,count,len(results),len(events),flush=True)


if __name__=='__main__':
    p=argparse.ArgumentParser()
    p.add_argument('path',type=Path)
    p.add_argument('--seconds',type=int,default=180)
    p.add_argument('--off',action='store_true')
    args=p.parse_args()
    if not args.path.is_file() or args.seconds<10:
        p.error('Need a local recording and at least ten seconds')
    OUT.mkdir(exist_ok=True,parents=True)
    cv2.setNumThreads(1)
    guard=GuardedUav(Path("output/vision_0247/manifest.json"),False)
    guard.detect(np.zeros((960,1280,3),np.uint8),(0,0,1280,960))
    run(args.path,12*args.seconds,not args.off,guard)
