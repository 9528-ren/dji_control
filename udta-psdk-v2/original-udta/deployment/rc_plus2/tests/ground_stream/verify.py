"""Rebuild the exact ground-test source snapshots in a temporary directory and audit traces."""
import json
import subprocess
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
RC = HERE.parents[1]
OUT = RC.parents[1] / 'output'
RUN = OUT / 'ground_v3'


def sources():
    files = [
        (RC / 'android/FieldVision.java', 'SurfaceFieldVision.java'),
        (RC / 'msdk/src/main/java/org/udta/fieldvision/MsdkRuntime.java', 'SurfaceMsdkRuntime.java'),
        (OUT / 'flight_check_20261217/field_vision.py', 'burst.py.board'),
        (RC / 'board/mop_bridge.c', 'burst.c'),
    ]
    with tempfile.TemporaryDirectory() as temp:
        for source, snapshot in files:
            target = Path(temp) / source.name
            target.write_bytes(source.read_bytes())
            subprocess.run(['patch', '--batch', '--fuzz=0', str(target),
                            str(HERE / (source.name + '.patch'))], check=True)
            assert target.read_bytes() == (RUN / snapshot).read_bytes()
            if source.suffix == '.py':
                compile(target.read_text(), str(target), 'exec')


def audit(name):
    rows = list(map(json.loads, (RUN / (name + '.jsonl')).read_text().splitlines()))
    assert not any(r['event'] in ('flight_command', 'visual_follow_authorized', 'uav_flight_requested') for r in rows)
    probes = [r['detail'] for r in rows if r['event'] == 'window_probe']
    assert len(probes) == 384 and len({r['board_id'] for r in probes}) == 1
    board = {tuple(row[:3]) for row in map(json.loads, (RUN / 'all.board').read_text().splitlines())
             if row[4] == probes[0]['board_id']}
    prev = guard_prev = -1
    for i, r in enumerate(probes):
        phase, position = divmod(i, 96)
        assert r['status'] == 200 and r['phase'] == phase
        assert r['window'] == (12 if phase in (1, 2) else 1)
        assert r['batch_index'] == position % r['window']
        assert r['ticket'] == 2_000_000_000 + phase * 1000 + position
        assert r['seq'] > prev and r['guard']['seq'] >= guard_prev
        prev, guard_prev = r['seq'], r['guard']['seq']
        for kind, data in [('coco_lane', r), ('frame', r['guard'])]:
            assert (kind, data['seq'], data['decoded_at_monotonic_ns']) in board
    print(name, len(probes), 'ordered responses matched to both board lanes')


if __name__ == '__main__':
    sources()
    for run in ['burst1', 'burst2', 'surface']:
        audit(run)
