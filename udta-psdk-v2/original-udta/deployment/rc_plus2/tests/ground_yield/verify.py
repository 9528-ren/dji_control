"""Audit V11 traces using the same paired-frame metrics as C."""
import sys, statistics as st
from collections import Counter,defaultdict
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'ground_latency'))
from report import check,read,quant
import overlap
root=Path(__file__).resolve().parents[4]/'output/ground_v11'
overlap.root=root

def verify(name):
    base=root/name
    check(base)
    overlap.overlap(name)
    events=defaultdict(list)
    for row in read(base.with_suffix('.jsonl')):
        events[row['event']].append((row['elapsed_ns'],row.get('detail')))
    board=list(read(base.with_suffix('.board')))
    trace=base.with_suffix('.trace').read_text().splitlines()
    drops=[s.split() for s in trace if s.startswith('drop_')]
    sends=[(int(s[2]),float(s[3])) for s in map(str.split,trace) if s[:2]==['trace6','5']]
    frames=events['frame']
    errors=[(t,d) for t,d in events['link_error'] if t>frames[0][0]]
    ids=[x['request'] for x in board if x['event']=='clear_accepted']
    dup=[x['request'] for x in board if x['event']=='clear_duplicate']
    assert not events['select_error'] and not events['clear_error']
    commands=[d for _,d in events["command_stage"] if d["op"]==3]
    if name=='H':
        tests=events['boundary_test']
        assert len(tests)==len(events['clear_request'])==len(ids)
        assert len(set(d['ticket'] for _,d in tests))==len(ids)
        yielded={d['ticket'] for t,d in events['observation_yield'] if d['where']=='first_read'}
        assert all(d['ticket'] in yielded for _,d in tests)
        assert len(commands)==len(tests)
        for cmd,(_,part) in zip(commands,events['clear_parts'],strict=True):
            write_end=cmd['ready']+part['send_ms']*1e6
            assert not any(f['read_at_ns']<write_end and f['ground_rx_ns']>cmd['start'] for _,f in frames)
        print('boundary triggers',len(tests))
        for (t,d),(s,_),(u,_) in zip(tests,events['clear_request'],events['clear_reply'],strict=True):
            assert abs(t-s)<100e6 and d['board']==frames[0][1]['board_id']
            nxt=next(f for v,f in frames if v>u)
            assert nxt['selection_epoch']==d['epoch']+1 and nxt['state']=='idle'
            assert nxt['ticket']>=d['ticket'] and sum(x==d['ticket'] for x,_ in sends)==1
            print('clear boundary',d['ticket'],nxt['ticket'],round((u-s)/1e6,1))
    print('yield',Counter(d['where'] for _,d in events['observation_yield']))
    for t,d in events['observation_yield']:
        if d['where']=='first_read':
            assert d['width']==d['pending']>0
            assert sum(x==d['ticket'] for x,_ in sends)==1
        nxt=next(f for u,f in frames if u>t)
        assert nxt['ticket']>=d['ticket']
        active=next((op for op in ('clear','select') if any(a<=t<=b for (a,_),(b,_) in zip(events[op+'_request'],events[op+'_reply'],strict=True))),None)
        print('resume',active,d['where'],d['ticket'],nxt['ticket'],nxt['selection_epoch'])
    latencies=[(t-s)/1e6 for (s,_),(t,_) in zip(events['clear_request'],events['clear_reply'],strict=True)]
    attempts=defaultdict(list)
    for d in commands:attempts[d['id']].append(d)
    assert list(attempts)==ids
    if name=='F':
        assert [x[0] for x in drops]==['drop_before_clear','drop_after_clear','drop_observation']
        assert [int(x[1]) for x in drops[:2]]==ids[:2] and dup==ids[1:2]
        for key in ids[:2]:
            a,b=attempts[key]
            assert a['failure'] and not b['failure'] and a['port']!=b['port']
        ticket=int(drops[2][1])
        prev=max(t for t,f in frames if f['ticket']<ticket)
        post,first=next((t,f) for t,f in frames if f['ticket']>=ticket)
        assert first['state']=='idle' and any(t>post for t,_ in events['select_reply'])
        assert len(errors)==1 and prev<errors[0][0]<post
        restored=next(t for t,_ in events['link_restored'] if t>errors[0][0])
        print('error to restored ms',round((restored-errors[0][0])/1e6,2))
        print('recovery gap ms',round((post-prev)/1e6,2),'errors',errors,'duplicate',dup,'drops',drops)
        print('failover ms',latencies[:2])
        latencies=latencies[2:]
    else:assert not drops and not dup and not errors
    print('normal clear count mean quantiles',len(latencies),round(st.mean(latencies),2),quant(latencies))

if __name__=='__main__':
    for name in sys.argv[1:] or ['E','F','G','H']:verify(name)
