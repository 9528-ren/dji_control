"""Check lost select acknowledgments without resending a selection."""
from verify import root,here,apply,read,sources
from pathlib import Path
import tempfile
from collections import defaultdict
sources()
c=root/'confirm'
with tempfile.TemporaryDirectory() as tmp:
    for f in ['FieldVision.java','MsdkRuntime.java','burst.c','field_vision.py']:
        p=Path(tmp)/f
        p.write_bytes((root/f).read_bytes())
        if f!='MsdkRuntime.java':apply(p,here/('confirm-'+f+'.patch'))
        assert p.read_bytes()==(c/f).read_bytes()
events=defaultdict(list)
for r in read(c/'test.jsonl'):
    events[r['event']].append(r.get('detail'))
board=list(read(c/'test.board'))
select=[i['seq'] for i in board if i['event']=='selection_request']
drop=[int(s.split()[1]) for s in (c/'test.trace').read_text().splitlines() if s.startswith('drop_select_ack ')]
observed=[i['seq'] for i in events['select_observed']]
assert select==[i['seq'] for i in events['select_request']] and len(select)==4
assert drop==select[:2] and observed[:2]==drop
assert len(observed)==len(events['select_error'])
assert len(events['select_reply'])+len(observed)==4
assert len(events['clear_reply'])==sum(i['event']=='clear_request' for i in board)==4
assert not events['clear_error'] and not events['flight_command']
for i,seq in enumerate(select):
    seed=next(f for f in events['frame'] if f['seq']==seq)
    matched=[f for f in events['frame'] if f.get('seed_seq')==seq and f.get('track_id')]
    assert matched and all(f['selection_epoch']==i*2+1 and f['board_id']==seed['board_id'] and f['seed_item']==events['select_request'][i]['id'] for f in matched)
print('selected',select,'dropped',drop,'confirmed via observation',observed,'clear replies',len(events['clear_reply']))
