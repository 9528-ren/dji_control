"""Reconcile observation and command traces. Preserve legacy age for comparisons."""
import sys
from stages import root,stages
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'ground_stability'))
from report8 import analyse,read,quant
from collections import Counter,defaultdict,deque

def check(base):
    events=defaultdict(list)
    for r in read(base.with_suffix('.jsonl')):
        events[r['event']].append((r['elapsed_ns'],r.get('detail')))
    fs=[d for _,d in events['frame']]
    assert 180e9<fs[-1]['ground_rx_ns']-fs[0]['ground_rx_ns']<300e9
    assert fs[-1]['state']=='idle' and not events['clear_error']
    assert 'NRestarts=0' in base.with_suffix('.state').read_text()
    requested=[x['seq'] for _,x in events['select_request']]
    accepted=[r['seq'] for r in read(base.with_suffix('.board')) if r['event']=='selection_request']
    print('all requested / board accepted / rc error',len(requested),len(accepted),len(events['select_error']))
    if requested==accepted:
        analyse(base)
    else:
        # report8 expects every request to have reached the board. Validate a failed
        # terminal send separately. Keep every frame and audit the raw run below.
        import tempfile,json
        assert requested[:-1]==accepted and len(requested)>1
        start=events['select_request'][-1][0]
        end=events['select_error'][-1][0]
        assert end>start and all('track_id' not in f for t,f in events['frame'] if t>start)
        assert any(d['id']==requested[-1] and 'CLOSED' in d['failure'] for t,d in events['command_stage'] if start<t<end)
        print('terminal send failed before board application',requested[-1],'paired subset follows')
        with tempfile.TemporaryDirectory() as tmp:
            subset=Path(tmp)/base.name
            for ext in ('.board','.trace'):subset.with_suffix(ext).symlink_to(base.with_suffix(ext))
            with subset.with_suffix('.jsonl').open('w') as out:
                for row in read(base.with_suffix('.jsonl')):
                    if row['elapsed_ns'] in (start,end) and row['event'] in ('select_request','select_error'):continue
                    print(json.dumps(row),file=out)
            analyse(subset)
    stages(base)
    trace=base.with_suffix('.trace').read_text().splitlines()
    print('continued idle receives',sum(s.startswith('idle10 ') for s in trace))
    controls=[int(s.split()[2]) for s in trace if s.startswith('trace6 3 ')]
    assert controls==[d['id'] for _,d in events['command_stage'] if d['op']==3 and not d['failure']]
    approved=[r['request'] for r in read(base.with_suffix('.board')) if r['event']=='clear_accepted']
    assert approved==controls and len(set(approved))==len(approved)==len(events['clear_reply'])
    calls=[l.split() for l in trace if l.startswith('trace6 3 ')]
    print('clear board local POST',quant(float(a[4])-float(a[3]) for a in calls))
    print('clear board send',quant(float(a[5])-float(a[4]) for a in calls))
    timeouts=[s for s in trace if s.startswith('peer10 ') and s.split()[1]!='0' and s.split()[4:] == ['e1','0','0']]
    if base.name!='A':
        assert timeouts and len(timeouts)==sum(s.startswith('idle10 ') for s in trace)
    age={d['seq']:d['age_ms'] for _,d in events['frame_consumed']}
    tx={int(a[2]):float(a[5])-float(a[4]) for a in map(str.split,trace) if a[:2]==['trace6','5']}
    waits=deque()
    data=defaultdict(list)
    periods=[(t,u) for (t,_),(u,_) in zip(events['clear_request'],events['clear_reply'],strict=True)]
    periods+=[(t,u) for (t,_),(u,_) in zip(events['select_request'],sorted(events['select_reply']+events['select_error']),strict=True)]
    for f in fs:
        now=f['ground_rx_ns']
        if not f['batch_index']:
            waits.append((now,f['ground_request_ns']-f['ingress_ns']))
        while waits and now-waits[0][0]>5e9:waits.popleft()
        key=f['seq']
        delay=tx[f['ticket']]
        data['send_all'].append(delay)
        transition=any(t-200e6<=now<=u+500e6 for t,u in periods)
        data['transition' if transition else 'steady'].append(delay)
        if not f.get('track_id') or key not in age:continue
        data['legacy'].append(age[key])
        if age[key]>300:
            data['slow_send'].append(delay)
            data['slow_source'].append(f['source_age_ms'])
            data['slow_ui_queue'].append(age[key]-f['ground_age_ms'])
        if 'ingress_age_ms' in f:
            data['ingress_ui'].append(age[key]-f['ground_age_ms']+f['ingress_age_ms'])
        if waits:
            # Offline estimate only, with 5 ms margin. No gating or control use.
            offset=max(x for _,x in waits)
            estimate=(now-offset-f['decoded_at_monotonic_ns'])/1e6+5
            assert estimate>=f['source_age_ms']-.02
            data['rolling_ui'].append(age[key]-f['ground_age_ms']+estimate)
    for k,v in data.items():
        print(k,len(v),quant(v),'over150',sum(x>150 for x in v),'over300',sum(x>300 for x in v))

if __name__=='__main__':
    for name in sys.argv[1:] or ['A','B','C','D']:check(root/name)
