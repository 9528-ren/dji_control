"""Time public images after training has finished, with a single GPU evaluator."""
import argparse
import json
import time
from pathlib import Path
import cv2
import numpy as np
from scripts.compare_small_eval import WORK, DATA, Detector, infer


def main(name,backend):
    choices=json.loads((WORK/'frozen_selection.json').read_text())['choices']
    choice=next(c for c in choices if c['name']==name)
    rows=[r for r in map(json.loads,(DATA/'prepared/base_manifest.jsonl').read_text().splitlines()) if r['split']=='val']
    selected=[rows[i] for i in np.linspace(0,len(rows)-1,50,dtype=int)]
    images=[cv2.imread(r['image']) for r in selected]
    result={}
    for mode in dict.fromkeys(('full640',choice['mode'])):
        detector=Detector(backend,Path(choice['weights']),960 if mode=='full960' else 640)
        for image in images[:5]:
            infer(detector,image,mode)
        timings=[];counts=[]
        for image in images:
            detector.torch.cuda.synchronize();started=time.perf_counter()
            _,passes=infer(detector,image,mode)
            detector.torch.cuda.synchronize()
            timings.append((time.perf_counter()-started)*1000);counts.append(passes)
        result[mode]=dict(images=50,median_ms=float(np.median(timings)),p95_ms=float(np.percentile(timings,95)),
                          fps=1000/float(np.mean(timings)),mean_passes=float(np.mean(counts)))
        del detector
    destination=WORK/'benchmark'
    destination.mkdir(exist_ok=True)
    (destination/(name+'.json')).write_text(json.dumps(dict(name=name,results=result,
        ids=[r['id'] for r in selected],hardware='RTX4060 8GB; FP32; one evaluator after all training',
        scope='Preprocessing + detector + crop merge. Excludes disk decode, transport, tracker and control.'),indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--name',required=True);parser.add_argument('--backend',required=True)
    args=parser.parse_args();main(args.name,args.backend)
