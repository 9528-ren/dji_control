"""Evaluate the predeclared tiled alternative at an internal-validation threshold."""
from pathlib import Path
import json
from scripts.field_p2_prepare import ROOT,WORK
from scripts.field_p2_evaluate import run
from scripts.compare_small_eval import summarize
import torch

def main():
    torch.set_num_threads(4)
    allc=json.loads((WORK/'frozen.json').read_text())['candidates']
    candidates=[c for c in allc if c['mode']=='tiles640_border' and c['metrics']['precision']>=.9 and c['metrics']['recall']>=.9]
    choice=max(candidates,key=lambda c:c['metrics']['small_f2'])
    (WORK/'tiled_frozen.json').write_text(json.dumps(choice,indent=2))
    root=ROOT/'output/field_review_20261208_r2'
    raw=json.loads((root/'exports/field_test_20261208_120306/manifest.json').read_text())
    field=[dict(id=r['id'],image=str(root/r['image']),boxes=r['review']['boxes'],source=r['source_id']) for r in raw]
    frames=run(Path(choice['weights']),640,choice['mode'],field,'field_tiled.jsonl')
    (WORK/'tiled_field.json').write_text(json.dumps(summarize(frames,choice['threshold'],choice['mode']),indent=2))
    print('TILED_FIELD_COMPLETE',flush=True)

if __name__=='__main__':main()
