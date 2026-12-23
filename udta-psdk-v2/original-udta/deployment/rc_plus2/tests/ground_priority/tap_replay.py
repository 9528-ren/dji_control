import json,subprocess,time
def adb(*a):return subprocess.check_output(['adb','shell',*map(str,a)]).decode()
assert 'versionName=0.24.6-msdk-a20-capture' in adb('dumpsys','package','org.udta.fieldvision')
assert 'org.udta.fieldvision/.FieldVision' in adb('dumpsys activity activities|grep mResumed')
name=adb('run-as org.udta.fieldvision ls -1 files/sessions|grep jsonl$|sort|tail -1').strip()
for _ in range(160):
 rows=list(map(json.loads,adb('run-as','org.udta.fieldvision','tail','-n','32','files/sessions/'+name).splitlines()))
 hits=[r for r in rows if r['event']=='ground_person_draw' and rows[-1]['elapsed_ns']-r['elapsed_ns']<120000000]
 hits=[r for r in hits if any(z['event']=='frame' and z['detail']['seq']==r['detail']['seq'] and 120<=z['detail']['replay_index']<=135 for z in rows) and 550<r['detail']['x']<890]
 if hits:
  d=hits[-1]['detail']
  print(d)
  assert 0<d['x']<1920 and 200<d['y']<1100
  adb('input','tap',round(d['x']),round(d['y']))
  break
 time.sleep(.12)
else: raise SystemExit('未找到指定录像帧的人框')
