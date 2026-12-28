"""Authenticated formation plans, read-only telemetry collection and 2-D SVGs."""
import html
import json
import math
from pathlib import Path
import re
import threading
import time
import urllib.parse
import uuid

from track_library import TrackError, integer, number, valid_name

ROOT = Path(__file__).parent / 'data' / 'formation-runs'
LOCK = threading.RLock()
ACTIVE = set()
TERMINAL = ('DONE', 'ERR', 'ABORT', 'RTKLOSS', 'LANDED')


def identity(value):
    if not re.fullmatch(r'fr_[0-9]{10,13}_[a-f0-9]{12}', value):
        raise TrackError('队形记录编号无效', 404)
    return value


def pose(raw):
    if not isinstance(raw, dict):
        raise TrackError('飞机位置格式无效')
    if not isinstance(raw.get('gimbal',{}),dict):raise TrackError('云台姿态格式无效')
    return dict(aircraft=integer(raw.get('aircraft'), '机号', 1, 4),
                lat=number(raw.get('lat'), '纬度', -85, 85),
                lon=number(raw.get('lon'), '经度', -180, 180),
                alt=number(raw.get('alt'), 'App高度', -1000, 12000),
                yaw=number(raw.get('yaw', 0), '航向', -360, 720),
                baseline_run_id=str(raw.get('baseline_run_id',''))[:80],gimbal_valid=all(k in raw.get('gimbal',{}) for k in ('pitch','roll','yaw')),
                gimbal={k: number(raw.get('gimbal', {}).get(k, 0), '云台角度', -180, 180)
                        for k in ('pitch', 'roll', 'yaw')})


def validate(body):
    if not isinstance(body, dict) or body.get('height_reference') != 'app_fused':
        raise TrackError('队形必须明确采用App上报的融合绝对高度')
    track=body.get('kind')=='track'
    if body.get('shape') not in (('单机航迹',) if track else ('前后队形','上下队形')):
        raise TrackError('队形无效')
    reference = pose(body.get('reference'))
    if not isinstance(body.get('participants'),list) or not isinstance(body.get('jobs'),list):raise TrackError('参与机或航迹列表无效')
    participants = [pose(p) for p in body.get('participants', [])]
    ids = [p['aircraft'] for p in participants]
    if not (len(ids)==1 if track else 2<=len(ids)<=4) or len(set(ids)) != len(ids) or reference['aircraft'] not in ids:
        raise TrackError('参与机号无效')
    jobs = []
    for raw in body.get('jobs', []):
        if not isinstance(raw,dict):raise TrackError('航迹格式无效')
        aircraft = integer(raw.get('aircraft'), '执行机', 1, 4)
        if aircraft not in ids or (not track and aircraft == reference['aircraft']) or aircraft in [j['aircraft'] for j in jobs]:
            raise TrackError('执行机重复或与参考机冲突')
        name = raw.get('name', '')
        if track:valid_name(name)
        if not track and (not isinstance(name, str) or not re.fullmatch(r'(?:fb|ud)_[a-z0-9]+_[1-4]', name) or len(name.encode()) > 24):
            raise TrackError('队形航迹名无效')
        points = raw.get('points')
        if not isinstance(points, list) or not (1 if track else 2) <= len(points) <= 200:
            raise TrackError('队形航点数量无效')
        checked = []
        for p in points:
            if not isinstance(p,dict):raise TrackError('航点格式无效')
            q = dict(lat=number(p.get('lat'), '航点纬度', -85, 85),
                     lon=number(p.get('lon'), '航点经度', -180, 180),
                     alt=number(p.get('alt'), '航点高度', -1000, 12000))
            if math.hypot(*project(reference, q)) > 3000:
                raise TrackError('航迹超出参考机附近3公里存档范围')
            for key,lo,hi in [('yaw',-360,720),('gyaw',-180,180),('groll',-45,45),('gp',-180,180)]:
                if p.get(key) is not None:q[key]=number(p[key],key,lo,hi)
            checked.append(q)
        jobs.append(dict(aircraft=aircraft, name=name, points=checked))
    if set(j['aircraft'] for j in jobs) != (set(ids) if track else set(ids)-{reference['aircraft']}):
        raise TrackError('队形执行机不完整')
    return dict(kind='track' if track else 'formation', shape=body['shape'], reference=reference,
                participants=participants, jobs=jobs, height_reference='app_fused',
                spacing=number(body.get('spacing'), '间距', 3, 100),
                speed=number(body.get('speed'), '速度', .3, 3), demo=body.get('demo') is True)


