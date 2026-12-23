"""Rebuild tested variants off device. Verify the UI and board records, not identity ground truth."""
import json
import subprocess
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
RC = HERE.parents[1]
OUT = RC.parents[1] / 'output'
RUN = OUT / 'ground_v4'


def apply(target, patch):
    subprocess.run(['patch','--batch','--fuzz=0',str(target),str(patch)],check=True)


def reconstruct(folder):
    for source in (RC/'android/FieldVision.java',
                   RC/'msdk/src/main/java/org/udta/fieldvision/MsdkRuntime.java',
                   RC/'board/mop_bridge.c', OUT/'flight_check_20261217/field_vision.py'):
        target = folder/source.name
        target.write_bytes(source.read_bytes())
        apply(target,HERE.parent/'ground_stream'/(source.name+'.patch'))
        if source.name=='mop_bridge.c':
            assert target.read_bytes()==(OUT/'ground_v3/burst.c').read_bytes()
            continue
        apply(target,HERE/(source.name+'.patch'))
        assert target.read_bytes()==(RUN/source.name).read_bytes()
        if source.suffix=='.py':
            compile(target.read_text(),target.name,'exec')
        if source.name in ('field_vision.py','FieldVision.java'):
            apply(target,HERE/('replay-board.patch' if source.suffix=='.py' else 'replay-rc.patch'))
            assert target.read_bytes()==(RUN/('replay6'+source.suffix)).read_bytes()


def check(name):
    rows=list(map(json.loads,(RUN/(name+'.jsonl')).read_text().splitlines()))
    def events(key):
        return [r['detail'] for r in rows if r['event']==key]
    assert not any(events(k) for k in ('visual_follow_authorized','flight_command','uav_flight_requested'))
    frames=events('frame')
    assert frames and all(a['seq']<b['seq'] for a,b in zip(frames,frames[1:]))
    if name!='live':
        assert len(events('select_reply'))==len(events('clear_reply'))==2
        assert all(d['http']==200 for d in events('select_reply')+events('clear_reply'))
        assert len({d['track_id'] for d in frames if d.get('track_id')})==2
        assert all(d['replay_index'] in range(360) and d['replay_index']%5 in (0,2) for d in frames)
    else:
        assert all('replay_index' not in d and d['preview_transport']=='native' for d in frames)
    assert all('locked' not in d for d in frames if d['state']=='unconfirmed')
    assert all(d.get('locked',{}).get('kind')=='person' for d in frames if d['state']=='tracking')
    print(name,len(frames),'frames verified')


if __name__=='__main__':
    with tempfile.TemporaryDirectory() as temp:
        reconstruct(Path(temp))
    for name in ['three','six','live']:
        check(name)
    subprocess.run(['python3',str(RUN/'summary.py')],check=True)
