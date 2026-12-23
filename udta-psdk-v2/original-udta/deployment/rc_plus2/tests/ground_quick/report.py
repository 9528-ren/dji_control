"""Check paired replay / native ground runs with the same clock and ticket semantics as v8."""
from pathlib import Path
import statistics as st
import sys
from collections import defaultdict, Counter

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'ground_stability'))
from report8 import analyse, quant, read

root = Path(__file__).resolve().parents[4] / 'output' / 'ground_v9'


def report(name):
    base = root / name
    events = defaultdict(list)
    for r in read(base.with_suffix('.jsonl')):
        events[r['event']].append((r['elapsed_ns'], r.get('detail')))
    fs = [d for _, d in events['frame']]
    seconds = (fs[-1]['ground_rx_ns'] - fs[0]['ground_rx_ns']) / 1e9
    assert 180 <= seconds <= 300, seconds
    assert not any(events[k] for k in ('flight_command','uav_flight_requested','visual_follow_authorized'))
    assert 'NRestarts=0' in base.with_suffix('.state').read_text()
    assert 'ActiveState=active' in base.with_suffix('.state').read_text()
    assert all(b['seq'] > a['seq'] for a,b in zip(fs,fs[1:]))
    if name != 'live':
        analyse(base)
        assert len(events['clear_reply']) == len(events['clear_request']) > 0
        assert fs[-1]['state'] == 'idle'
        residual = []
        for (start,_),(end,_),(_,d) in zip(events['clear_request'],events['clear_reply'],events['clear_parts'],strict=True):
            residual.append((end-start)/1e6 - sum(d[k] for k in ('send_ms','header_ms','body_ms')))
        print('outside write and read', quant(residual), 'mean',round(st.mean(residual),2))
        fs = [f for f in fs if f.get('track_id')]
    else:
        assert not events['select_request'] and not events['clear_request']
        assert all(f['mode']=='live' and f['preview_transport']=='native' and 'replay_index' not in f for f in fs)
        rows = list(read(base.with_suffix('.board')))
        idx = {(r['board_session'],r['seq'],r['decoded_at_monotonic_ns']) for r in rows if r['event']=='frame'}
        assert all((d['board_id'],d['seq'],d['decoded_at_monotonic_ns']) in idx for d in fs)
        print('live seconds, matched, Hz',round(seconds,2),len(fs),round((len(fs)-1)/seconds,2))
        print('geometry',Counter(d['rc_geometry_match'] for d in fs),'lens',Counter(d['rc_lens'] for d in fs))
        print('post-start errors',sum(t>events['frame'][0][0] for t,_ in events['link_error']))
        raw = [d for _,d in events['stream_input']]
        print('input fps mean',round(st.mean(d['fps'] for d in raw),2),'input max gaps',quant(d['gap'] for d in raw))
        present = set()
        for p in (root/'present').glob('*.txt'):
            for row in p.read_text().splitlines():
                cols = row.split()
                if len(cols)==3 and 0 < int(cols[1]) < 2**63-1:
                    present.add(int(cols[1]))
        times = sorted(present)
        gaps = [(b-a)/1e6 for a,b in zip(times,times[1:])]
        print('present coverage seconds',round((times[-1]-times[0])/1e9,2))
        print('present count, fps, gap, >100',len(times),round(1000/st.mean(gaps),2),quant(gaps),sum(g>100 for g in gaps))
        ui = [d['age_ms'] for _,d in events['frame_consumed']]
        print('consumed, age, >300, >=400',len(ui),quant(ui),sum(a>300 for a in ui),sum(a>=400 for a in ui))
        print('ui queue',quant(d['ui_queue_ms'] for _,d in events['frame_consumed']))
        print('metadata gaps',quant((b['ground_rx_ns']-a['ground_rx_ns'])/1e6 for a,b in zip(fs,fs[1:])))
        print('stream sizes',Counter(tuple(d.get('native_video_size',[])) for d in fs))
        print('rx age',quant(f['ground_age_ms'] for f in fs))
    print('ingress age',quant(f['ingress_age_ms'] for f in fs if 'ingress_age_ms' in f))
    print('batch width',Counter(f['ground_width'] for f in fs))


if __name__=='__main__':
    for key in sys.argv[1:] or ('A','B','C','live'):
        report(key)
