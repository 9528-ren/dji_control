"""Replay cached frozen detections through the deployed acquisition filters."""
from collections import defaultdict
import json
import sys
import cv2
from scripts.compare_small_eval import WORK, DATA, summarize
from scripts.public_joint_eval import source_canvas, load_module


def main():
    sys.path.insert(0,'/media/stafff/data2/UDTA_validation/complex_20261207/vendor/site_packages')
    from deployment.manifold3.tensorrt_detect import OnnxCpu
    old=load_module(DATA/'baseline/deployed_field_server.py','compare_deployed_filters')
    person_path=DATA/'baseline/person.onnx'
    person=OnnxCpu(person_path)
    auxiliary_detector=old.Detectors.__new__(old.Detectors)
    auxiliary_detector.options=type('Options',(),{'uav_model':person_path})()
    sources={r['id']:r for r in map(json.loads,(DATA/'prepared/test_manifest.jsonl').read_text().splitlines())}
    primary=json.loads((WORK/'frozen_selection.json').read_text())['choices']
    strict=json.loads((WORK/'strict_selection.json').read_text())['choices']
    choices=[dict(c,scheme_id=c['name']) for c in primary]+[dict(c,scheme_id=c['name']+'_precision') for c in strict]
    auxiliary_cache={};results={}
    output=WORK/'acquisition_filters'
    output.mkdir(exist_ok=False)
    for choice in choices:
        name=choice['scheme_id']
        rows=json.loads((WORK/'independent'/choice['name']/'frames.json').read_text())[choice['mode']]
        rows.sort(key=lambda r:(sources[r['id']]['sequence_id'],sources[r['id']]['frame_index']))
        stages=defaultdict(list);sequence=None
        for index,row in enumerate(rows):
            source=sources[row['id']]
            if source['sequence_id']!=sequence:
                sequence=source['sequence_id'];search=old.UavSearch();motion=old.UavMotionGate()
            image=cv2.imread(source['image'])
            frame,_,content=source_canvas(image,[])
            gain=min(1280/image.shape[1],960/image.shape[0]);left,top=content[:2]
            objects=[('uav',[(x1*gain+left),(y1*gain+top),(x2-x1)*gain,(y2-y1)*gain],score)
                     for x1,y1,x2,y2,score in row['predictions'] if score>=choice['threshold']]
            if row['id'] not in auxiliary_cache:
                auxiliary_cache[row['id']]=auxiliary_detector.detect_exported(frame,person,'person')
            temporal=search.candidates(objects+auxiliary_cache[row['id']],float(source['timestamp_s']))
            final=motion.apply(frame,temporal,float(source['timestamp_s']))
            for stage,items in [('candidates',objects),('after_temporal',temporal),('after_motion',final)]:
                predictions=[[(x-left)/gain,(y-top)/gain,(x+w-left)/gain,(y+h-top)/gain,score]
                             for kind,(x,y,w,h),score in items if kind=='uav']
                stages[stage].append(dict(row,predictions=predictions))
            if index%300==0:print('FILTER_REPLAY',name,index,len(rows),flush=True)
        metrics={stage:summarize(items,choice['threshold'],choice['mode']) for stage,items in stages.items()}
        outdoor={stage:summarize([r for r in items if r['sequence']!='187'],choice['threshold'],choice['mode']) for stage,items in stages.items()}
        results[name]=dict(all=metrics,outdoor=outdoor,threshold=choice['threshold'],
                          temporal_matched_loss=metrics['candidates']['tp']-metrics['after_temporal']['tp'],
                          motion_matched_loss=metrics['after_temporal']['tp']-metrics['after_motion']['tp'])
        (output/(name+'_frames.json')).write_text(json.dumps(stages))
    (output/'summary.json').write_text(json.dumps(dict(results=results,
        scope='Deployed unselected acquisition filters, fixed COCO auxiliary, frozen candidate thresholds. No LETrack lock or aircraft dynamics.'),indent=2))
    (output/'fixed_auxiliary.json').write_text(json.dumps(auxiliary_cache))


if __name__=='__main__':
    main()
