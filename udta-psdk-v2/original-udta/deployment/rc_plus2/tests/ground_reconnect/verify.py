"""Rebuild v7, cross-match MOP and board records, and check actual disconnect recovery."""
import json, sys, tempfile, statistics
from collections import Counter, defaultdict
from pathlib import Path
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here.parent/'ground_soak'))
sys.path.insert(0,str(here.parent))
from ground_soak.verify import validate as previous
from report import read,analyse,quant,root as prior
from ground_lock.verify import apply
root=prior.parent/'ground_v7'

def sources():
    previous()
    with tempfile.TemporaryDirectory() as tmp:
        for f in ['FieldVision.java','MsdkRuntime.java','field_vision.py','burst.c']:
            target=Path(tmp)/f
            target.write_bytes(((prior/'retry' if f.endswith('.java') else prior)/f).read_bytes())
            patch=here/(f+'.patch')
            if patch.stat().st_size:apply(target,patch)
            assert target.read_bytes()==(root/f).read_bytes()
            if f.endswith('.py'):compile(target.read_text(),f,'exec')

def details(folder,name):
    base=folder/name
    e=defaultdict(list)
    for r in read(base.with_suffix('.jsonl')):
        k=r['event']
        if k in ('frame','frame_consumed','clear_reply','clear_parts','clear_request','select_request','frame_render'):
            e[k].append((r['elapsed_ns'],r.get('detail')))
    frames={d['seq']:d for t,d in e['frame']}
    ui={d['seq']:d['age_ms'] for t,d in e['frame_consumed']}
    draws={d['seq']:t for t,d in e['frame_render']}
    b=defaultdict(list)
    for r in read(base.with_suffix('.board')):
        if r['event'] not in ('frame','guard_frame'):b[r['event']].append(r)
    trace=base.with_suffix('.trace').read_text().splitlines()
    drops=[(l.split()[0],int(l.split()[1])) for l in trace if l.startswith('drop_')]
    if folder==root:
        accept=[r['request'] for r in b['clear_accepted']]
        returned=[int(l.split()[2]) for l in trace if l.startswith('trace6 3 ')]
        print('faults',drops,'accepted',len(accept),'returned',len(returned))
        assert len(accept)==len(set(accept))==len(b['clear_request'])
        assert returned==accept and not b['clear_rejected']
        assert drops==[('drop_before_clear',accept[0]),('drop_after_clear',accept[1])]
        assert [r['request'] for r in b['clear_duplicate']]==[accept[1]]
        assert [r['epoch'] for r in b['clear_accepted']]==list(range(1,2*len(accept),2))
        regular=[]; normal_draw=[]
        for idx,((start,_),(finish,resp),(_,parts)) in enumerate(zip(e['clear_request'],e['clear_reply'],e['clear_parts'],strict=True)):
            assert resp['http']==200
            assert start<=accept[idx]<=finish
            idle=next(d for t,d in e['frame'] if t>=finish and d['state']=='idle' and d['seq'] in draws)
            assert idle['selection_epoch']==2*(idx+1)
            if idx<2:assert parts['retry']
            if not parts['retry']:
                regular.append((finish-start)/1e6)
                normal_draw.append((draws[idle['seq']]-start)/1e6)
        if regular:
            print('no retry',len(regular),round(statistics.mean(regular),2),quant(regular),'idle draw',quant(normal_draw))
            for key in ['send_ms','header_ms','body_ms']:
                print(key,quant(d[key] for _,d in e['clear_parts'] if not d['retry']))
    locked=[d for d in frames.values() if d.get('track_id')]
    print('wire bytes',quant(d.get('wire_bytes',d['mop_metadata_bytes']) for d in locked))
    print('windows',Counter(d['ground_width'] for d in locked))
    poses={r['track_id']:r.get('scale',.5) for r in b['pose6']}
    tracks=defaultdict(list)
    for d in locked:tracks[d['track_id']].append(d)
    groups=defaultdict(list)
    for (track,rows),(_,seed) in zip(tracks.items(),e['select_request'],strict=True):
        ref=frames[seed['seq']]['replay_index']
        if ref<200:continue
        groups[poses.get(track,0)].append(rows)
    for scale,sessions in groups.items():
        recover=[]
        for rows in sessions:
            wrap=None
            for a,d in zip(rows,rows[1:]):
                if d['replay_index']<a['replay_index']:wrap=d['decoded_at_monotonic_ns']
                if wrap and d['state']=='tracking':
                    recover.append((d['decoded_at_monotonic_ns']-wrap)/1e9)
                    wrap=None
        print('late scale',scale,len(sessions),'cycles',len(recover),quant(recover))
    for edge in (True,False):
        ages=[ui[d['seq']] for d in locked if d['seq'] in ui and (d['batch_index']<2)==edge]
        print('first two',edge,len(ages),quant(ages),sum(x>300 for x in ages))

if __name__=='__main__':
    sources()
    name=sys.argv[1] if len(sys.argv)>1 else 'soak'
    if name=='soak':details(prior,'soak')
    analyse(root/name,name=='soak')
    details(root,name)
