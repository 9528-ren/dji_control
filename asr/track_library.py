"""Authenticated shared route storage. No device connections or execution here."""
import hashlib
import json
import math
import os
from pathlib import Path
import re
import threading
import time
import urllib.parse

MAX_CONTENT = 262144
MAX_POINTS = 200
_lock = threading.RLock()
_capture_times = []


def capture_event(payload):
    if not isinstance(payload, dict):
        raise TrackError('打点日志格式无效')
    stage = payload.get('stage')
    request_id = payload.get('request_id', '')
    version = payload.get('version', '')
    message = payload.get('message', '')
    if stage not in ('start', 'success', 'error') or not isinstance(request_id, str) or not re.fullmatch(r'[a-zA-Z0-9_-]{1,64}', request_id):
        raise TrackError('打点日志阶段或编号无效')
    if not isinstance(version, str) or not re.fullmatch(r'[a-zA-Z0-9_-]{1,64}', version) or not isinstance(message, str) or len(message) > 600:
        raise TrackError('打点日志内容无效')
    row = dict(time=time.strftime('%Y-%m-%dT%H:%M:%S%z'), request_id=request_id,
               stage=stage, version=version, aircraft=integer(payload.get('aircraft'), '机号', 0, 4), message=message)
    with _lock:
        now = time.monotonic()
        _capture_times[:] = [t for t in _capture_times if now-t < 60]
        if len(_capture_times) >= 300:
            raise TrackError('打点日志提交过于频繁', 429)
        directory = STORE.directory.parent / 'capture-events'
        directory.mkdir(parents=True, exist_ok=True)
        with (directory / (time.strftime('%Y-%m-%d') + '.jsonl')).open('a', encoding='utf-8') as stream:
            stream.write(json.dumps(row, ensure_ascii=False) + '\n')
        _capture_times.append(now)
    return row


class TrackError(ValueError):
    def __init__(self, message, status=400):
        super().__init__(message)
        self.status = status


def valid_name(value):
    if not isinstance(value, str) or not value or len(value.encode('utf-8')) > 24 or re.search(r'[\x00-\x20\x7f,|%/\\.]', value):
        raise TrackError('航迹名称须为1～24字节，不能含空格、点号、逗号或路径符号')
    return value


def number(value, label, low=None, high=None):
    if isinstance(value, bool):
        raise TrackError(label + '必须是有限数值')
    try:
        result = float(value)
    except (TypeError, ValueError, OverflowError):
        raise TrackError(label + '必须是有限数值')
    if not math.isfinite(result) or (low is not None and result < low) or (high is not None and result > high):
        raise TrackError(label + '无效或超出允许范围')
    return result


def integer(value, label, low, high):
    if isinstance(value, bool) or not re.fullmatch(r'[+-]?\d+', str(value)):
        raise TrackError(label + '必须是整数')
    result = int(value)
    if not low <= result <= high:
        raise TrackError(label + '超出允许范围')
    return result


def checksum(text):
    result = 2166136261
    for byte in text.encode('utf-8'):
        result = ((result ^ byte) * 16777619) & 0xffffffff
    return '%08x' % result


def point(lat, lon, height, pitch, photo=0, msl=None, rtk=False):
    lat = number(lat, '纬度', -90, 90)
    lon = number(lon, '经度', -180, 180)
    if abs(lat) < 1e-6 and abs(lon) < 1e-6:
        raise TrackError('航点经纬度接近零，属于无效定位')
    return {'lat': lat, 'lon': lon, 'h': None if rtk else number(height, '旧航迹相对高度', 1, 500), 'alt': number(msl, 'RTK原生绝对高度', -1000, 12000) if rtk else None,
            'gp': number(pitch, '云台俯仰（-180～180度）', -180, 180),
            'photo': integer(photo, '拍照标志', 0, 1),
            'recorded_msl': None if msl is None or rtk else number(msl, '旧文件融合高度')}


