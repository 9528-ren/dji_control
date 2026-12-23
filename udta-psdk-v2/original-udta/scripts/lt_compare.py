"""Offline paired replay. Run from UDTA root."""
import json, sys, time
from pathlib import Path
import cv2
from scripts.plan_a_replay import infer, GuardedUav, ExportedLETrack
from deployment.rc_plus2.board.guarded_uav import source_canvas

cv2.setNumThreads(1)
out=Path('output/yolo_lt_compare')
tmp=Path('tmp/ltbench')
data=Path('/media/stafff/data2/UDTA_validation')
models=Path('output/deployment/field_vision_models')

def prepare(name):
    if name=='wide':
        folder=data/'uav_follow_fix_20261210/board_input'
        rows=json.loads((folder/'regression.json').read_text())
        for r in rows:
            if not r['truth']: r['truth']=None
    elif name.startswith('Clip_'):
        folder=tmp/name
        folder.mkdir(exist_ok=True)
        lo,hi=(595,765) if name=='Clip_24' else (520,585)
        manifest=data.parent/'UDTA_training/tiny_uav_20261208/manifest.jsonl'
        rows=[]
        for r in map(json.loads,manifest.open()):
            if r.get('sequence_id')!=name or r['split']!='val' or not lo<=r['frame_index']<=hi:continue
            im,truth,area=source_canvas(cv2.imread(r['image']),r['boxes'])
            file=r['id']+'.png'
            assert len(truth)==1 and cv2.imwrite(str(folder/file),im)
            rows.append(dict(file=file,frame=r['frame_index'],truth=truth,time_s=r['timestamp_s'],content=area))
        rows.sort(key=lambda r:r['frame'])
        assert [r['frame'] for r in rows]==list(range(lo,hi+1,5))
    else:
        folder=tmp/'zoom' 
        labels={r['i']:([r['gt']] if r['gt'] else []) for r in json.load(open('output/audit_0245/review.json'))}
        rows=[]
        cap=cv2.VideoCapture(str(data/'field_incident_0244/camera-001.h264'))
        for i,line in enumerate(open('output/field_incident_0244/video_frames.jsonl')):
            if i>1830:break
            assert cap.grab()
            if i%5:continue
            image,_,area=source_canvas(cap.retrieve()[1],[])
            file=f'{i}.png'
            assert cv2.imwrite(str(folder/file),image,[cv2.IMWRITE_PNG_COMPRESSION,1])
            rows.append(dict(file=file,frame=i,truth=labels.get(i),time_s=json.loads(line)['time_ms']/1000,content=area))
        assert len(rows)==367
    for r in rows:r['file']=str(folder/r['file'])
    (out/f'{name}.json').write_text(json.dumps(rows))
    (tmp/f'{name}.txt').write_text(''.join(r['file']+'\n' for r in rows))

def baseline(name,detect=True):
    rows=json.loads((out/f'{name}.json').read_text())
    g=GuardedUav(Path('output/vision_0247/manifest.json'),False)
    runtime=ExportedLETrack(models/'letrack_cold.onnx',models/'letrack_warm.onnx',False)
    seed=list(map(round,rows[0]['truth'][0]))
    class Start:
        first=True
        def detect(self,*a):
            if self.first:
                self.first=False
                return [seed+[1.]],{}
            return g.detect(*a)
        def verify_candidates(self,*a):return [],{}
        def detect_selected(self,*a):return g.detect_selected(*a)
    inputs=[{k:r[k] for k in ('frame','time_s','content','file')} for r in rows]
    with (out/f'{name}_ours.jsonl').open('w') as f:
        for p in infer(inputs,Path('.'),Start(),runtime,0):
            print(json.dumps(p),file=f,flush=True)
    if not detect:return
    with (out/f'{name}_detect.jsonl').open('w') as f:
        for r in rows:
            if r['truth'] is None:continue
            im=cv2.imread(r['file'])
            b,_=g.detect(im,r['content'])
            v,_=g.verify_candidates(im,r['content'],b)
            print(json.dumps(dict(frame=r['frame'],raw=b,verified=v)),file=f,flush=True)
if __name__=='__main__':
    for name in (('Clip_24','Clip_44') if 'public' in sys.argv else ('wide','zoom')):
        if 'prepare' in sys.argv:prepare(name)
        if 'baseline' in sys.argv:baseline(name)
