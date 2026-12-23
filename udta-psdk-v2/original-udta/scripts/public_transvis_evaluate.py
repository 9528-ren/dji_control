"""Run the author's five-frame detector with past-only windows and a repeated-frame control."""
import argparse
import hashlib
import importlib
import json
from pathlib import Path
import sys
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import summarize
from scripts.public_joint_eval import match
from scripts.public_refine_prepare import ROOT,WORK,read_rows


def network_bins(rows):
    bins={name:dict(targets=0,hits=0) for name in ('<8','8-16','16-32','>=32')}
    for row in rows:
        hits,_=match(row['truth'],[p for p in row['predictions'] if p[4]>=.55])
        gain=min(1280/row['width'],1280/row['height'])
        for i,(a,b,c,d) in enumerate(row['truth']):
            side=min(c-a,d-b)*gain
            name='<8' if side<8 else '8-16' if side<16 else '16-32' if side<32 else '>=32'
            bins[name]['targets']+=1
            bins[name]['hits']+=int(i in hits)
    for value in bins.values():
        value['recall']=value['hits']/value['targets'] if value['targets'] else None
    return bins


class TemporalDetector:
    def __init__(self,vendor,dependencies):
        sys.path[:0]=[str(vendor),str(dependencies)]
        sys.modules['timm.models.layers.drop']=importlib.import_module('timm.layers.drop')
        from models.experimental import attempt_load
        from utils.augmentations import letterbox
        from utils.general import non_max_suppression,scale_coords
        self.model=attempt_load(str(WORK/'vendor/transvis_nps.pt'),map_location='cuda:0').half().eval()
        assert self.model.model[-1].num_frames==5
        for module in self.model.modules():
            if isinstance(module,torch.nn.GELU) and not hasattr(module,'approximate'):
                module.approximate='none'
            if isinstance(module,torch.nn.Upsample) and not hasattr(module,'recompute_scale_factor'):
                module.recompute_scale_factor=None
            if module.__class__.__name__=='DropPath' and not hasattr(module,'scale_by_keep'):
                module.scale_by_keep=True
        self.letterbox,self.nms,self.remap=letterbox,non_max_suppression,scale_coords
        self.size=1280

    @torch.inference_mode()
    def predict(self,frames):
        views=[]
        for frame in frames:
            image,ratio,pad=self.letterbox(frame,self.size,auto=False)
            views.append(np.ascontiguousarray(image[:,:,::-1].transpose(2,0,1)))
        batch=torch.from_numpy(np.stack(views)).to('cuda:0').half()/255
        raw=self.model(batch)[0]
        boxes=self.nms(raw[-1:],conf_thres=.05,iou_thres=.45,classes=[0],max_det=300)[0]
        boxes[:,:4]=self.remap(batch.shape[2:],boxes[:,:4],frames[-1].shape,ratio_pad=(ratio,pad))
        return boxes[:,:5].float().cpu().tolist()


def video_window(row):
    path=row.get('original_video') or row['source_path']
    index=row['frame_index']
    start=max(0,index-4)
    cap=cv2.VideoCapture(str(path))
    cap.set(cv2.CAP_PROP_POS_FRAMES,start)
    frames=[]
    for number in range(start,index+1):
        ok,frame=cap.read()
        if not ok:
            raise RuntimeError((path,number))
        frames.append(frame)
    cap.release()
    while len(frames)<5:
        frames.insert(0,frames[0])
    return frames


def main(args):
    if args.stage=='field' and not (WORK/'freeze.json').exists():
        raise RuntimeError('Freeze the public-data selection before reading the user flight.')
    torch.set_num_threads(4);cv2.setNumThreads(2)
    detector=TemporalDetector(args.vendor,args.dependencies)
    detector.predict([np.zeros((720,1280,3),dtype=np.uint8)]*5)
    if args.stage=='public':
        nps=[r for r in read_rows(WORK/'manifest.jsonl') if r['split']=='val' and r['source']=='NPS-Drones'][::4]
        from scripts.tiny_uav_eval import fred_rows
        fred=fred_rows()[::6]
        rows=nps+fred
        lookup={(r['sequence_id'],r['frame_index']):r for r in read_rows(ROOT/'output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl')}
    else:
        from scripts.tiny_uav_eval import field_rows
        rows=[{**r,'source':'User flight'} for r in field_rows()]
        lookup={}
    output=WORK/f'transvis_{args.stage}.jsonl'
    if output.exists():
        raise FileExistsError(output)
    results=[]
    with output.with_suffix('.partial').open('w') as stream:
        for row in rows:
            if row['source']=='FRED':
                frames=[]
                for index in range(row['frame_index']-4,row['frame_index']+1):
                    previous=lookup.get((row['sequence_id'],index))
                    frames.append(cv2.imread(previous['image'] if previous else row['image']))
            else:
                frames=video_window(row)
            assert all(frame is not None for frame in frames)
            record=dict(id=row['id'],source=row['source'],sequence=row['sequence_id'],frame_index=row['frame_index'],
                        width=frames[-1].shape[1],height=frames[-1].shape[0],truth=row['boxes'])
            for name,window in (('past_five',frames),('repeated_current',[frames[-1]]*5)):
                torch.cuda.synchronize();start=perf_counter()
                predictions=detector.predict(window)
                torch.cuda.synchronize()
                record[name]=dict(predictions=predictions,milliseconds=(perf_counter()-start)*1000)
            results.append(record);stream.write(json.dumps(record)+'\n');stream.flush()
    output.with_suffix('.partial').replace(output)
    summary={}
    for source in sorted({r['source'] for r in results}):
        summary[source]={}
        for name in ('past_five','repeated_current'):
            values=[{**r,**r[name]} for r in results if r['source']==source]
            result=summarize(values,.55,'full1280')
            result['actual_1280_input_short_side_bins']=network_bins(values)
            result['median_ms']=float(np.median([r['milliseconds'] for r in values]))
            result['p95_ms']=float(np.percentile([r['milliseconds'] for r in values],95))
            summary[source][name]=result
    manifest=dict(summary=summary,weight_sha256=hashlib.sha256((WORK/'vendor/transvis_nps.pt').read_bytes()).hexdigest(),
        input_size=1280,confidence=.55,proposal_floor=.05,frames=5,precision='FP16',hardware=torch.cuda.get_device_name(),
        source='https://github.com/tusharsangam/TransVisDrone',
        compatibility='Legacy timm DropPath import alias and scale_by_keep=True. Missing GELU approximate defaults to exact none; missing Upsample recompute_scale_factor defaults to None. Evaluation mode disables stochastic depth.',
        scope='Author pretrained NPS checkpoint. NPS source split overlap not fully audited, so NPS results are diagnostic. FRED is a dispersed public subset. Repeated-current uses identical model weights. No user-flight fitting or threshold selection.',
        timing='Five-image preprocessing, inference, final-frame decode and remapping. Excludes source video decode.')
    (WORK/f'transvis_{args.stage}_summary.json').write_text(json.dumps(manifest,indent=2))
    print('TRANSVIS_COMPLETE',args.stage,{s:{n:(m['tp'],m['fp']) for n,m in v.items()} for s,v in summary.items()},flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--stage',choices=('public','field'),required=True)
    parser.add_argument('--vendor',type=Path,required=True)
    parser.add_argument('--dependencies',type=Path,required=True)
    main(parser.parse_args())
