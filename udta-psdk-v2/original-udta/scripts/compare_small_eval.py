"""Compare detectors and automatic tiles using public validation before field replay."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import time

import cv2
import numpy as np
from scripts.public_joint_eval import source_canvas, match, box_iou

WORK = Path('/media/stafff/data2/UDTA_training/small_target_compare_20261208')
DATA = Path('/media/stafff/data2/UDTA_training/small_hardneg_20261208_r2')


class Detector:
    def __init__(self, backend, weights, size):
        import torch
        self.torch, self.backend, self.size = torch, backend, size
        torch.set_num_threads(4)
        if backend == 'yolo':
            from ultralytics import YOLO
            self.model = YOLO(str(weights))
            self.nms_free = getattr(self.model.model.model[-1], 'one2one_cv2', None) is not None
        else:
            from mmdet.apis import init_detector
            self.model = init_detector(str(WORK/'rtmdet_s_public.py'), str(weights), device='cuda:0')

    def predict(self, image):
        if self.backend == 'yolo':
            result = self.model.predict(image, imgsz=self.size, conf=.05, iou=.45,
                                        device=0, rect=False, verbose=False, max_det=300,
                                        nms=False if self.nms_free else None)[0]
            return result.boxes.data.cpu().numpy()[:, :5].tolist()
        from mmdet.apis import inference_detector
        # The official test pipeline performs resize, normalization and coordinate remapping.
        from mmengine.dataset import Compose
        pipeline = [dict(type='LoadImageFromNDArray'),
                    dict(type='Resize', scale=(self.size,self.size), keep_ratio=True),
                    dict(type='Pad', size=(self.size,self.size), pad_val=dict(img=(114,114,114))),
                    dict(type='PackDetInputs', meta_keys=('img_id','img_path','ori_shape','img_shape','scale_factor'))]
        output = inference_detector(self.model, image, test_pipeline=Compose(pipeline)).pred_instances
        return np.column_stack((output.bboxes.cpu().numpy(), output.scores.cpu().numpy())).tolist()


def positions(length, tile):
    if length <= tile:
        return [0]
    values = list(range(0, length-tile+1, round(tile*.8)))
    return sorted(set(values+[length-tile]))


def predict_views(detector, views):
    batch = getattr(detector, 'predict_batch', None)
    if batch is not None:
        return batch(views)
    return [detector.predict(view) for view in views]


def infer(detector, image, mode, *, minimum_tile_score=0.0, tile_source_width=1920, tile_edge=640, trace=None):
    if not mode.startswith('tiles640'):
        canvas, _, content = source_canvas(image, [])
        gain = min(1280/image.shape[1], 960/image.shape[0])
        predictions = detector.predict(canvas)
        remapped = [[(p[0]-content[0])/gain, (p[1]-content[1])/gain,
                     (p[2]-content[0])/gain, (p[3]-content[1])/gain,p[4]] for p in predictions]
        if trace is not None:
            trace.update(views=[dict(source="global", origin=list(content[:2]), original_gain=gain,
                                     detector_boxes=predictions, remapped=remapped, border_rejected=[])],
                         before_merge=remapped, after_merge=remapped)
        return remapped, 1
    # Cap the tile source independently of the full-frame view and the network input.
    gain = min(1.,tile_source_width/image.shape[1])
    frame = cv2.resize(image, (round(image.shape[1]*gain),round(image.shape[0]*gain)))
    canvas, _, content = source_canvas(image, [])
    tiles = [(left,top,frame[top:top+tile_edge,left:left+tile_edge])
             for top in positions(frame.shape[0],tile_edge) for left in positions(frame.shape[1],tile_edge)]
    full, *local = predict_views(detector, [canvas] + [tile for _,_,tile in tiles])
    canvas_gain = min(1280/image.shape[1],960/image.shape[0])
    predictions = [[(a-content[0])/canvas_gain,(b-content[1])/canvas_gain,
                    (c-content[0])/canvas_gain,(d-content[1])/canvas_gain,score]
                   for a,b,c,d,score in full if score>=minimum_tile_score]
    if trace is not None:
        trace["views"] = [dict(source="global", origin=list(content[:2]), original_gain=canvas_gain,
                               detector_boxes=full, remapped=predictions.copy(), border_rejected=[])]
    for (left,top,crop), boxes in zip(tiles,local,strict=True):
        view = None
        if trace is not None:
            view = dict(source="tile", origin=[left,top], original_gain=gain, detector_boxes=boxes,
                        remapped=[], border_rejected=[])
            trace["views"].append(view)
        for x1,y1,x2,y2,score in boxes:
            if score < minimum_tile_score:
                continue
            mapped = [(x1+left)/gain,(y1+top)/gain,(x2+left)/gain,(y2+top)/gain,score]
            if mode == 'tiles640_border':
                truncated = ((left > 0 and x1 < 2) or (top > 0 and y1 < 2)
                             or (left+crop.shape[1] < frame.shape[1] and x2 > crop.shape[1]-2)
                             or (top+crop.shape[0] < frame.shape[0] and y2 > crop.shape[0]-2))
                if truncated:
                    if view is not None:
                        view["border_rejected"].append(mapped)
                    continue
            predictions.append(mapped)
            if view is not None:
                view["remapped"].append(mapped)
    # Class-independent NMS merges overlapping crop detections without GT-dependent choices.
    keep = []
    for prediction in sorted(predictions,key=lambda p:p[4],reverse=True):
        if not keep or max(box_iou([prediction[:4]],[p[:4] for p in keep])[0]) < .45:
            keep.append(prediction)
    if trace is not None:
        trace["before_merge"] = predictions
        trace["after_merge"] = keep
    return keep, len(tiles)+1


def summarize(records, threshold, mode='full640'):
    tp=fp=gt=negatives=negative_fp_frames=0
    edge=dict(targets=0,hits=0)
    bins={name:dict(targets=0,hits=0,widths=[],heights=[],input_widths=[],input_heights=[]) for name in ('<8','8-16','16-32','>=32')}
    for row in records:
        pred=[p for p in row['predictions'] if p[4]>=threshold]
        hits,used=match(row['truth'],pred)
        tp+=len(hits); fp+=len(pred)-len(used); gt+=len(row['truth'])
        if not row['truth']:
            negatives+=1;negative_fp_frames+=bool(pred)
        gain=min(640/row['width'],480/row['height'])
        for index,box in enumerate(row['truth']):
            side=min(box[2]-box[0],box[3]-box[1])*gain
            key='<8' if side<8 else '8-16' if side<16 else '16-32' if side<32 else '>=32'
            bins[key]['targets']+=1; bins[key]['hits']+=index in hits
            bins[key]['widths'].append((box[2]-box[0])*gain)
            bins[key]['heights'].append((box[3]-box[1])*gain)
            input_gain=gain*(1.5 if mode=='full960' else 1.)
            if mode.startswith('tiles640'):
                proxy_gain=min(1.,1920/row['width'])
                width=round(row['width']*proxy_gain);height=round(row['height']*proxy_gain)
                contained=any(box[0]*proxy_gain>=left and box[2]*proxy_gain<=min(width,left+640)
                              and box[1]*proxy_gain>=top and box[3]*proxy_gain<=min(height,top+640)
                              for left in positions(width,640) for top in positions(height,640))
                if contained:
                    input_gain=max(input_gain,proxy_gain*640/min(640,max(width,height)))
            bins[key]['input_widths'].append((box[2]-box[0])*input_gain)
            bins[key]['input_heights'].append((box[3]-box[1])*input_gain)
            cx=(box[0]+box[2])/2/row['width']; cy=(box[1]+box[3])/2/row['height']
            if min(cx,cy,1-cx,1-cy)<.15:
                edge['targets']+=1;edge['hits']+=index in hits
    for group in bins.values():
        for source,destination in [('widths','fixed640_width_median'),('heights','fixed640_height_median'),
                                   ('input_widths','best_complete_input_width_median'),('input_heights','best_complete_input_height_median')]:
            values=group.pop(source)
            group[destination]=float(np.median(values)) if values else None
        group['recall']=group['hits']/group['targets'] if group['targets'] else None
    precision=tp/(tp+fp) if tp+fp else 0
    recall=tp/gt if gt else 0
    small=sum(v['targets'] for k,v in bins.items() if k in ('<8','8-16'))
    small_hits=sum(v['hits'] for k,v in bins.items() if k in ('<8','8-16'))
    small_recall=small_hits/small if small else 0
    f2=5*precision*small_recall/(4*precision+small_recall) if precision+small_recall else 0
    return dict(frames=len(records),targets=gt,tp=tp,fp=fp,precision=precision,recall=recall,
                fixed_full640_size_bins=bins,small_recall=small_recall,small_f2=f2,edge=edge,
                negative_frames=negatives,negative_frames_with_predictions=negative_fp_frames)


def main(args):
    cv2.setNumThreads(2)
    os.environ['YOLO_CONFIG_DIR']=str(WORK/'ultralytics_config')
    output=WORK/'evaluation'/args.name/args.mode
    output.mkdir(parents=True,exist_ok=False)
    size=960 if args.mode=='full960' else 640
    detector=Detector(args.backend,args.weights,size)
    rows=[r for r in map(json.loads,(DATA/'prepared/base_manifest.jsonl').read_text().splitlines()) if r['split']=='val']
    records=[]
    for index,row in enumerate(rows):
        image=cv2.imread(row['image'])
        detector.torch.cuda.synchronize(); started=time.perf_counter()
        predictions,passes=infer(detector,image,args.mode)
        detector.torch.cuda.synchronize()
        records.append(dict(id=row['id'],truth=row['boxes'],predictions=predictions,
                            width=image.shape[1],height=image.shape[0],passes=passes,
                            milliseconds=(time.perf_counter()-started)*1000))
        if index%200==0: print(args.name,args.mode,index,len(rows),flush=True)
    curve={str(t):summarize(records,t,args.mode) for t in (.1,.15,.2,.25,.35,.45,.55,.65,.75)}
    eligible=[(float(t),m) for t,m in curve.items() if m['precision']>=.8]
    threshold,metrics=max(eligible or [(float(t),m) for t,m in curve.items()],key=lambda item:item[1]['small_f2'])
    result=dict(name=args.name,mode=args.mode,weights=str(args.weights),
                weights_sha256=hashlib.sha256(args.weights.read_bytes()).hexdigest(),threshold=threshold,
                selected_on='public internal validation only',metrics=metrics,curve=curve,
                median_ms=float(np.median([r['milliseconds'] for r in records][5:])),
                p95_ms=float(np.percentile([r['milliseconds'] for r in records][5:],95)),
                hardware='RTX4060 FP32; preproc/model/crop merge; excludes decode, tracker and control',
                size_policy='Bins fixed by target short side after full-frame640 scaling; tile effective scale differs.')
    (output/'frames.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in records))
    (output/'summary.json').write_text(json.dumps(result,indent=2))
    print(json.dumps(result['metrics']),flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--backend',choices=['yolo','rtm'],required=True)
    parser.add_argument('--weights',type=Path,required=True)
    parser.add_argument('--name',required=True)
    parser.add_argument('--mode',choices=['full640','full960','tiles640','tiles640_border'],required=True)
    main(parser.parse_args())
