"""Audit actual channel faults against the last available board/receiver data."""
from pathlib import Path
import json,sys
from rc_summary import stats,read,root
from verify import sources
from collections import Counter

def check():
    sources()
    stats('mid')
    b=list(read(root/'early.board'))
    trace=(root/'early.trace').read_text().splitlines()
    commands=[int(l.split()[1]) for l in trace if l.startswith('drop_')]
    assert len(set(commands))==len(commands)==2
    accepted=[i['request'] for i in b if i['event']=='clear_accepted']
    assert accepted[:2]==commands and len(accepted)==len(set(accepted))
    assert [r['request'] for r in b if r['event']=='clear_duplicate']==commands[1:]
    assert [int(l.split()[2]) for l in trace if l.startswith('trace6 3 ')][:2]==commands
    clears=[r for r in b if r['event']=='selection_applied' and r['action']=='clear']
    assert len(clears)==len(accepted)
    assert not any(i['event']=='clear_rejected' for i in b)
    r=[i for i in read(root/'mid.jsonl') if i['event']=='frame']
    assert {i['detail']['board_id'] for i in r}=={i['board_session'] for i in b}
    print('early paired fault IDs',commands,'board clear count',len(clears))
    print('partial pose scales',Counter(i['scale'] for i in b if i['event']=='pose6'))
    end=r[-1]['detail']
    print('last seq, source ms, read ms, age ms',end['seq'],end['source_age_ms'],(end['ground_rx_ns']-end['read_at_ns'])/1e6,end['ground_age_ms'])
    print('partial session only, full stability not established')
if __name__=='__main__':check()