def project(origin, p):
    return ((p['lon']-origin['lon'])*math.pi/180*6371000*math.cos(origin['lat']*math.pi/180),
            (p['lat']-origin['lat'])*math.pi/180*6371000)


def image(data):
    ref = data['reference']; groups = {p['aircraft']: [] for p in data['participants']}
    for sample in data['samples']:
        if sample.get('valid'):
            groups[sample['aircraft']].append(sample)
    planned = {j['aircraft']: ([ref]+j['points'] if data.get('kind')=='track' else j['points']) for j in data['jobs']}
    planned.setdefault(ref['aircraft'], [ref])
    all_points = [p for route in planned.values() for p in route] + [p for route in groups.values() for p in route]
    xy = [project(ref, p) for p in all_points]
    xs = [p[0] for p in xy] + [-5, 5]; ys = [p[1] for p in xy] + [-5, 5]
    lo_x, hi_x = min(xs), max(xs); lo_y, hi_y = min(ys), max(ys)
    margin = max(3, .15*max(hi_x-lo_x, hi_y-lo_y)); lo_x -= margin; hi_x += margin; lo_y -= margin; hi_y += margin
    scale = min(950/(hi_x-lo_x), 460/(hi_y-lo_y))
    origin_x = 100+(950-(hi_x-lo_x)*scale)/2; origin_y = 115+(460-(hi_y-lo_y)*scale)/2
    transform = lambda p: (origin_x+(project(ref, p)[0]-lo_x)*scale, origin_y+(hi_y-project(ref, p)[1])*scale)
    colors = {1: '#1487c9', 2: '#159761', 3: '#cf8200', 4: '#9250be'}
    esc = lambda x: html.escape(str(x))
    labels={'planned':'已生成','uploaded':'航迹已保存','accepted':'执行中','unconfirmed':'执行状态待确认','completed':'完成（已核对）','failed':'异常','timeout':'采集超时','demo':'算法示例（未执行）'}
    result = ['<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="880" viewBox="0 0 1200 880">',
              '<rect width="1200" height="880" fill="#f8fafc"/>',
              '<style>text{font:15px sans-serif;fill:#1d2939}.small{font-size:12px}</style>',
              '<text x="30" y="30">'+esc(data['created_at']+' '+data['shape']+' · '+labels.get(data['status'],data['status']))+'</text>',
              '<text x="30" y="56">参考 '+str(ref['aircraft'])+'号机 · 机头 '+str(round(ref['yaw'], 2))+'° · App绝对高度 '+str(ref['alt'])+'m</text>',
              '<text x="30" y="80">虚线：计划；实线：实际采样。空白或断线表示缺少有效数据，不推算轨迹。</text>',
              '<text class="small" x="30" y="102">参考位置 '+str(ref['lat'])+', '+str(ref['lon'])+'；云台俯仰 '+(str(ref['gimbal']['pitch'])+'°、偏航 '+str(ref['gimbal']['yaw'])+'°、横滚 '+str(ref['gimbal']['roll'])+'°' if ref.get('gimbal_valid',True) else '未上报')+'</text>',
              '<text x="1030" y="110">北 N ↑</text><text x="1030" y="565">东 E →</text>']
    for aircraft, route in planned.items():
        line = ' '.join('%.2f,%.2f' % transform(p) for p in route)
        result.append('<polyline points="'+line+'" fill="none" stroke="'+colors[aircraft]+'" stroke-width="2" stroke-dasharray="7 4"/>')
        for index, p in enumerate(route):
            x, y = transform(p)
            result.append('<circle cx="%.2f" cy="%.2f" r="4" fill="%s"/><text class="small" x="%.2f" y="%.2f">%s-%s %.2fm</text>' % (x,y,colors[aircraft],x+5,y-5-12*(index%3),aircraft,index+1,p['alt']))
    for aircraft, route in groups.items():
        chunk = []
        def flush():
            if chunk:
                line = ' '.join('%.2f,%.2f' % transform(p) for p in chunk)
                result.append('<polyline points="'+line+'" fill="none" stroke="'+colors[aircraft]+'" stroke-width="3"/>')
        previous = None
        for p in route:
            if previous is not None and p['time']-previous['time'] > 4:
                flush();chunk=[]
            chunk.append(p);previous=p
        flush()
    cx, cy = transform(ref); angle = ref['yaw']*math.pi/180
    result.append('<path d="M %.2f %.2f l %.2f %.2f" stroke="#111827" stroke-width="4"/>' % (cx,cy,35*math.sin(angle),-35*math.cos(angle)))
    result.append('<text x="30" y="615">高度剖面（相对参考高度）：左侧为计划航点顺序，右侧为实际采样时间。高度来自App同一字段。</text>')
    altitudes = [p['alt']-ref['alt'] for p in all_points]+[-3,3]; low, high=min(altitudes)-2,max(altitudes)+2
    duration = max([p['time']-data['started_at'] for route in groups.values() for p in route]+[1])
    for aircraft,route in planned.items():
        line=' '.join('%.2f,%.2f'%(80+450*i/max(1,len(route)-1),810-150*(p['alt']-ref['alt']-low)/(high-low)) for i,p in enumerate(route))
        result.append('<polyline points="'+line+'" fill="none" stroke="'+colors[aircraft]+'" stroke-width="2" stroke-dasharray="7 4"/>')
    for aircraft, route in groups.items():
        chunks=[]
        for p in route:
            if not chunks or p['time']-chunks[-1][-1]['time']>4:chunks.append([])
            chunks[-1].append(p)
        for chunk in chunks:
            line = ' '.join('%.2f,%.2f' % (650+450*(p['time']-data['started_at'])/duration,810-150*(p['alt']-ref['alt']-low)/(high-low)) for p in chunk)
            result.append('<polyline points="'+line+'" fill="none" stroke="'+colors[aircraft]+'" stroke-width="2"/>')
    result.append('<text x="40" y="655">%.1fm</text><text x="40" y="810">%.1fm</text><text x="80" y="837">WP1</text><text x="500" y="837">末点</text><text x="650" y="837">0s</text><text x="1030" y="837">%.1fs</text>' % (high,low,duration))
    result.append('<text class="small" x="30" y="865">'+esc(data['id']+' · '+data.get('detail',''))+'</text></svg>')
    return '\n'.join(result).encode('utf-8')


