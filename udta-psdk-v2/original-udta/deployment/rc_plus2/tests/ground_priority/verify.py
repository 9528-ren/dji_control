"""Reconstruct the capture-only trial in a temporary directory, then check paired logs."""
import sys, tempfile, json, math, statistics
from pathlib import Path
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here.parent))
from ground_lock.verify import reconstruct, apply, OUT
run=OUT/'ground_v5'

def sources():
    with tempfile.TemporaryDirectory() as tmp:
        folder=Path(tmp)
        reconstruct(folder)
        for name, tested in [('mop_bridge.c','burst.c'),('field_vision.py','field_vision.py'),
                             ('MsdkRuntime.java','six/MsdkRuntime.java'),('FieldVision.java','FieldVision.java')]:
            target=folder/name
            if name!='FieldVision.java':
                apply(target,here/(name+'.patch'))
            assert target.read_bytes()==(run/tested).read_bytes()
        target=folder/'MsdkRuntime.java'
        apply(target,here/'twelve.patch')
        assert target.read_bytes()==(run/target.name).read_bytes()
        compile((folder/'field_vision.py').read_text(),'field_vision.py','exec')

def stats(xs):
    x=sorted(xs)
    return [round(y,2) for y in (x[math.ceil(len(x)*.5)-1],x[math.ceil(len(x)*.95)-1],max(x),statistics.pstdev(x))]

def check(folder,name):
    r=list(map(json.loads,(folder/(name+'.jsonl')).open()))
    b=list(map(json.loads,(folder/(name+'.board')).open()))
    def events(k):
        return [(i['elapsed_ns'],i['detail']) for i in r if i['event']==k]
    assert not any(events(k) for k in ['flight_command','uav_flight_requested','visual_follow_authorized','select_error','clear_error'])
    if name=='all':
        first=next(t for t,_ in events('select_request') if t>list(map(json.loads,(folder/'twelve.jsonl').open()))[-1]['elapsed_ns'])
        r=[i for i in r if i['elapsed_ns']>=first-800000000]
    frames=[d for _,d in events('frame')]
    assert all(x['seq']<y['seq'] for x,y in zip(frames,frames[1:]))
    for kind in ('','guard_'):
        index={(i['board_session'],i['seq'],i['decoded_at_monotonic_ns']) for i in b if i['event']==kind+'frame'}
        for d in frames:
            if kind and 'guard_seq' not in d: continue
            assert (d['board_id'],d[kind+'seq'],d['guard_decoded_ns' if kind else 'decoded_at_monotonic_ns']) in index
    ui={d['seq']:d['age_ms'] for _,d in events('frame_consumed')}
    drawn={d['seq']:t for t,d in events('frame_render')}
    locked=[d for d in frames if d.get('track_id')]
    gaps=[(y['ground_rx_ns']-x['ground_rx_ns'])/1e6 for x,y in zip(locked,locked[1:]) if x['track_id']==y['track_id']]
    assert not any('locked' in d for d in locked if d['state']=='unconfirmed')
    print(name,len(frames),len(locked),sum(d['state']=='tracking' and 'locked' in d for d in locked),
          'Hz',round(1000/statistics.mean(gaps),2),'gaps',stats(gaps))
    for key in ('compute_ms','source_age_ms','ground_age_ms'):
        print(key,stats(d[key] for d in locked))
    ages=[ui[d['seq']] for d in locked if d['seq'] in ui]
    worst=max((d for d in locked if d['seq'] in ui),key=lambda d:ui[d['seq']])
    print('over300/350',sum(x>300 for x in ages),sum(x>350 for x in ages),len(ages),
          'worst batch index/source/receive',worst['batch_index'],worst['source_age_ms'],worst['ground_age_ms'])
    print('ui',stats(ui[d['seq']] for d in locked if d['seq'] in ui),'drawn',sum(d['seq'] in drawn for d in locked))
    confirmed=[d for d in locked if d['state']=='tracking' and 'locked' in d]
    print('confirmed compute/ui',stats(d['compute_ms'] for d in confirmed),stats(ui[d['seq']] for d in confirmed if d['seq'] in ui))
    print('click frames',[next((d['replay_index'] for d in frames if d['seq']==req['seq']),None) for t,req in events('select_request')])
    print('guard Hz',round(len(set(d['guard_seq'] for d in locked if 'guard_seq' in d))*1000/sum(gaps),2))
    for op,state in [('select','tracking'),('clear','idle')]:
        times=[]
        for (start,_),(ack,reply) in zip(events(op+'_request'),events(op+'_reply'),strict=True):
            assert reply['http']==200 and ack>start
            first=next(d for t,d in events('frame') if t>=ack and d['state']==state and d['seq'] in drawn)
            times.append((round((ack-start)/1e6),round((drawn[first['seq']]-start)/1e6)))
            if op=='clear':
                end=next((t for t,_ in events('select_request') if t>start),math.inf)
                assert all(not d.get('track_id') for d in frames if ack<=drawn.get(d['seq'],-1)<end)
        print(op,times)
    if folder==run:
        assert all(x['selection_epoch']<=y['selection_epoch'] for x,y in zip(frames,frames[1:]))
        assert frames[-1]['selection_epoch']-frames[0]['selection_epoch']==len(events('select_reply'))+len(events('clear_reply'))
    segment=[i for i in b if frames[0]['seq']<=i.get('seq',-1)<=frames[-1]['seq'] and i['event']=='selection_applied' and i['action']=='clear']
    print('board clear', [round((a['time_ns']-max(i['time_ns'] for i in b if i['event']=='clear_request' and i['time_ns']<=a['time_ns']))/1e6) for a in segment])
    assert len(segment)==len(events('clear_reply'))

if __name__=='__main__':
    sources()
    check(OUT/'ground_v4','six')
    check(run,'run')
    check(run,'twelve')
    check(run,'all')