def parse_track(content):
    if not isinstance(content, str) or not content or len(content.encode('utf-8')) > MAX_CONTENT or '\0' in content:
        raise TrackError('请提供不超过256KB的UTF-8 TRK文件或完整TRK文本')
    content = content.lstrip('\ufeff').replace('\r\n', '\n')
    if '\r' in content:
        raise TrackError('换行格式无效，请使用LF或CRLF')
    lines = content.split('\n')
    header = lines[0].split()
    if not header or header[0] != 'M3TRACK':
        raise TrackError('缺少M3TRACK文件头；请上传载荷原生.trk文件，不支持把CSV或图片改后缀导入')
    fields = {}
    for token in header[1:]:
        if '=' not in token:
            raise TrackError('TRK文件头字段格式错误')
        key, value = token.split('=', 1)
        if key in fields or key not in {'v', 'n', 'ts', 'sum', 'name', 'imported', 'altref'}:
            raise TrackError('TRK文件头有重复或不支持的字段：' + key)
        fields[key] = value
    if not {'v', 'n', 'ts', 'sum', 'name'} <= set(fields):
        raise TrackError('TRK文件头缺少版本、点数、时间戳、校验码或名称')
    version = integer(fields['v'], 'TRK版本', 1, 5)
    count = integer(fields['n'], '航点数量（1～200）', 1, MAX_POINTS)
    stamp = integer(fields['ts'], '创建时间戳', 0, (2**63 - 1) // 1000)
    if re.search(r'%(?![0-9a-fA-F]{2})', fields['name']):
        raise TrackError('航迹名称的百分号编码无效')
    try:
        name = valid_name(urllib.parse.unquote(fields['name'], encoding='utf-8', errors='strict'))
    except UnicodeError:
        raise TrackError('航迹名称不是有效UTF-8编码')
    expected = fields['sum'].lower()
    if not re.fullmatch(r'[0-9a-f]{8}', expected):
        raise TrackError('TRK校验码必须为8位十六进制')
    datum = fields.get('altref', '')
    if version < 3 and datum:
        raise TrackError('v1/v2航迹不支持高度基准标记，不能把旧文件改名为RTK格式')
    if version >= 3 and datum not in (('msl', 'relative', 'legacy', 'rtk_native', 'simulator', 'app_fused') if version >= 4 else ('msl', 'relative', 'legacy')):
        raise TrackError('航迹必须明确有效的altref高度基准')
    body = [line for line in lines[1:] if line != '']
    block = ''.join(line + '\n' for line in body)
    actual = checksum((datum + '\n' if version >= 3 else '') + block)
    if actual != expected:
        raise TrackError('航迹校验码不一致，文件可能被修改或截断；未添加')
    if len(body) != count:
        raise TrackError('文件头声明%d点，实际%d点；未添加' % (count, len(body)))
    points = []
    sentinels = []
    for index, line in enumerate(body, 1):
        f = line.split()
        if len(f) != (13 if version == 1 else 19 if version>=5 else 14) or f[0] != 'WP':
            raise TrackError('第%d点字段数不符，TRK v%d要求%d列' % (index, version, 13 if version == 1 else 14))
        if integer(f[1], '航点序号', 1, MAX_POINTS) != index:
            raise TrackError('航点必须从1开始连续排列，第%d点序号不符' % index)
        absolute = number(f[4], '原始绝对高度')
        number(f[7], '记录云台横滚')
        number(f[8], '记录云台偏航')
        number(f[9], '记录机头朝向')
        sat = integer(f[10], '卫星数', 0, 65535)
        sol = integer(f[11], 'RTK解状态', 0, 255)
        sampled = integer(f[12], '采样时间戳', 0, 2**63 - 1)
        photo = integer(f[13], '拍照标志', 0, 1) if version >= 2 else 0
        if datum in ('rtk_native', 'simulator', 'app_fused') and number(f[5], '未使用的相对高') != 0:
            raise TrackError('RTK绝对高度航迹的相对高占位须为0')
        points.append(point(f[2], f[3], f[5], f[6], photo, absolute if datum in ('msl', 'rtk_native', 'simulator', 'app_fused') else None, datum in ('rtk_native', 'simulator', 'app_fused')))
        if version>=5:
            yaw_on=integer(f[15], '机头动作', 0, 1);gy_on=integer(f[17], '云台偏航动作', 0, 1);gr_on=integer(f[18], '云台横滚动作', 0, 1)
            points[-1].update(dwell=number(f[14], '停留', 0, 600),speed=number(f[16], '速度', 0, 3),
                yaw=number(f[9], '机头角', -360, 720) if yaw_on else None,
                gyaw=number(f[8], '云台偏航', -180, 180) if gy_on else None,
                groll=number(f[7], '云台横滚', -45, 45) if gr_on else None)
        sentinels.append(absolute == 0 and sat == 0 and sol == 50 and sampled == stamp * 1000)
    sentinel = stamp > 0 and all(sentinels)
    if 'imported' in fields and fields['imported'] not in ('0', '1'):
        raise TrackError('imported标记只能为0或1')
    imported = fields.get('imported') == '1' if 'imported' in fields else sentinel
    if imported and not sentinel:
        raise TrackError('导入标记与航点元数据不一致')
    if version >= 3 and imported != (datum == 'relative'):
        raise TrackError('高度基准与导入标记不一致')
    return {'name': name, 'points': points, 'point_count': count,
            'source_version': version, 'source_checksum': expected,
            'source_height_reference': datum if datum in ('rtk_native', 'simulator', 'app_fused') else ('relative' if imported else ('msl' if version >= 3 and datum == 'msl' else 'legacy')),
            'has_recorded_msl': version >= 3 and datum == 'msl' and not imported,
            'content': content}


def rtk_track(name, points, stamp=None, reference='rtk_native'):
    if reference not in ('rtk_native','simulator','app_fused'):raise TrackError('高度基准无效')
    name = valid_name(name)
    if not isinstance(points, list) or not 1 <= len(points) <= MAX_POINTS:
        raise TrackError('RTK航迹须为1～200点')
    stamp = int(time.time()) if stamp is None else stamp
    stamp = integer(stamp, '创建时间戳', 1, (2**63 - 1) // 1000)
    block = ''
    version=5 if any(isinstance(p,dict) and any(k in p for k in ('yaw','gyaw','groll','dwell','speed')) for p in points) else 4
    for index, raw in enumerate(points, 1):
        if not isinstance(raw, dict):
            raise TrackError('航点必须为对象')
        p = point(raw.get('lat'), raw.get('lon'), 0, raw.get('gp', 0), raw.get('photo', 0), raw.get('alt'), True)
        yaw=None if raw.get('yaw') is None else number(raw['yaw'],'机头角',-360,720)
        gy=None if raw.get('gyaw') is None else number(raw['gyaw'],'云台偏航',-180,180)
        gr=None if raw.get('groll') is None else number(raw['groll'],'云台横滚',-45,45)
        line='WP %d %.7f %.7f %.3f 0.000 %.2f %.2f %.2f %.2f 0 0 %d %d' % (index,p['lat'],p['lon'],p['alt'],p['gp'],gr or 0,gy or 0,yaw or 0,stamp*1000,p['photo'])
        if version>=5:line+=' %.3f %d %.3f %d %d' % (number(raw.get('dwell',0),'停留',0,600),int(yaw is not None),number(raw.get('speed',0),'速度',0,3),int(gy is not None),int(gr is not None))
        block+=line+'\n'
    return 'M3TRACK v=%d n=%d ts=%d sum=%s imported=0 altref=%s name=%s\n%s' % (version,len(points), stamp, checksum(reference+'\n'+block),reference, urllib.parse.quote(name, safe='_-'), block)


def validate(payload):
    if not isinstance(payload, dict):
        raise TrackError('请求内容必须为JSON对象')
    source = payload.get('source_aircraft', 0)
    source = integer(source, '来源机号', 0, 4)
    mode = payload.get('kind', 'file')
    if mode not in ('file', 'device', 'history', 'rtk_points', 'simulator_points', 'app_points'):
        raise TrackError('不支持的航迹来源')
    if mode in ('device','rtk_points','simulator_points','app_points'):
        if mode == 'device' and not source:
            raise TrackError('从设备转存时须提供来源机号')
        if mode == 'device' and payload.get('height_reference') not in ('rtk_native','simulator','app_fused'):
            raise TrackError('此设备航迹缺少RTK原生绝对高度标记，不能当作RTK航迹转存；可上传原文件仅供归档')
        content=rtk_track(payload.get('name'),payload.get('points'),reference=('app_fused' if mode=='app_points' else 'simulator' if mode=='simulator_points' else payload.get('height_reference','rtk_native')))
    else:
        content = payload.get('content')
    parsed = parse_track(content)
    name = valid_name(payload.get('name') or parsed['name'])
    fingerprint = payload.get('source_fingerprint')
    if fingerprint is not None and not re.fullmatch(r'[0-9a-fA-F]{8}', str(fingerprint)):
        raise TrackError('来源载荷文件校验标记无效')
    identity = {'name': name, 'source_aircraft': source, 'points': parsed['points'], 'source_height_reference': parsed['source_height_reference']}
    digest = hashlib.sha256(json.dumps(identity, ensure_ascii=False, sort_keys=True, separators=(',', ':'), allow_nan=False).encode('utf-8')).hexdigest()
    parsed.update(source_name=parsed['name'], name=name, source_aircraft=source,
                  source_kind=mode, source_fingerprint=fingerprint, digest=digest, id='trk_' + digest[:24],
                  execution_height_reference=parsed['source_height_reference'], executable=parsed['source_height_reference'] in ('rtk_native','simulator','app_fused'),
                  unavailable_reason='' if parsed['source_height_reference'] in ('rtk_native','simulator','app_fused') else '旧航迹未记录RTK原生绝对高度，仅可查看或下载；请重新采集RTK航点',
                  created_at=time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()))
    return parsed


class TrackStore:
    def __init__(self, directory):
        self.directory = Path(directory)

    def _path(self, identity):
        if not re.fullmatch(r'trk_[0-9a-f]{24}', identity):
            raise TrackError('航迹编号无效', 404)
        return self.directory / (identity + '.json')

    def get(self, identity):
        path = self._path(identity)
        if not path.is_file():
            raise TrackError('服务器航迹不存在', 404)
        try:
            data = json.loads(path.read_text(encoding='utf-8'))
            checked = validate({'content': data['content'], 'name': data['name'], 'source_aircraft': data['source_aircraft']})
            if data['id'] != identity or checked['id'] != identity or checked['digest'] != data['digest']:
                raise ValueError('record identity differs')
            return data
        except (ValueError, KeyError, UnicodeError, OSError):
            raise TrackError('服务器航迹记录校验失败，请重新导入', 409)

    def list(self):
        result = []
        errors = []
        if self.directory.exists():
            for path in sorted(self.directory.glob('trk_*.json')):
                try:
                    item = self.get(path.stem)
                    result.append({k: v for k, v in item.items() if k not in ('content', 'points')})
                except TrackError as error:
                    errors.append({'id': path.stem, 'detail': str(error)})
        return {'tracks': sorted(result, key=lambda x: x['created_at'], reverse=True), 'errors': errors}

    def save(self, payload):
        record = validate(payload)
        with _lock:
            existing = self.list()
            for item in existing['tracks']:
                if item['id'] == record['id']:
                    return self.get(record['id']), False
                if item['name'] == record['name']:
                    raise TrackError('服务器已存在同名但内容不同的航迹，请换一个名称后添加', 409)
            self.directory.mkdir(parents=True, exist_ok=True)
            path = self._path(record['id'])
            if path.exists():
                raise TrackError('同编号记录损坏，请先修复服务器记录，未覆盖', 409)
            stage = path.with_suffix('.json.tmp')
            try:
                with stage.open('w', encoding='utf-8') as stream:
                    json.dump(record, stream, ensure_ascii=False, indent=2, allow_nan=False)
                    stream.flush()
                    os.fsync(stream.fileno())
                os.replace(str(stage), str(path))
            finally:
                if stage.exists():
                    stage.unlink()
        return record, True


STORE = TrackStore(Path(__file__).parent / 'data' / 'tracks')


def handle_get(handler, parsed):
    path = parsed.path
    if path != '/api/tracks' and not path.startswith('/api/tracks/'):
        return False
    try:
        if path == '/api/tracks':
            handler._send_json(200, STORE.list())
        else:
            parts = path[len('/api/tracks/'):].split('/')
            if len(parts) > 2 or len(parts) == 2 and parts[1] != 'file':
                raise TrackError('航迹接口不存在', 404)
            record = STORE.get(parts[0])
            if len(parts) == 1:
                handler._send_json(200, record)
            else:
                raw = record['content'].encode('utf-8')
                handler.send_response(200)
                handler.send_header('Content-Type', 'application/octet-stream')
                handler.send_header('Content-Disposition', "attachment; filename=route.trk; filename*=UTF-8''" + urllib.parse.quote(record['source_name'] + '.trk', safe=''))
                handler.send_header('Content-Length', str(len(raw)))
                handler.end_headers()
                handler.wfile.write(raw)
    except TrackError as error:
        handler._send_json(error.status, {'detail': str(error)})
    except OSError:
        handler._send_json(500, {'detail': '服务器航迹存储暂不可用，请检查磁盘和目录权限'})
    return True


def handle_post(handler, path):
    if path not in ('/api/tracks', '/api/tracks/validate', '/api/tracks/capture-events'):
        return False
    try:
        if handler.headers.get('Content-Type', '').split(';')[0].strip() != 'application/json':
            raise TrackError('请使用JSON格式提交', 415)
        origin = handler.headers.get('Origin')
        if origin and (urllib.parse.urlsplit(origin).scheme != 'https' or urllib.parse.urlsplit(origin).netloc != handler.headers.get('Host')):
            raise TrackError('请从当前控制台提交航迹', 403)
        length = integer(handler.headers.get('Content-Length', '0'), '请求长度', 1, MAX_CONTENT * 2)
        if path.endswith('/capture-events') and length > 4096:
            raise TrackError('打点日志请求过大', 413)
        try:
            payload = json.loads(handler.rfile.read(length).decode('utf-8'))
        except (ValueError, UnicodeError):
            raise TrackError('请求不是有效UTF-8 JSON')
        if path.endswith('/capture-events'):
            result = capture_event(payload)
            handler._send_json(201, {'recorded': True, 'request_id': result['request_id']})
        elif path.endswith('/validate'):
            result = validate(payload)
            handler._send_json(200, {'valid': True, 'track': {k: v for k, v in result.items() if k != 'content'}})
        else:
            result, created = STORE.save(payload)
            handler._send_json(201 if created else 200, {'saved': True, 'created': created, 'track': {k: v for k, v in result.items() if k != 'content'}})
            handler.log_message('TRACK_LIBRARY saved id=%s name=%s source=%s points=%s', result['id'], result['name'], result['source_aircraft'], result['point_count'])
    except TrackError as error:
        handler._send_json(error.status, {'detail': str(error)})
    except OSError:
        handler._send_json(500, {'detail': '服务器航迹存储暂不可用，请检查磁盘和目录权限'})
    return True