def save(data):
    ROOT.mkdir(parents=True, exist_ok=True)
    for suffix, raw in (('.json',json.dumps(data,ensure_ascii=False,allow_nan=False).encode('utf-8')),('.svg',image(data))):
        target=ROOT/(data['id']+suffix);stage=target.with_suffix(suffix+'.tmp');stage.write_bytes(raw);stage.replace(target)


def load(run_id):
    path=ROOT/(identity(run_id)+'.json')
    if not path.is_file():raise TrackError('队形存档不存在',404)
    return json.loads(path.read_text(encoding='utf-8'))


def collect(run_id):
    # Only STAT is sent. The archive service never starts, stops or alters flight.
    connections={};rid=980000000
    try:
        import websocket, m3_account, m3_relay
        while True:
            with LOCK:
                data=load(run_id);participants=data['participants'];status=data['status']
            if status in ('failed','demo','completed','timeout') or time.time()-data['started_at']>1800:
                if status not in ('failed','demo','completed','timeout'):
                    with LOCK:data=load(run_id);data.update(status='timeout',detail='遥测存档达到30分钟上限；'+data.get('detail',''));save(data)
                break
            samples=[]
            for p in participants:
                aircraft=p['aircraft'];sample=dict(time=time.time(),aircraft=aircraft,valid=False)
                try:
                    ws=connections.get(aircraft)
                    if ws is None:
                        ws=websocket.create_connection('ws://127.0.0.1:8770/?role=web&drone='+str(aircraft)+'&token='+urllib.parse.quote(m3_relay.TOKEN),timeout=2,origin='https://122.51.8.93',cookie=m3_account.COOKIE+'='+m3_account.issue());connections[aircraft]=ws
                    rid+=1;ws.send('TRK,'+str(rid)+',STAT\n');deadline=time.monotonic()+3;found=None
                    while time.monotonic()<deadline and found is None:
                        for line in ws.recv().splitlines():
                            f=line.split(',')
                            if f[:2]==['TRK',str(rid)]:found=f;break
                    if not found or found[2]!='OK':raise ValueError('App或载荷未返回有效STAT')
                    f=found;at=f.index('ALTMSL1');lat,lon,alt,age,hage=map(float,(f[16],f[17],f[at+2],f[22],f[at+3]))
                    if f[at+1]!='1' or f[at+5]!='fused' or not all(math.isfinite(x) for x in (lat,lon,alt,age,hage)) or not 0<=age<=2500 or not 0<=hage<=2500 or not -85<=lat<=85 or not -180<=lon<=180 or not -1000<=alt<=12000 or abs(lat)+abs(lon)<1e-6:raise ValueError('App位置/高度无效或过期')
                    yaw=float(f[19]);assert math.isfinite(yaw)
                    sample.update(valid=True,lat=lat,lon=lon,alt=alt,position_age_ms=age,height_age_ms=hage,yaw=yaw,track=f[3],name=urllib.parse.unquote(f[4]),detail=f[8],run_id=f[26] if len(f)>26 else '')
                    if 'GIMBAL1' in f:
                        g=f.index('GIMBAL1')
                        if f[g+1]=='1' and 0<=float(f[g+5])<=2500:sample['gimbal']=dict(pitch=float(f[g+2]),roll=float(f[g+3]),yaw=float(f[g+4]))
                except Exception as error:
                    sample['error']=str(error)[:180]
                    ws=connections.pop(aircraft,None)
                    if ws:
                        try:ws.close()
                        except Exception:pass
                samples.append(sample)
            with LOCK:
                data=load(run_id);data['samples'].extend(samples);data['samples']=data['samples'][-12000:]
                if data['status'] in ('uploaded','unconfirmed') and any(p.get('valid') and any(j['name']==p.get('name') and j['aircraft']==p['aircraft'] for j in data['jobs']) and (p.get('track')=='RUN' or p.get('track') in TERMINAL and p.get('run_id') and p.get('run_id')!=data['reference'].get('baseline_run_id','')) for p in samples):data.update(status='accepted',detail='已由新执行遥测确认任务开始')
                if data['status'] in ('accepted','unconfirmed'):
                    latest={p['aircraft']:p for p in samples};done=[];errors=[]
                    for j in data['jobs']:
                        p=latest.get(j['aircraft'],{})
                        if p.get('valid') and p.get('name')==j['name'] and p.get('track') in TERMINAL and (data.get('kind')!='track' or p.get('run_id')!=data['reference'].get('baseline_run_id','')):
                            done.append(j)
                            if p['track']!='DONE':errors.append(str(j['aircraft'])+'号机 '+p['track']+' '+p.get('detail',''))
                            else:
                                if data.get('kind')=='track':
                                    target=j['points'][-1];g=p.get('gimbal',{})
                                    if math.hypot(*project(target,p))>.8 or abs(p['alt']-target['alt'])>.5:errors.append('航迹完成后位置复核未通过')
                                    if target.get('yaw') is not None and abs((p['yaw']-target['yaw']+180)%360-180)>5:errors.append('指定机头角度复核未通过')
                                    if target.get('gyaw') is not None and ('yaw' not in g or abs((g['yaw']-target['gyaw']+180)%360-180)>2):errors.append('指定云台偏航复核未通过')
                                    if target.get('groll') is not None and ('roll' not in g or abs(g['roll']-target['groll'])>2):errors.append('指定云台横滚复核未通过')
                                    continue
                                target=j['points'][-1];xy=project(target,p);ref=latest.get(data['reference']['aircraft'],{});g=p.get('gimbal',{})
                                if not ref.get('valid') or 'gimbal' not in ref:errors.append('参考机缺少到位时的有效位置/机头/云台数据');continue
                                initial=data['reference']
                                if math.hypot(*project(initial,ref))>1 or abs(ref['alt']-initial['alt'])>1:errors.append('参考机离开规划基准位置，请重新生成队形')
                                if math.hypot(*xy)>.8 or abs(p['alt']-target['alt'])>.5 or abs((p['yaw']-ref['yaw']+180)%360-180)>5 or any(k not in g for k in ('pitch','roll','yaw')) or abs(g['pitch']-ref['gimbal']['pitch'])>2 or abs((g['yaw']-ref['gimbal']['yaw']+180)%360-180)>2 or abs(g['roll']-ref['gimbal']['roll'])>2:errors.append(str(j['aircraft'])+'号机完成回执后的位置/角度复核未通过')
                    if data.get('kind')=='track' and not done:
                        accepted_at=max([e['time'] for e in data['events'] if e.get('stage')=='accepted']+[data['started_at']])
                        started=any(p.get('valid') and p.get('name')==j['name'] and (p.get('track')=='RUN' or p.get('run_id')!=data['reference'].get('baseline_run_id','')) for p in samples for j in data['jobs'] if p['aircraft']==j['aircraft'])
                        if not started and time.time()-accepted_at>5:
                            message='已获受理，但未观察到本次新执行；'+ '；'.join(str(p['aircraft'])+'号机 '+p.get('track','无回执')+' '+p.get('detail',p.get('error','')) for p in samples)
                            if data['status']!='unconfirmed':data['events'].append(dict(time=time.time(),stage='unconfirmed',message=message))
                            data.update(status='unconfirmed',detail=message)
                    if len(done)==len(data['jobs']):data.update(status='failed' if errors else 'completed',detail='；'.join(errors) if errors else '航迹执行完成，位置及指定角度复核通过' if data.get('kind')=='track' else '所有执行机完成，位置/机头/云台复核通过')
                save(data)
            time.sleep(1)
    except Exception as error:
        with LOCK:
            try:data=load(run_id);data.update(status='failed',detail='轨迹采集异常：'+str(error)[:200]);save(data)
            except Exception:pass
    finally:
        for ws in connections.values():
            try:ws.close()
            except Exception:pass
        with LOCK:ACTIVE.discard(run_id)


