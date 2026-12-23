"""Evaluate image detection and the unselected deployment acquisition pipeline.

No camera, SDK, aircraft control, or automatic target-selection command is used.
The temporal pipeline is scored only on contiguous, timestamped video material.
"""
from __future__ import annotations

import argparse
from collections import Counter, defaultdict
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import sys
from time import perf_counter

import cv2
import numpy as np


def load_module(path, name):
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


def box_iou(a, b):
    a, b = np.asarray(a, float).reshape(-1, 4), np.asarray(b, float).reshape(-1, 4)
    overlap = np.maximum(0, np.minimum(a[:, None, 2:], b[None, :, 2:])-np.maximum(a[:, None, :2], b[None, :, :2])).prod(2)
    area = lambda x: np.maximum(0, x[:, 2:]-x[:, :2]).prod(1)
    return overlap / np.maximum(1e-9, area(a)[:, None]+area(b)[None, :]-overlap)


def match(truth, predictions):
    """One prediction and one GT may participate in at most one IoU>=0.5 match."""
    if not truth or not predictions:
        return set(), set()
    iou = box_iou(truth, [p[:4] for p in predictions])
    pairs = sorted([(iou[i,j],i,j) for i,j in zip(*np.where(iou>=.5))], reverse=True)
    hits, used = set(), set()
    for _, i, j in pairs:
        i,j=int(i),int(j)
        if i not in hits and j not in used:
            hits.add(i)
            used.add(j)
    return hits, used


def source_canvas(image, truths):
    h,w=image.shape[:2]
    gain=min(1280/w,960/h)
    nw,nh=round(w*gain),round(h*gain)
    left,top=(1280-nw)//2,(960-nh)//2
    canvas=np.zeros((960,1280,3),np.uint8)
    canvas[top:top+nh,left:left+nw]=cv2.resize(image,(nw,nh),interpolation=cv2.INTER_LINEAR)
    boxes=[[x1*gain+left,y1*gain+top,x2*gain+left,y2*gain+top] for x1,y1,x2,y2 in truths]
    return canvas,boxes,(left,top,left+nw,top+nh)


class Detector:
    def __init__(self, weights, size):
        import torch
        from ultralytics import YOLO
        self.torch=torch
        self.size=size
        self.model=YOLO(str(weights)).model
        self.model.end2end=True  # deployed export uses the one-to-one head
        self.model.to('cuda').float().eval().fuse(verbose=False)
        self.model.end2end=True
        self.names={0:'uav'}
        with torch.inference_mode():
            self.model(torch.zeros(1,3,size,size,device='cuda'))
        torch.cuda.synchronize()

    def detect(self, image, roi=None):
        from deployment.manifold3.tensorrt_detect import prepare,decode
        sample=image
        xoff=yoff=0
        if roi is not None:
            xoff,yoff,right,bottom=roi
            sample=image[yoff:bottom,xoff:right]
        rgb,gain,left,top=prepare(sample,self.size,self.size)
        tensor=self.torch.from_numpy(rgb.transpose(2,0,1).copy()).to('cuda').float()[None]/255.
        with self.torch.inference_mode():
            result=self.model(tensor)
            result=(result[0] if isinstance(result,tuple) else result)[0].cpu().numpy()
        rows=decode(result,.18,gain,left,top,sample.shape)
        out=[]
        for x1,y1,x2,y2,score,category in rows:
            if category!=0 or x2-x1<2 or y2-y1<2:
                continue
            if roi is not None and (x1<2 or y1<2 or x2>sample.shape[1]-2 or y2>sample.shape[0]-2):
                continue
            out.append(('uav',[x1+xoff,y1+yoff,x2-x1,y2-y1],score))
        return out


def predictions(objects, threshold=.25):
    return [[x,y,x+w,y+h,score] for kind,(x,y,w,h),score in objects if kind=='uav' and score>=threshold]


def pixel_bin(value):
    for upper in (8,16,32,64):
        if value<upper:
            return f'<{upper}'
    return '>=64'


