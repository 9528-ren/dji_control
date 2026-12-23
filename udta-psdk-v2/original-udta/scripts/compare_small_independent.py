"""Evaluate the frozen choices on the independent FRED clips without tuning."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import cv2
from scripts.compare_small_eval import WORK, DATA, Detector, infer, summarize


def main(name,backend):
    frozen=json.loads((WORK/'frozen_selection.json').read_text())
    choice=next(c for c in frozen['choices'] if c['name']==name)
    sequences=defaultdict(list)
    for row in map(json.loads,(DATA/'prepared/test_manifest.jsonl').read_text().splitlines()):
        sequences[row['sequence_id']].append(row)
    rows=[]
    for sequence,items in sorted(sequences.items()):
        items.sort(key=lambda r:r['frame_index'])
        selected=set(round(tick*30/12) for tick in range(int((len(items)-1)/30*12)+1))
        rows.extend(r for index,r in enumerate(items) if index in selected)
    assert len(rows)==1152
    metrics={};records={}
    for mode in dict.fromkeys(('full640',choice['mode'])):
        detector=Detector(backend,Path(choice['weights']),960 if mode=='full960' else 640)
        predictions=[]
        for index,row in enumerate(rows):
            image=cv2.imread(row['image'])
            boxes,passes=infer(detector,image,mode)
            predictions.append(dict(id=row['id'],sequence=row['sequence_id'],truth=row['boxes'],
                                    predictions=boxes,width=image.shape[1],height=image.shape[0],passes=passes))
            if index%200==0:print(name,mode,index,len(rows),flush=True)
        records[mode]=predictions
        del detector
    metrics['fixed_full640_at025']=summarize(records['full640'],.25)
    metrics['frozen_public_choice']=summarize(records[choice['mode']],choice['threshold'],choice['mode'])
    metrics['outdoor_frozen_choice']=summarize([r for r in records[choice['mode']] if r['sequence']!='187'],choice['threshold'],choice['mode'])
    metrics['indoor_stress_only']=summarize([r for r in records[choice['mode']] if r['sequence']=='187'],choice['threshold'],choice['mode'])
    scene_tags=json.loads((DATA/'prepared/fred_scene_tags.json').read_text())['sequences']
    by_sequence={sequence:dict(scene=scene_tags[sequence],metrics=summarize(
        [r for r in records[choice['mode']] if r['sequence']==sequence],choice['threshold'],choice['mode'])) for sequence in sequences}
    output=WORK/'independent'/name
    output.mkdir(parents=True,exist_ok=False)
    (output/'summary.json').write_text(json.dumps(dict(name=name,choice=choice,metrics=metrics,
        sequences=list(sequences),by_sequence=by_sequence,duration_s=96,annotation='Author RGB boxes, dark/occluded annotations may be uncertain; absence is not manually verified negative.',
        scope='Detection only. Frozen on internal validation, no FRED threshold tuning.'),indent=2))
    (output/'frames.json').write_text(json.dumps(records))


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--name',required=True);parser.add_argument('--backend',required=True)
    args=parser.parse_args();main(args.name,args.backend)
