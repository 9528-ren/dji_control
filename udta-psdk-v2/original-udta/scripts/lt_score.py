"""Run upstream replay and compare one top-ranked box per annotated frame."""
import csv,json,subprocess,sys
from pathlib import Path
from statistics import median

out=Path('output/yolo_lt_compare')
tmp=Path('tmp/ltbench')
model=Path('third_party/YOLO_LT/inference_cpp/model/GDUT_UAV.onnx')
names=['wide','zoom','Clip_24','Clip_44']
def replay(name,rows):
    x,y,r,b=map(round,rows[0]['truth'][0])
    for mode in ['seed','auto','detect']:
        seq=rows if mode!='detect' else [r for r in rows if r['truth'] is not None]
        index=tmp/f'{name}_{mode}.txt'
        index.write_text(''.join(r['file']+'\n' for r in seq))
        with (tmp/f'{name}_{mode}.log').open('w') as f:
            subprocess.run([tmp/'replay',model,index,out/f'{name}_{mode}.txt',mode,*map(str,[x,y,r-x,b-y])],stdout=f,stderr=subprocess.STDOUT,check=True)
        print(name,mode,flush=True)

def iou(a,b):
    if not a or not b:return 0.
    inter=max(0,min(a[2],b[2])-max(a[0],b[0]))*max(0,min(a[3],b[3])-max(a[1],b[1]))
    return inter/((a[2]-a[0])*(a[3]-a[1])+(b[2]-b[0])*(b[3]-b[1])-inter)

def score(name,rows):
    data={}
    modes=['seed'] if name=='native' else ['seed','auto','detect']
    for key in modes+['glad_'+k for k in modes]:
        mode=key.removeprefix('glad_')
        folder=out/'glad' if key.startswith('glad_') else out
        seq=rows[1:] if mode!='detect' else [r for r in rows if r['truth'] is not None]
        lines=(folder/f'{name}_{mode}.txt').read_text().splitlines()
        assert len(lines)==len(seq),(name,mode,len(lines),len(seq))
        data[key]={}
        for j,(line,row) in enumerate(zip(lines,seq),1):
            n,stage,*values=line.split()
            assert int(n)==j
            x,y,u,v=map(int,values[:4])
            data[key][row['frame']]=[x,y,u,v] if u>x and v>y else None
    data['ours']={p['frame']:p['box'] for p in map(json.loads,(out/f'{name}_ours.jsonl').open()) if p['stage']!='proposal'}
    for mode in (() if name=='native' else ('verified','raw')):
        data[mode]={p['frame']:(p[mode][0][:4] if p[mode] else None) for p in map(json.loads,(out/f'{name}_detect.jsonl').open())}
    assert data['ours'].keys()==data['seed'].keys()
    if name!='native':assert data['verified'].keys()==data['detect'].keys()
    stats={}
    with (out/f'{name}_paired.csv').open('w') as f:
        writer=csv.writer(f)
        writer.writerow(['frame','gt',*[k+s for k in data for s in ('_box','_iou')]])
        for row in rows:
            i=row['frame'];gt=row['truth']
            line=[i,json.dumps(gt)]
            for k,v in data.items():
                box=v.get(i)
                val=iou(box,gt[0]) if gt and i in v else None
                line.extend([json.dumps(box),val])
            writer.writerow(line)
    for k,v in data.items():
        pos=[r for r in rows if r['truth'] and r['frame'] in v]
        neg=[r for r in rows if r['truth']==[] and r['frame'] in v]
        hits=[r['frame'] for r in pos if iou(v[r['frame']],r['truth'][0])>=.5]
        stats[k]=dict(hits=len(hits),positive=len(pos),wrong=sum(bool(v[r['frame']]) for r in pos)-len(hits),
                      empty_fp=sum(bool(v[r['frame']]) for r in neg),empty=len(neg),
                      mean_iou=round(sum(iou(v[r['frame']],r['truth'][0]) for r in pos)/len(pos),4),
                      reentry=sum(1050<=i<=1260 for i in hits) if name=='zoom' else None)
    print(name,stats,flush=True)
    return stats

if __name__=='__main__':
    summary={}
    for name in names:
        rows=json.loads((out/f'{name}.json').read_text())
        if 'run' in sys.argv:replay(name,rows)
        if 'score' in sys.argv:summary[name]=score(name,rows)
    if 'score' in sys.argv and (out/'native.json').exists():
        summary['native']=score('native',json.loads((out/'native.json').read_text()))
    if summary:(out/'summary.json').write_text(json.dumps(summary,indent=2))
