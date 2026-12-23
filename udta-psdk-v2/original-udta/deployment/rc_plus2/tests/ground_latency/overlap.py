"""Count time shared with an observation read, without assuming SDK internal locks."""
from stages import root
import sys,json,statistics as st
def overlap(name):
    data=list(map(json.loads,(root/(name+'.jsonl')).open()))
    events=lambda kind:[r['detail'] for r in data if r['event']==kind]
    read=[(d['read_at_ns'],d['ground_rx_ns']) for d in events('frame')]
    rows=[]
    for c,p in zip([d for d in events('command_stage') if d['op']==3 and not d['failure']],events('clear_parts'),strict=True):
        start=c['start']
        end=c['ready']+p['send_ms']*1e6
        spans=[(max(start,t),min(end,u)) for t,u in read if t<end and u>start]
        ms=sum(u-t for t,u in spans)/1e6
        rows.append((ms,(end-start)/1e6,(c['returned']-start)/1e6))
    print(name,'overlap / until write end / until read end',[[round(x) for x in row] for row in rows])
    print('mean',*[round(st.mean(x),2) for x in zip(*rows)])
if __name__=='__main__':
    for arg in sys.argv[1:] or ['A','B','C','D']:overlap(arg)
