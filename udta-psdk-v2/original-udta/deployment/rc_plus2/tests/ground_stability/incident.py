"""Audit the interrupted ground_v7 session. Preserve incomplete file tails."""
from pathlib import Path
from collections import Counter
import json,hashlib,statistics
p=Path(__file__).resolve().parents[4]/'output'
root=p/'ground_v8/incident'
for line in (root/'boot-info').read_text().splitlines()[:2]:
    digest,name=line.split()
    raw=(root/name).read_bytes()
    assert hashlib.sha256(raw).hexdigest()==digest
    print(name,len(raw),'zero tail',len(raw)-len(raw.rstrip(b'\0')))
with next(root.glob('field*')).open('rb') as f:
    board=[json.loads(x) for x in f if x.endswith(b'}\n')]
with (p/'ground_v7/mid.jsonl').open() as f:
    rc=[r['detail'] for r in map(json.loads,f) if r['event']=='frame']
assert {i['board_session'] for i in board}=={i['board_id'] for i in rc}
idx={(d['seq'],d['decoded_at_monotonic_ns']) for d in board if d['event']=='frame'}
matched=[d for d in rc if (d['seq'],d['decoded_at_monotonic_ns']) in idx]
print('matched',len(matched),'receiver total',len(rc),'last sequence',max(idx)[0],rc[-1]['seq'],'unlogged seconds',(rc[-1]['decoded_at_monotonic_ns']-max(idx)[1])/1e9)
print('events',Counter(i['event'] for i in board))
health=[d for d in board if d['event']=='health6']
print('temp peak, last',max(d['temp'] for d in health),health[-1]['temp'],'final rss MiB',health[-1]['rss']/2**20)
print('poses',Counter(i['scale'] for i in board if i['event']=='pose6'))
print('last receiver read ms',(rc[-1]['ground_rx_ns']-rc[-1]['read_at_ns'])/1e6)