def handle_get(handler, parsed):
    if not parsed.path.startswith('/api/formation-runs'):return False
    try:
        with LOCK:
            if parsed.path=='/api/formation-runs':
                paths=sorted(ROOT.glob('fr_*.json'),reverse=True)[:100] if ROOT.exists() else []
                rows=[]
                for p in paths:
                    d=json.loads(p.read_text(encoding='utf-8'));rows.append({k:d[k] for k in ('id','created_at','shape','status','detail')})
                handler._send_json(200,{'runs':rows});return True
            parts=parsed.path[len('/api/formation-runs/'):].split('/');data=load(parts[0])
            if len(parts)==2 and parts[1]=='image.svg':
                raw=(ROOT/(data['id']+'.svg')).read_bytes();handler.send_response(200);handler.send_header('Content-Type','image/svg+xml; charset=utf-8');handler.send_header('Content-Length',str(len(raw)));handler.send_header('Cache-Control','no-store');handler.end_headers();handler.wfile.write(raw)
            elif len(parts)==1:handler._send_json(200,data)
            else:raise TrackError('队形存档路径无效',404)
    except TrackError as error:handler._send_json(error.status,{'detail':str(error)})
    except (OSError,ValueError):handler._send_json(500,{'detail':'队形存档读取失败'})
    return True


