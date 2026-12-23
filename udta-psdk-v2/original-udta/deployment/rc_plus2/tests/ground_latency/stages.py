"""Time intervals in the local clock domain only. Include all failover attempts."""
from pathlib import Path
import json,statistics as st,sys
from collections import Counter,defaultdict
root=Path(__file__).resolve().parents[4]/'output/ground_v10'
def stages(base):
    events=[r for r in map(json.loads,base.with_suffix('.jsonl').open()) if r['event'].startswith(('command_stage','clear_','select_'))]
    data=defaultdict(list)
    for i,r in enumerate(events):
        if r['event']!='clear_request':continue
        end=next((n for n in range(i+1,len(events)) if events[n]['event'] in ('clear_error','clear_reply')),None)
        if end is None:continue
        assert events[end]['event']=='clear_reply'
        last=events[end]['elapsed_ns']
        attempts=[a['detail'] for a in events[i:end] if a['event']=='command_stage' and a['detail']['op']==3]
        p=next(a['detail'] for a in events[i:end] if a['event']=='clear_parts')
        d=attempts[-1]
        assert not d['failure'] and all(a['id']==d['id'] for a in attempts)
        assert len(attempts)==1+int(p['retry'])
        seq=[r['elapsed_ns'],p['posted'],p['dequeued'],p['invoking'],attempts[0]['start'],d['start'],d['found'],d['checked'],d['connectedAt'] or d['checked'],d['ready'],d['returned'],p['returned'],last]
        assert seq==sorted(seq)
        ms=[(b-a)/1e6 for a,b in zip(seq,seq[1:])]
        ms[9:10]=[p['send_ms'],p['header_ms'],p['body_ms'],ms[9]-p['send_ms']-p['header_ms']-p['body_ms']]
        total=(last-seq[0])/1e6
        assert abs(sum(ms)-total)<.01
        print('clear',d['prior'],len(attempts),'total',round(total,2),'connect',round(ms[7],2),'ready',round(ms[8],2),'io',round(sum(ms[9:12]),2))
        for key,x in zip('request_log queue setup monitor failed_attempt lookup state connect ready send header body parse audit parts_log total'.split(),ms+[total],strict=True):
            data[key].append(x)
    print('mean / max', {k:(round(st.mean(v),2),round(max(v),2)) for k,v in data.items()})
    print('states',Counter((a['detail']['op'],a['detail']['prior'],a['detail']['failure']) for a in events if a['event']=='command_stage'))
    if base.with_suffix('.trace').exists():
        closes=defaultdict(list)
        for row in base.with_suffix('.trace').read_text().splitlines():
            if not row.startswith('peer10 '):continue
            _,ch,t,u,code,size,used=row.split()
            if ch!='0' and (code!='0' or size=='0'):closes[code].append(round(float(u)-float(t),1))
        print('receive errors (code: count, min, max)',{c:(len(v),min(v),max(v)) for c,v in closes.items()})
if __name__=='__main__':
    for name in sys.argv[1:]:stages(root/name)
