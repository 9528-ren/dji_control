"""Offline audit of V12 control contention and paired lock continuity."""
from pathlib import Path
import sys,statistics as st
from collections import defaultdict,Counter
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'ground_latency'))
from report import check,read,quant
import overlap
root=Path(__file__).resolve().parents[4]/'output/ground_v12'
overlap.root=root
def verify(name):
    b=root/name
    check(b)
    overlap.overlap(name)
    e=defaultdict(list)
    for r in read(b.with_suffix('.jsonl')):
        e[r['event']].append((r['elapsed_ns'],r.get('detail')))
    frames=e['frame']
    assert not e['select_error'] and not e['identity_rejected']
    errors=[(t,d) for t,d in e['link_error'] if t>frames[0][0]]
    print('errors',errors)
    locks=[f for _,f in frames if f.get('track_id')]
    print('paced',quant(f['paced_ms'] for f in locks), 'yield',Counter(f['where'] for _,f in e['observation_yield']))
    print('age by state',Counter(f['state'] for f in locks))
    for t,y in e['observation_yield']:
        event=next((op for op in ['select','clear'] if any(a<=t<=b for (a,_),(b,_) in zip(e[op+'_request'],e[op+'_reply'],strict=True))),None)
        nxt=next(d for v,d in frames if v>t)
        print('yield resume',event,y['where'],y['ticket'],nxt['ticket'],nxt['selection_epoch'])
    assert all(f['ground_age_ms']>=0 for _,f in frames)
    assert all(a['seq']<b['seq'] and a['selection_epoch']<=b['selection_epoch'] for (_,a),(_,b) in zip(frames,frames[1:]))
    cuts=[s.split() for s in b.with_suffix('.trace').read_text().splitlines() if s.startswith('drop_locked')]
    if name not in ('J','L'):
        assert not cuts and not errors
        return
    print('cuts',cuts,'waits',e['identity_wait'],'resumes',e['identity_resumed'])
    byseq={d['seq']:d for _,d in frames}
    rendered={d['seq'] for _,d in e['frame_render']}
    reconnect=[]
    assert [int(x[1]) for x in cuts]==[1,3,6]
    for cut in cuts:
        key=int(cut[2])
        before=max((v,f) for v,f in frames if f['ticket']<key)
        after=next((v,f) for v,f in frames if f['ticket']>=key)
        reconnect.append(after[1]['ground_rx_ns'])
        assert before[1]['ground_rx_ns']<after[1]['ground_rx_ns']
        transitions=[d for t,d in e['msdk_state'] if before[0]<t<after[0] and d['state'].startswith('mop_connected')]
        assert transitions
        waits=[(t,d) for t,d in e['identity_wait'] if before[0]<=t<after[0]+300e6]
        if waits:
            t,wait=waits[0]
            u,resume=next((v,f) for v,f in e['identity_resumed'] if v>=t)
            previous=byseq[wait['seq']]
            rec=byseq[resume['seq']]
            assert t<=u and u<next(v for v,_ in e['clear_request'] if v>before[0])
        else:
            assert name=='J' and int(cut[1])==6
            previous,rec=before[1],after[1]
            t=u=None
        if name=='L':assert previous['observation_link']<rec['observation_link']
        first_render=next(v for v,d in e['frame_render'] if d['seq']==rec['seq'])
        assert first_render>before[0] and 'locked' in previous
        assert 'locked' in rec and rec['seq'] in rendered and rec['state']=='tracking'
        assert all(previous[k]==after[1][k]==rec[k] for k in ('board_id','selection_epoch','track_id','seed_seq','seed_item'))
        assert previous['selection_epoch']==2*int(cut[1])-1
        assert previous['seq']<rec['seq'] and previous['decoded_at_monotonic_ns']<rec['decoded_at_monotonic_ns']
        rows=[r for r in read(b.with_suffix('.board')) if r['event']=='frame' and previous['seq']<=r['seq']<=rec['seq']]
        assert rows and all(r.get('track_id')==previous['track_id'] for r in rows)
        print('lock',cut[1],'gap',round((after[0]-before[0])/1e6,2),'wait_to_resume',round((u-t)/1e6,2) if t else 'NOT GUARDED',
              'first',after[1]['state'],'board samples',len(rows),'views',[(f['seq'],f['replay_index'],f.get('locked',{}).get('box')) for f in (previous,rec)])
    ages={d['seq']:d['age_ms'] for _,d in e['frame_consumed']}
    windows=defaultdict(list)
    for f in locks:
        if f['seq'] in ages:
            recent=any(0<=f['ground_rx_ns']-t<2e9 for t in reconnect)
            windows['first_2s' if recent else 'outside'].append(ages[f['seq']])
    for label,values in windows.items():
        print('reconnect_age',name,label,len(values),quant(values),'over300',sum(x>300 for x in values))
    assert len(e['identity_resumed'])==len(e['identity_wait'])==(3 if name=='L' else 2)
    assert all(d['message']=='MOP 通道已断开' for t,d in errors)
if __name__=='__main__':
    for name in sys.argv[1:] or ['I','J','K','L']:verify(name)