def handle_post(handler,path):
    if not path.startswith('/api/formation-runs'):return False
    try:
        origin=handler.headers.get('Origin')
        if origin and (urllib.parse.urlsplit(origin).scheme!='https' or urllib.parse.urlsplit(origin).netloc!=handler.headers.get('Host')):raise TrackError('请从当前控制台提交队形存档',403)
        if handler.headers.get('Content-Type','').split(';')[0].strip()!='application/json':raise TrackError('请使用JSON提交',415)
        length=integer(handler.headers.get('Content-Length','0'),'请求长度',1,262144);body=json.loads(handler.rfile.read(length).decode('utf-8'))
        with LOCK:
            if path=='/api/formation-runs':
                if len(ACTIVE)>=4:raise TrackError('已有4份轨迹正在采集',429)
                data=validate(body);data.update(id='fr_'+str(int(time.time()))+'_'+uuid.uuid4().hex[:12],created_at=time.strftime('%Y-%m-%d %H:%M:%S'),started_at=time.time(),status='planned',detail='已保存参考位置及计划轨迹',events=[],samples=[]);save(data)
                if not data['demo']:ACTIVE.add(data['id']);threading.Thread(target=collect,args=(data['id'],),daemon=True).start()
                handler._send_json(201,{'run':{k:data[k] for k in ('id','created_at','status')}})
            else:
                parts=path[len('/api/formation-runs/'):].split('/')
                if len(parts)!=2 or parts[1]!='event':raise TrackError('队形存档路径无效',404)
                data=load(parts[0]);stage=body.get('stage');message=body.get('message','')
                if stage not in ('uploaded','accepted','failed','demo') or not isinstance(message,str) or len(message)>600:raise TrackError('队形事件无效')
                if data['status'] in ('completed','failed','demo','timeout'):raise TrackError('队形存档已经结束',409)
                data['status']=stage;data['detail']=message;data['events'].append(dict(time=time.time(),stage=stage,message=message));save(data);handler._send_json(200,{'recorded':True})
    except TrackError as error:handler._send_json(error.status,{'detail':str(error)})
    except (ValueError,UnicodeError,TypeError):handler._send_json(400,{'detail':'队形存档格式无效'})
    except OSError:handler._send_json(500,{'detail':'队形存档写入失败，未确认保存'})
    return True


def resume_pending():
    """Resume read-only collection after a web service restart; never replay flight."""
    with LOCK:
        for path in sorted(ROOT.glob('fr_*.json'), reverse=True) if ROOT.exists() else []:
            if len(ACTIVE)>=4:break
            try:
                data=json.loads(path.read_text(encoding='utf-8'))
                if not data.get('demo') and data.get('status') in ('planned','uploaded','accepted','unconfirmed') and time.time()-data['started_at']<1800 and data['id'] not in ACTIVE:
                    ACTIVE.add(data['id']);threading.Thread(target=collect,args=(data['id'],),daemon=True).start()
            except (ValueError,KeyError,OSError):continue
