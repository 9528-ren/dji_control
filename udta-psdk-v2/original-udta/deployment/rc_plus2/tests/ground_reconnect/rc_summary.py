"""Receiver-only metrics. Keep incomplete sessions and failures visible."""
from pathlib import Path
import statistics as st,sys
from collections import defaultdict,Counter
sys.path.insert(0,str(Path(__file__).resolve().parent.parent/'ground_soak'))
from report import quant,read
root=Path(__file__).resolve().parents[4]/'output'/'ground_v7'
def stats(name):
    e=defaultdict(list)
    for r in read(root/(name+'.jsonl')):
        if r['event'] in ('frame','frame_render','frame_consumed','link_error','clear_request','clear_error','clear_reply','clear_parts','select_request','select_reply','select_error','flight_command','visual_follow_authorized','uav_flight_requested'):
            e[r['event']].append((r['elapsed_ns'],r.get('detail')))
    assert not (e['flight_command'] or e['visual_follow_authorized'] or e['uav_flight_requested'])
    frames={d['seq']:d for _,d in e['frame']}
    ds=list(frames.values())
    assert len(ds)==len(e['frame']) and all(y['seq']>x['seq'] for x,y in zip(ds,ds[1:]))
    assert len({d['board_id'] for d in ds})==1
    ui={d['seq']:d['age_ms'] for _,d in e['frame_consumed']}
    render={d['seq']:t for t,d in e['frame_render']}
    locked=[d for d in ds if d.get('track_id')]
    gaps=[(d['ground_rx_ns']-p['ground_rx_ns'])/1e6 for p,d in zip(locked,locked[1:]) if p['track_id']==d['track_id']]
    print(name,'frames',len(ds),'elapsed s',round((ds[-1]['ground_rx_ns']-ds[0]['ground_rx_ns'])/1e9,2),'locked',len(locked),'Hz',round(1000/st.mean(gaps),2),'gaps',quant(gaps))
    ages=[ui[d['seq']] for d in locked if d['seq'] in ui]
    print('age',len(ages),quant(ages),'sd',round(st.pstdev(ages),2),'over300',sum(x>300 for x in ages),'over400',sum(x>=400 for x in ages))
    print('compute',quant(d['compute_ms'] for d in locked),'source',quant(d['source_age_ms'] for d in locked),'wire',quant(d['wire_bytes'] for d in locked))
    print('link_errors',[(int((t-e['frame'][0][0])/1e9),v) for t,v in e['link_error'] if t>e['frame'][0][0]][:5])
    print('select',len(e['select_request']),'clear',len(e['clear_request']),'clear failures',len(e['clear_error']))
    for flag in [False,True]:
        ack=[]; idle=[]
        for (t,reply),(_,parts) in zip(e['clear_reply'],e['clear_parts'],strict=True):
            if parts['retry']!=flag:continue
            assert reply['http']==200
            start=max(i for i,_ in e['clear_request'] if i<t)
            ack.append((t-start)/1e6)
            stop=next((i for i,_ in e['select_request'] if i>t),float('inf'))
            first=next(d for i,d in e['frame'] if t<i<stop and d['state']=='idle' and d['seq'] in render)
            idle.append((render[first['seq']]-start)/1e6)
            assert not any(t<=render.get(d['seq'],-1)<stop for d in locked)
        if ack:print('retry',flag,len(ack),'mean',round(st.mean(ack),2),quant(ack),'idle draw',quant(idle))
    tracks=defaultdict(list)
    for d in locked:tracks[d['track_id']].append(d)
    late=[];recover=[]
    for (_,req),group in zip(e['select_request'],tracks.values()):
        if frames[req['seq']]['replay_index']<200:continue
        late.extend(group)
        start=None
        for p,d in zip(group,group[1:]):
            if d['replay_index']<p['replay_index']:start=d['decoded_at_monotonic_ns']
            if start and d['state']=='tracking':
                recover.append((d['decoded_at_monotonic_ns']-start)/1e9)
                start=None
    print('late sessions',len(set(d['track_id'] for d in late)),'confirmed',sum('locked' in d for d in late),len(late),'recovery',len(recover),quant(recover))
if __name__=='__main__':
    for name in sys.argv[1:]:stats(name)
