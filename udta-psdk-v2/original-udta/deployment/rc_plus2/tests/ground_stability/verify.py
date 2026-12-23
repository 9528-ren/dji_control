"""Recreate and verify the tested capture-only code and the continuous session."""
from pathlib import Path
import sys, tempfile, statistics
from collections import Counter
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here.parent))
from ground_reconnect import verify as v7
from report8 import analyse,read,quant
from ground_lock.verify import apply
root=v7.root.parent/'ground_v8'

def sources():
    v7.sources()
    with tempfile.TemporaryDirectory() as tmp:
        for f in ['FieldVision.java','MsdkRuntime.java','field_vision.py','burst.c']:
            target=Path(tmp)/f
            target.write_bytes((v7.root/f).read_bytes())
            if f!='burst.c':
                apply(target,here/(f+'.patch'))
            assert target.read_bytes()==(root/f).read_bytes()
            if f.endswith('.py'):compile(target.read_text(),f,'exec')

def summary():
    rows=[];events=Counter()
    for r in read(root/'soak.jsonl'):
        events[r['event']]+=1
        if r['event']=='frame':rows.append(r['detail'])
    assert not events['clear_error'] and events['select_request']==events['select_reply']+events['select_error']
    assert events['clear_request']==events['select_request']==events['clear_reply']
    assert 'NRestarts=0' in (root/'soak.state').read_text()
    assert rows[-1]['ground_rx_ns']-rows[0]['ground_rx_ns']>=1800*10**9
    print('stale UI events',events['ground_stale'],'timeouts',events['ground_expired'])
    locked=[x for x in rows if x.get('track_id')]
    print('ingress clock age diagnostic',quant(d['ingress_age_ms'] for d in locked if 'ingress_age_ms' in d))
    print('read >200 ms',sum(d['ground_rx_ns']-d['read_at_ns']>200e6 for d in locked))
    for key in ['send_ms','header_ms']:
        print(key,quant(r['detail'][key] for r in read(root/'soak.jsonl') if r['event']=='clear_parts' and not r['detail']['retry']))
    health=[r for r in read(root/'soak.board') if r['event']=='health6']
    print('temp max',max(r['temp'] for r in health),'RSS MiB',round(max(r['rss'] for r in health)/2**20,1))
    print('guard Hz',round(len(set(x['guard_seq'] for x in rows if 'guard_seq' in x))*1e9/(rows[-1]['ground_rx_ns']-rows[0]['ground_rx_ns']),2))
    print('poses',Counter(r.get('scale',0) for r in read(root/'soak.board') if r['event'] in ('pose6','missing_pose')))
    print('ticket wraps',sum(x['ticket']>y['ticket'] for x,y in zip(rows,rows[1:])))
    print('wire bytes',quant(r['wire_bytes'] for r in locked))

if __name__=='__main__':
    sources()
    if '--sources' not in sys.argv:
        analyse(root/'soak',True)
        v7.root=root
        v7.details(root,'soak')
        summary()
