"""Run historical frame geometry through the app's Java box and threshold predicate."""
from collections import defaultdict
import json, os, subprocess, sys
from pathlib import Path
from statistics import median

events=[json.loads(line) for line in Path(sys.argv[1]).open()]
# Older UI logs lack board_id. Match only unique same-sequence receipts within 1 s.
consumed=defaultdict(list)
for r in events:
    if r['event']=='frame_consumed':
        consumed[r['detail']['seq']].append((r['elapsed_ns'],r['detail']))
ages={}
frames=[]
for event in events:
    if event['event']!='frame': continue
    f=event['detail']
    target=f.get('locked') or {}
    kind=target.get('kind')
    if kind not in ('person','uav') or f.get('state')!='tracking': continue
    if kind=='uav' and not target.get('flight_qualified'): continue
    zoom=f.get('rc_zoom_ratio')
    if (f.get('rc_lens'),zoom) not in [('WIDE_CAMERA',1),('ZOOM_CAMERA',3)]: continue
    row=[kind,zoom,*target['box'],*f['source_size'],*f['content_box']]
    matches=[d['age_ms'] for t,d in consumed[f['seq']]
             if abs(t-event['elapsed_ns'])<=1_000_000_000 and d.get('board_id',f['board_id'])==f['board_id']]
    if len(matches)==1: ages[f['board_id'],f['seq']]=matches[0]
    frames.append((f,' '.join(map(str,row))))
jdk=Path(os.environ.get('JAVA_HOME',Path.home()/'Android/jdk17'))
classes=Path(os.environ.get('UDTA_FOLLOW_TEST_DIR','output/center_stop/test'))/'classes'
out=subprocess.run([jdk/'bin/java','-cp',classes,'org.udta.fieldvision.ImageFollowTest','replay'],
                   input=''.join(s+'\n' for _,s in frames),text=True,stdout=subprocess.PIPE,check=True)
tracks=defaultdict(list)
for (f,_),result in zip(frames,out.stdout.splitlines(),strict=True):
    limit,size,hit=result.split()
    age=ages.get((f['board_id'],f['seq']))
    key=(f['locked']['kind'],f['rc_zoom_ratio'],f['track_id'][:7],limit)
    tracks[key].append((float(size)*100,f['seq'],hit=='true',age is not None and 0<=age<=450))
print('kind zoom track limit_percent count min median max fresh_count first_fresh_hit_seq')
for key,values in tracks.items():
    sizes=[v[0] for v in values]
    print(*key,len(values),*(round(x,2) for x in (min(sizes),median(sizes),max(sizes))),
          sum(v[3] for v in values),next((v[1] for v in values if v[2] and v[3]),'-'))