class Totals:
    def __init__(self):
        self.frames=0
        self.tp=self.fp=self.gt=0
        self.negatives=self.negative_fp_frames=0
        self.by_size=defaultdict(lambda:dict(targets=0,hits=0,widths=[],heights=[]))
        self.by_wh=defaultdict(lambda:dict(targets=0,hits=0))
        self.edge=dict(targets=0,hits=0)

    def add(self, truth, pred, size, content):
        hits,used=match(truth,pred)
        self.frames+=1;self.tp+=len(hits);self.fp+=len(pred)-len(used);self.gt+=len(truth)
        if not truth:
            self.negatives+=1;self.negative_fp_frames+=bool(pred)
        gain=min(size/1280,size/960)
        for i,(x1,y1,x2,y2) in enumerate(truth):
            w,h=(x2-x1)*gain,(y2-y1)*gain
            # Stable 640-input bins are used for paired comparisons across input sizes.
            fixed_w,fixed_h=(x2-x1)*.5,(y2-y1)*.5
            group=self.by_size[pixel_bin(min(fixed_w,fixed_h))]
            group['targets']+=1;group['hits']+=i in hits;group['widths'].append(w);group['heights'].append(h)
            group=self.by_wh[f'{pixel_bin(w)} x {pixel_bin(h)}'];group['targets']+=1;group['hits']+=i in hits
            cx=((x1+x2)/2-content[0])/(content[2]-content[0])
            cy=((y1+y2)/2-content[1])/(content[3]-content[1])
            if min(cx,cy,1-cx,1-cy)<.15:
                self.edge['targets']+=1;self.edge['hits']+=i in hits
        return hits,used

    def result(self):
        ratio=lambda n,d:n/d if d else None
        groups={}
        for name,v in self.by_size.items():
            groups[name]=dict(targets=v['targets'],hits=v['hits'],recall=ratio(v['hits'],v['targets']),
                              actual_input_width_median=float(np.median(v['widths'])),
                              actual_input_height_median=float(np.median(v['heights'])))
        return dict(frames=self.frames,targets=self.gt,tp=self.tp,fp=self.fp,
                    precision=ratio(self.tp,self.tp+self.fp),recall=ratio(self.tp,self.gt),
                    negative_frames=self.negatives,negative_frames_with_fp=self.negative_fp_frames,
                    fixed_640_min_side_bins=groups,
                    actual_input_width_height_bins={k:dict(v,recall=ratio(v['hits'],v['targets'])) for k,v in self.by_wh.items()},
                    edge=dict(self.edge,recall=ratio(self.edge['hits'],self.edge['targets'])))


