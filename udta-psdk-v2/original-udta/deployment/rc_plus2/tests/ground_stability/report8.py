"""Offline paired MOP analysis. All durations are ms unless specified."""
import json,sys,math,statistics as st
from collections import Counter,defaultdict
from pathlib import Path
root=Path(__file__).resolve().parents[4]/"output"/"ground_v6"
def quant(x):
    v=sorted(x)
    return [round(v[math.ceil(f*len(v))-1],2) for f in [.5,.95,.99,1]] if v else []
def read(path):
    with open(path) as fd:
        for line in fd:
            yield json.loads(line)
def analyse(base,complete=False):
    e=defaultdict(list)
    for r in read(base.with_suffix('.jsonl')):
        if r['event'] in ('frame','frame_consumed','frame_render','link_error','flight_command','uav_flight_requested','visual_follow_authorized') or r['event'].startswith(('clear_','select_')):
            e[r['event']].append((r['elapsed_ns'],r.get('detail')))
    assert not any(e[k] for k in ('flight_command','uav_flight_requested','visual_follow_authorized'))
    ui={d['seq']:d['age_ms'] for _,d in e['frame_consumed']}
    drawn={d['seq']:t for t,d in e['frame_render']}
    fs=[d for _,d in e['frame']]
    f0=fs[0]
    errors=[d for t,d in e['link_error'] if t>e['frame'][0][0]]
    print(base.name,'seconds',round((fs[-1]['ground_rx_ns']-f0['ground_rx_ns'])*1e-9,2),'frames',len(fs),'post-start errors',len(errors))
    assert all(d['board_id']==f0['board_id'] for d in fs)
    assert all(y['seq']>x['seq'] and y['selection_epoch']>=x['selection_epoch'] for x,y in zip(fs,fs[1:]))
    assert all('locked' not in d for d in fs if d['state']!='tracking')
    selections=[i['seq'] for i in read(base.with_suffix('.board')) if i['event']=='selection_request']
    assert selections==[x['seq'] for _,x in e['select_request']]
    print('select response failures',len(e['select_error']))
    for t,_ in e['select_error']:
        j=max(i for i,(s,_) in enumerate(e['select_request']) if s<t)
        d=next(d for u,d in e['frame'] if u>t and d.get('track_id'))
        assert d['selection_epoch']==j*2+1
        print('lost select response, confirmed in observation',selections[j],d['seq'],d['selection_epoch'])
    failures=e['clear_error']
    print('failed clear attempts',len(failures))
    for t,detail in failures:
        earlier=max(s for s,_ in e['clear_request'] if s<t)
        next_select=next((u for u,_ in e['select_request'] if u>t),math.inf)
        retry=next((u for u,_ in e['clear_request'] if t<u<next_select),None)
        idle=next((u for u,d in e['frame'] if t<u<(retry or next_select) and d['state']=='idle'),None)
        print('failure type, elapsed ms, wait to manual retry s',detail,round((t-earlier)/1e6),round((retry-t)/1e9,2) if retry else None)
        if idle:print('idle observed after failure ms',round((idle-t)/1e6))
        if complete:assert retry is not None or idle is not None
    b=list(read(base.with_suffix('.board')))
    assert all(i['board_session']==f0['board_id'] for i in b)
    start_board=next(i['time_ns'] for i in b if i['event']=='frame' and i['seq']==f0['seq'])
    b=[i for i in b if i['time_ns']>=start_board or i['event']=='guard_frame']
    for kind in ('','guard_'):
        idx={(r['seq'],r['decoded_at_monotonic_ns']) for r in b if r['event']==kind+'frame'}
        pairs=[(d[kind+'seq'],d['guard_decoded_ns' if kind else 'decoded_at_monotonic_ns']) for d in fs if kind+'seq' in d]
        assert all(p in idx for p in pairs)
        print(kind+'matched',len(pairs),'unique',len(set(pairs)))
    health=[r for r in b if r['event']=='health6']
    print('samples',len(health),'temp',quant(r['temp'] for r in health),'rss MiB first, last, max',*[round(x/2**20,1) for x in (health[0]['rss'],health[-1]['rss'],max(r['rss'] for r in health))])
    tf=[]
    ops=defaultdict(list)
    for l in base.with_suffix('.trace').read_text().splitlines():
        if not l.startswith('trace6 '):continue
        _,op,ticket,start,sent,end,size,status=l.split()
        item=(int(ticket),float(start),float(sent),float(end),int(size),int(status))
        if item[2]<f0['served_ns']/1e6-.5:continue
        ops[int(op)].append(item)
        if op=='5': tf.append(item)
    # Tickets wrap every ~9900 samples. Use monotonic serve timestamps too.
    it=iter(tf)
    tx={}
    for d in fs:
        stamp=d['served_ns']/1e6
        a=next((i for i in it if i[0]==d['ticket'] and i[1]-.5<=stamp<=i[2]+.5),None)
        assert a and a[-1]==200,(d['ticket'],stamp)
        tx[d['seq']]=a
    print('wrapped tickets',sum(y[0]<x[0] for x,y in zip(tf,tf[1:])))
    g=[d for d in fs if d.get('track_id')]
    gaps=[(d['ground_rx_ns']-c['ground_rx_ns'])/1e6 for c,d in zip(g,g[1:]) if c['track_id']==d['track_id']]
    print('locked',len(g),'rate',round(1000/st.mean(gaps),2),'gap',quant(gaps),'>300',sum(x>300 for x in gaps))
    for key in ['compute_ms','source_age_ms','ground_age_ms']:
        print(key,quant(d[key] for d in g))
    def ages(rows):
        v=[ui[d['seq']] for d in rows if d['seq'] in ui]
        return len(v),quant(v),round(st.pstdev(v),2),sum(x>300 for x in v),sum(x>=400 for x in v)
    def send(d):
        a=tx[d['seq']]
        return a[3]-a[2]
    print('UI n,quantiles,sd,>300,>=400',ages(g))
    print('confirmed',ages([d for d in g if d['state']=='tracking' and 'locked' in d]))
    print('send',quant(map(send,g)),'read',quant((d['ground_rx_ns']-d['read_at_ns'])/1e6 for d in g))
    late=[d for d in g if ui.get(d['seq'],0)>300]
    print('late batch indexes',Counter(d['batch_index'] for d in late),'late send',quant(map(send,late)),'late source',quant(d['source_age_ms'] for d in late))
    for op,code,state in [('select',2,'tracking'),('clear',3,'idle')]:
        ack=[];feedback=[];before=[];rx=[]
        completed=sorted(e[op+'_reply']+e[op+'_error'])
        failed_at={t for t,_ in e[op+'_error']}
        j=-1
        for (s,_),(t,response) in zip(e[op+'_request'],completed,strict=True):
            if t in failed_at:continue
            j+=1
            assert response['http']==200 and t>s
            a=ops[code][j]
            assert a[-1]==200
            ack.append((t-s)/1e6)
            prev=next(d for u,d in reversed(e['frame']) if u<s)
            # Approximate decomposition using the same conservative offset as frame age.
            offset=prev['ground_rx_ns']/1e6-prev['decoded_at_monotonic_ns']/1e6-prev['ground_age_ms']+5
            before.append(a[1]+offset-s/1e6)
            rx.append(t/1e6-offset-a[2])
            first=next(d for u,d in e['frame'] if u>=t and d['state']==state and d['seq'] in drawn)
            feedback.append((drawn[first['seq']]-s)/1e6)
            if op=='clear':
                end=next((u for u,_ in e['select_request'] if u>s),math.inf)
                assert not any(d.get('track_id') and t<=drawn.get(d['seq'],-1)<end for d in fs)
        print(op,len(ack),'mean',round(st.mean(ack),2),'ack',quant(ack),'draw',quant(feedback),'approx request/reply',quant(before),quant(rx))
    counters=Counter(d['retry'] for t,d in e['clear_parts'])
    if counters:
        print('retry flags',counters)
        for retried in counters:
            print('retried',retried,'latency ms',[round((t-u)/1e6) for (u,_),(t,_),(_,part) in zip(e['clear_request'],e['clear_reply'],e['clear_parts'],strict=True) if part['retry']==retried])
    clear=[i for i in b if i['event']=='clear_request']
    done=[i for i in b if i['event']=='selection_applied' and i['action']=='clear']
    print('clear attempts, successful wire replies, board executions',len(e['clear_request']),len(e['clear_reply']),len(done))
    assert len(done)==len(clear)
    assert len(e['clear_reply'])==len(ops[3]) and len(e['select_reply'])==len(ops[2])
    for i,applied in enumerate(done):
        possible=[d for d in fs if d['seq']>applied['seq']]
        assert possible and possible[0]['state']=='idle'
    print('late send >100',sum(send(d)>100 for d in late),'late source >100',sum(d['source_age_ms']>100 for d in late))
    timed=[r['rss']/2**20 for r in health]
    print('last vs minute 5 RSS MiB',round(timed[-1]-timed[30],2) if len(timed)>30 else None)
    print('board clear',quant((d['time_ns']-c['time_ns'])/1e6 for c,d in zip(clear,done,strict=True)))
    tracks=defaultdict(list)
    for d in g:tracks[d['track_id']].append(d)
    views={i['track_id'] for i in b if i['event']=='pose6'}
    inputs={d['seq']:d['replay_index'] for d in fs}
    by=defaultdict(list)
    for (tid,group),(_,req) in zip(tracks.items(),e['select_request'],strict=True):
        idx=inputs[req['seq']]
        key=('late' if idx>200 else 'early',tid in views)
        by[key].extend(group)
    late_groups=[rows for (group,used),rows in by.items() if group=='late']
    print('late totals',sum(map(len,late_groups)),sum(d['state']=='tracking' and 'locked' in d for rows in late_groups for d in rows))
    for key,rows in by.items():
        recover=[]; off=[]; wrap=None
        for x,y in zip(rows,rows[1:]):
            if x['track_id']!=y['track_id']:wrap=None;continue
            if y['replay_index']<x['replay_index']: wrap=y['decoded_at_monotonic_ns']
            elif x['state']=='tracking' and y['state']!='tracking':off.append(y['replay_index'])
            if wrap and y['state']=='tracking':
                recover.append((y['decoded_at_monotonic_ns']-wrap)/1e9)
                wrap=None
        print(key,'sessions',len({d['track_id'] for d in rows}),len(rows),'confirmed',sum(d['state']=='tracking' for d in rows),'completed loops',len(recover),'recovery seconds',quant(recover),'other losses',len(off))
    if complete:
        assert not errors and len(clear)==len(tracks)
        assert len(e['clear_request'])==len(e['clear_reply'])+len(failures)
        print('clean response record:',not failures and not e['select_error'])
        assert fs[-1]['ground_rx_ns']-f0['ground_rx_ns']>=1800e9 and fs[-1]['state']=='idle'
if __name__=='__main__':
    for name in sys.argv[1:]:analyse(root/name,name=='soak')
