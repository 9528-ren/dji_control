"""Score the frozen ready-trained detector on untouched FRED sequences."""
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import torch
from ultralytics import YOLO
from scripts.validate_ready_detector import ROOT, WORK, WEIGHT, records
from scripts.compare_small_eval import summarize

def main():
    policy=json.loads((WORK/'frozen.json').read_text())
    choice=policy['selected']
    assert choice is not None
    groups=defaultdict(list)
    manifest=ROOT/'output/small_hardneg_20261208_r2/prepared/test_manifest.jsonl'
    for row in map(json.loads,manifest.read_text().splitlines()):
        groups[row['sequence_id']].append(row)
    rows=[]
    for items in groups.values():
        items.sort(key=lambda r:r['frame_index'])
        indices=set(round(t*30/12) for t in range(int((len(items)-1)/30*12)+1))
        rows.extend(row for i,row in enumerate(items) if i in indices)
    assert len(rows)==1152
    torch.set_num_threads(4)
    model=YOLO(str(WEIGHT))
    data=records(model,rows,choice['mode'],WORK/'independent.jsonl')
    seq={row['id']:row['sequence_id'] for row in rows}
    outdoor=[r for r in data if seq[r['id']]!='187']
    indoor=[r for r in data if seq[r['id']]=='187']
    result=dict(choice=dict(mode=choice['mode'],threshold=choice['threshold']),
                manifest_sha256=hashlib.sha256(manifest.read_bytes()).hexdigest(),
                outdoor=summarize(outdoor,choice['threshold']),
                indoor_stress=summarize(indoor,choice['threshold']),
                outdoor_duration_s=84,scope='Author labels. No threshold or model selection on these clips.',
                upstream_train_overlap='No FRED listed by publisher. Full source-level overlap audit unavailable.')
    (WORK/'independent.json').write_text(json.dumps(result,indent=2))
    print(json.dumps(result['outdoor']),flush=True)

if __name__=='__main__':
    main()