def evaluate(args):
    import torch
    torch.set_num_threads(4);cv2.setNumThreads(2)
    work=args.work
    os.environ['YOLO_CONFIG_DIR']=str(work/'ultralytics_config')
    os.environ['MPLCONFIGDIR']=str(work/'mplconfig')
    old=load_module(work/'baseline/deployed_field_server.py','public_old_server')
    tiled=load_module(work/'baseline/local_tiled_field_server.py','public_tiled_server')
    if args.dataset=='test':
        frozen=json.loads((work/'freeze.json').read_text())
        expected_confidence=.25 if args.config=='baseline_640' else frozen['candidate_confidence']
        if abs(args.confidence-expected_confidence)>1e-9:
            raise ValueError('Confidence differs from frozen supplemental scheme')
        if args.limit:
            raise ValueError('Do not score a selected fraction of the frozen independent clips')
        if hashlib.sha256((work/'prepared/test_manifest.jsonl').read_bytes()).hexdigest()!=frozen['test_manifest_sha256']:
            raise ValueError('Independent test manifest changed after freeze')
        if hashlib.sha256(Path(__file__).read_bytes()).hexdigest()!=frozen['eval_code_sha256']:
            raise ValueError('Evaluation code changed after freeze')
        if args.config not in ('baseline_640',frozen['config']):
            raise ValueError('Independent test may compare only frozen candidate and deployment baseline')
    weights=work/'baseline/train_init.pt' if args.config=='baseline_640' else Path(json.loads((work/'training_complete.json').read_text())['best'])
    if args.dataset=='test':
        expected=frozen['baseline_sha256'] if args.config=='baseline_640' else frozen['weights_sha256']
        if hashlib.sha256(weights.read_bytes()).hexdigest()!=expected:
            raise ValueError('Weights changed after the independent-test freeze')
    size=960 if args.config=='trained_960' else 640
    detector=Detector(weights,size)
    person=None
    person_path=work/'baseline/person.onnx'
    if person_path.exists():
        sys.path.insert(0,str(Path('/media/stafff/data2/UDTA_validation/complex_20261207/vendor/site_packages')))
        from deployment.manifold3.tensorrt_detect import OnnxCpu
        person=OnnxCpu(person_path)
    filename={'images':'trainval_manifest.jsonl','streams':'val_stream_manifest.jsonl','test':'test_manifest.jsonl'}[args.dataset]
    rows=[json.loads(l) for l in (work/'prepared'/filename).read_text().splitlines()]
    source_durations={}
    if args.dataset=='images':rows=[r for r in rows if r['split']=='val']
    if args.dataset=='test':
        grouped=defaultdict(list)
        for row in rows:grouped[row['sequence_id']].append(row)
        sampled=[]
        for seq,items in grouped.items():
            items.sort(key=lambda r:r['frame_index'])
            source_durations[seq]=items[-1]['timestamp_s']-items[0]['timestamp_s']+.033333
            chosen=set(round(tick*30/12) for tick in range(int((len(items)-1)/30*12)+1))
            sampled.extend(r for i,r in enumerate(items) if i in chosen)
        rows=sampled
    if args.dataset=='streams':
        for row in rows:
            seq=row['sequence_id']
            if seq not in source_durations:
                cap=cv2.VideoCapture(row['original_video'])
                source_durations[seq]=cap.get(cv2.CAP_PROP_FRAME_COUNT)/cap.get(cv2.CAP_PROP_FPS)
                cap.release()
    rows.sort(key=lambda r:(r['source'],r['sequence_id'],r['frame_index']))
    if args.limit:rows=rows[:args.limit]
    output=work/'evaluation'/f'{args.dataset}_{args.config}{args.tag}'
    output.mkdir(parents=True,exist_ok=False)
    stages={name:Totals() for name in ('raw_full','merged_crop','after_temporal','final')}
    times=[];hist=Counter();sequence=None;index=0;raw_search=motion=None
    roi_pixel_groups=defaultdict(lambda:dict(targets=0,hits=0))
    seq_times=defaultdict(list);events=[];active_fp=[];examples=[]
    sequence_scores=defaultdict(lambda:dict(frames=0,targets=0,hits=0,fp=0,visible_start=None,first_hit=None,max_miss_s=0.,miss_start=None))
    with (output/'frames.jsonl').open('w') as log:
        for number,row in enumerate(rows):
            if row['sequence_id']!=sequence:
                sequence=row['sequence_id'];index=0;raw_search=old.UavSearch();motion=old.UavMotionGate();active_fp=[]
            image=cv2.imread(row['image'])
            if image is None:raise ValueError(row['image'])
            # Match the trainer's exact-duplicate-label removal; original annotations remain untouched.
            truth=list(map(list,dict.fromkeys(tuple(b) for b in row['boxes'])))
            frame,truth,content=source_canvas(image,truth)
            now=float(row['timestamp_s']) if row['timestamp_s'] is not None else 0.
            torch.cuda.synchronize();started=perf_counter()
            full=[o for o in detector.detect(frame) if o[2]>=args.confidence]
            auxiliary=[]
            if person is not None:
                auxiliary=old.Detectors.__new__(old.Detectors)
                auxiliary.options=type('Options',(),{'uav_model':person_path})()
                auxiliary=auxiliary.detect_exported(frame,person,'person')
            merged=[*full,*auxiliary]
            roi=None
            if index%4==2:
                roi=(tiled.uav_search_roi(content,index//4) if args.config=='trained_tiled_640'
                     else old.center_roi(content,.65 if (index//4)%2 else .50))
                crop=[o for o in detector.detect(frame,roi) if o[2]>=args.confidence]
                merged=old.merge_uav_views(merged,crop)
            if args.dataset=='images':
                temporal=final=merged
            else:
                temporal=raw_search.candidates(merged,now)
                final=temporal if args.config=='diagnostic_nomotion' else motion.apply(frame,temporal,now)
            torch.cuda.synchronize();elapsed=(perf_counter()-started)*1000;times.append(elapsed)
            objects=dict(raw_full=full,merged_crop=merged,after_temporal=temporal,final=final)
            scored={}
            for stage,items in objects.items():
                pp=predictions(items,args.confidence);hits,used=stages[stage].add(truth,pp,size,content)
                scored[stage]=dict(boxes=pp,hits=sorted(hits),unmatched_predictions=[i for i in range(len(pp)) if i not in used])
            for stage in ('raw_full','merged_crop','after_temporal','final'):
                hist[stage+'_matched_targets']+=len(scored[stage]['hits'])
            crop_sizes=[]
            for ti,(x1,y1,x2,y2) in enumerate(truth):
                if roi is not None and x1>=roi[0] and y1>=roi[1] and x2<=roi[2] and y2<=roi[3]:
                    crop_gain=min(size/(roi[2]-roi[0]),size/(roi[3]-roi[1]))
                    wh=[(x2-x1)*crop_gain,(y2-y1)*crop_gain]
                    crop_sizes.append(dict(target=ti,input_wh=wh))
                    group=roi_pixel_groups[f'{pixel_bin(wh[0])} x {pixel_bin(wh[1])}']
                    group['targets']+=1;group['hits']+=ti in scored['merged_crop']['hits']
            seq_times[sequence].append(now)
            q=sequence_scores[sequence];q['frames']+=1;q['targets']+=len(truth);q['hits']+=len(scored['final']['hits']);q['fp']+=len(scored['final']['unmatched_predictions'])
            if truth and args.dataset!='images':
                if q['visible_start'] is None:q['visible_start']=now
                if scored['final']['hits']:
                    if q['first_hit'] is None:q['first_hit']=now
                    q['miss_start']=None
                else:
                    if q['miss_start'] is None:q['miss_start']=now
                    q['max_miss_s']=max(q['max_miss_s'],now-q['miss_start']+1/12)
            else:q['miss_start']=None
            # Consecutive spatially overlapping false boxes are one diagnostic event.
            if args.dataset!='images':
                for j in scored['final']['unmatched_predictions']:
                    box=scored['final']['boxes'][j][:4]
                    hit=next((e for e in active_fp if now-e['last']<=1. and box_iou([box],[e['box']])[0,0]>=.3),None)
                    if hit is None:
                        hit=dict(sequence=sequence,start=now,last=now,box=box);events.append(hit);active_fp.append(hit)
                    else:hit.update(last=now,box=box)
                active_fp=[e for e in active_fp if now-e['last']<=1.]
            if len(examples)<12 and (len(scored['final']['hits'])<len(truth) or scored['final']['unmatched_predictions']):
                if sum(e['sequence']==sequence for e in examples)<2:
                    name=f'failure_{len(examples):02d}.jpg'
                    shown=frame.copy()
                    for x1,y1,x2,y2 in truth:cv2.rectangle(shown,(round(x1),round(y1)),(round(x2),round(y2)),(0,220,0),2)
                    for x1,y1,x2,y2,score in scored['final']['boxes']:
                        cv2.rectangle(shown,(round(x1),round(y1)),(round(x2),round(y2)),(0,0,255),2)
                        cv2.putText(shown,f'{score:.2f}',(round(x1),max(15,round(y1))),cv2.FONT_HERSHEY_SIMPLEX,.5,(0,0,255),1)
                    cv2.imwrite(str(output/name),shown)
                    examples.append(dict(file=name,id=row['id'],sequence=sequence,truth=truth,predictions=scored['final']['boxes']))
            log.write(json.dumps(dict(id=row['id'],sequence=sequence,frame_index=row['frame_index'],timestamp_s=row['timestamp_s'],
                                      truth=truth,content_box=content,roi=roi,crop_target_input_sizes=crop_sizes,
                                      stages=scored,processing_ms=elapsed))+'\n')
            index+=1
            if number%200==0:print('EVAL',args.dataset,args.config,number,'/',len(rows),flush=True)
    duration=sum(source_durations.values()) if args.dataset!='images' else None
    for q in sequence_scores.values():
        q['first_discovery_delay_s']=None if q['first_hit'] is None else q['first_hit']-q['visible_start']
    summary=dict(config=args.config,dataset=args.dataset,weights=str(weights),weights_sha256=hashlib.sha256(weights.read_bytes()).hexdigest(),
                 eval_code_sha256=hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
                 manifest_sha256=hashlib.sha256((work/'prepared'/filename).read_bytes()).hexdigest(),
                 input_size=size,confidence=args.confidence,match_iou=.5,hardware='NVIDIA RTX 4060 8GB + Intel i7-14700F',
                 scope='Image detection' if args.dataset=='images' else 'Unselected detection/acquisition stream; no LETrack lock, aircraft dynamics or control',
                 coco_auxiliary='exact deployed model enabled' if person is not None else 'MISSING: COCO conflict rejection omitted identically in every comparison; not exact full deployment baseline',
                 stages={k:v.result() for k,v in stages.items()},stage_target_counts=dict(hist),
                 roi_input_width_height_bins={k:dict(v,recall=v['hits']/v['targets']) for k,v in roi_pixel_groups.items()},
                 roi_bins_scope='Targets fully contained in an executed ROI; hits measured after full/crop merge; full-frame bins retained for paired comparisons',
                 timing=dict(median_ms=float(np.median(times)),p95_ms=float(np.percentile(times,95)),serial_processing_fps=1000/float(np.mean(times)),
                             excludes='File decode, camera/network queues and rendering; GPU synchronized; not Manifold3 speed'),
                 sequences=dict(sequence_scores),duration_s=duration,false_positive_events=len(events),
                 source_durations_s=source_durations,time_metric_uncertainty_s=1/12,
                 false_positive_events_per_hour=None if duration is None else len(events)*3600/duration,
                 events=events,examples=examples,
                 restrictions='Sparse MAV-VID images scored without temporal gates; ROI spatial schedule evaluated on paired sampled images, not as a timed video. Test thresholds and model selected on internal data only.')
    (output/'summary.json').write_text(json.dumps(summary,indent=2))
    print('EVALUATION_COMPLETE',output,flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work',type=Path,default=Path('/media/stafff/data2/UDTA_training/public_joint_20261208'))
    parser.add_argument('--dataset',choices=('images','streams','test'),required=True)
    parser.add_argument('--config',choices=('baseline_640','trained_640','trained_960','trained_tiled_640','diagnostic_nomotion'),required=True)
    parser.add_argument('--limit',type=int)
    parser.add_argument('--confidence',type=float,default=.25)
    parser.add_argument('--tag',default='',help='Output suffix for internal-only smoke tests')
    evaluate(parser.parse_args())
