"""UAV v5 text contract -> bounded, typed decision JSON (Python 3.8+).

This module never sends aircraft commands. The authenticated browser executor
uses the existing TRK/VOICE_LATEST transport and completion receipts.
"""
import hashlib
import json
import math
import os
from pathlib import Path
import re
import threading
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
import uuid
from ai_planner import MODEL_SLOT as SLOT

VERSION = 'uav-decision-v5.1'
ROUTE = '/api/ai/v5/plan'
SKILLS = ['云台回中', '云台上仰', '云台下俯', '起飞', '准备', '出列', '出发', '返航',
          '前后编队', '上下编队', '回原点', '转到北方', '转到南方', '转到西方', '转到东方',
          '转到东北', '转到东南', '转到西北', '转到西南', '向前飞', '向后飞', '向左飞', '向右飞',
          '机头左转', '机头右转']
MOVES = set(SKILLS[19:23])
TURNS = set(SKILLS[23:])
HEADINGS = dict(zip(SKILLS[11:19], [0, 180, 270, 90, 45, 135, 315, 225]))
NUM = r'(?:\d+(?:\.\d+)?|[零〇一二两三四五六七八九十百千万点]+)'
DRONE = re.compile('(' + NUM + r')\s*号\s*(?:无人机|飞机|机器|机)?')
LIMIT = 200
_log_lock = threading.Lock()


class DecisionError(ValueError):
    def __init__(self, message, status=422):
        super().__init__(message)
        self.status = status


def number(text):
    try:
        n = float(text)
    except ValueError:
        digits = {'零': 0, '〇': 0, '一': 1, '二': 2, '两': 2, '三': 3, '四': 4,
                  '五': 5, '六': 6, '七': 7, '八': 8, '九': 9}
        whole, sep, fraction = text.partition('点')
        if not whole or any(x not in digits and x not in '十百千' for x in whole):
            raise DecisionError('数值无法识别：' + text)
        total = current = 0
        for ch in whole:
            if ch in digits:
                current = current * 10 + digits[ch]
            else:
                total += (current or 1) * {'十': 10, '百': 100, '千': 1000}[ch]
                current = 0
        n = total + current
        if sep:
            if not fraction or any(ch not in digits for ch in fraction):
                raise DecisionError('小数无效')
            n += float('0.' + ''.join(str(digits[ch]) for ch in fraction))
    if not math.isfinite(n):
        raise DecisionError('数值必须有限')
    return n


def ids(text):
    result = []
    for match in DRONE.finditer(text):
        n = number(match[1])
        if int(n) != n or not 1 <= n <= 999:
            raise DecisionError('机号应为1～999的整数')
        if int(n) not in result:
            result.append(int(n))
    return result


def fleet(selected):
    if (not isinstance(selected, list) or len(selected) > 4 or
            any(type(n) is not int or not 1 <= n <= 4 for n in selected) or
            len(selected) != len(set(selected))):
        raise DecisionError('当前平台参与机应从1～4号机勾选，不能重复', 400)
    return sorted(selected)


def _target_and_params(skill, raw, command_ids, selected):
    raw = raw.strip().rstrip('。.;；').strip()
    labeled = re.search(r'(机号|中心机(?:号)?)\s*[=:：]\s*(' + NUM + r'(?:\s*[、,]\s*' + NUM + r')*)', raw)
    center_labeled = bool(labeled and labeled[1].startswith('中心'))
    targets = ids(raw)
    if labeled:
        if targets:
            raise DecisionError('同一步重复声明目标机')
        values = [number(s.strip()) for s in re.split('[、,]', labeled[2])]
        targets = [int(n) for n in values]
        if any(n != int(n) for n in values) or len(set(targets)) != len(targets) or any(not 1 <= n <= 999 for n in targets):
            raise DecisionError('模型机号字段无效')
        raw = raw[:labeled.start()] + raw[labeled.end():]
    if any(n not in command_ids for n in targets):
        raise DecisionError('模型增加了口令中未指定的机号')
    raw = DRONE.sub('', raw)
    raw = re.sub(r'(?:无人机|飞机|目标机|机号|目标|对|让|由|全体|所有|当前选中|参与机|参与|执行|：|:|[，,、;；\s])', '', raw)
    params = {}
    if skill in MOVES | TURNS:
        unit = r'(?:米|m|公尺)' if skill in MOVES else r'(?:度|°|deg)'
        raw = re.sub(r'^(?:距离|前进距离|转角|角度|转动|转|飞行|飞|向前|向后|向左|向右|左转|右转)[=]?', '', raw)
        if not raw and skill in MOVES:
            value = 5.0
        else:
            match = re.fullmatch('(' + NUM + ')' + unit, raw, flags=re.I)
            if not match:
                raise DecisionError(skill + '的参数不完整或包含不支持的内容：' + raw)
            value = number(match[1])
        upper = 100 if skill in MOVES else 360
        if not 0 < value <= upper:
            raise DecisionError(skill + '的参数应大于0且不超过' + str(upper))
        params['distance_m' if skill in MOVES else 'angle_deg'] = value
    elif skill in ('前后编队', '上下编队'):
        # An explicit center defines a relative formation over the selected fleet.
        center = re.fullmatch(r'(?:以)?(?:为)?(?:中心|基准|参考)(?:机)?', raw) if targets else None
        if targets and len(targets) == 1 and (center or center_labeled):
            if raw and not center:
                raise DecisionError('中心机参数包含额外内容：' + raw)
            if targets[0] not in selected or len(selected) < 2:
                raise DecisionError('相对编队需要勾选至少两架飞机，并包含中心机')
            params['center_drone_id'] = targets[0]
            targets = list(selected)
        elif raw not in ('', '固定编队', '固定队形', '预设', '预设编队'):
            raise DecisionError('编队参数无法识别：' + raw)
    else:
        if raw not in ('', '无', '无参数', '预设', '按预设', '起飞并悬停', '并悬停'):
            raise DecisionError(skill + '不接受这些参数：' + raw)
        if skill in HEADINGS:
            params['heading_deg'] = HEADINGS[skill]
    if not targets:
        if len(command_ids) == 1:
            targets = list(command_ids)
        elif command_ids and len(command_ids) > 1:
            raise DecisionError('多机口令中有步骤缺少明确目标机')
        else:
            targets = list(selected)
    if skill == '准备' and not command_ids:
        targets = list(selected)
    if not targets:
        raise DecisionError('口令未指机号，请先勾选参与机')
    if any(n > 4 for n in targets):
        raise DecisionError('模型支持任意正整数机号，但当前平台只配置了1～4号机')
    if skill in ('出发', '回原点', '前后编队', '上下编队') and 'center_drone_id' not in params and any(n > 3 for n in targets):
        raise DecisionError('当前载荷固定预设仅支持1～3号机位')
    return {'drone_ids': sorted(targets), 'scope': 'explicit' if command_ids else 'selection'}, params


def parse_plan(text, command, selected):
    selected = fleet(selected)
    if not isinstance(text, str) or len(text) > 30000:
        raise DecisionError('模型输出无效或过长')
    text = unicodedata.normalize('NFKC', text).strip()
    command = unicodedata.normalize('NFKC', command)
    if re.search('拍照|拍摄|录像|跟踪|识别|找到|检测|直到|箱子|行李箱', command):
        raise DecisionError('本模型的25项技能不含拍摄、检测、跟踪或条件任务，请使用原有目标任务入口')
    command_ids = ids(command)
    # Do not silently accept a valid prefix, markdown, thinking, comments or prose.
    lines = [(len(s) - len(s.lstrip()), s.strip()) for s in text.splitlines() if s.strip()]
    if not lines:
        raise DecisionError('模型没有返回技能步骤')
    step_pattern = re.compile(r'(?:\d+[.、)]\s*)?【([^】]+)】(.*)')

    def block(start, indent, depth):
        if depth > 3:
            raise DecisionError('重复嵌套超过3层')
        steps, at = [], start
        while at < len(lines) and lines[at][0] == indent:
            _, line = lines[at]
            repeat = re.fullmatch(r'(?:\d+[.、)]\s*)?重复(' + NUM + r')次[:：]', line)
            if repeat:
                count = number(repeat[1])
                if int(count) != count or not 1 <= count <= 36:
                    raise DecisionError('重复次数应为1～36')
                at += 1
                if at >= len(lines) or lines[at][0] <= indent:
                    raise DecisionError('重复语句缺少缩进动作')
                substeps, at = block(at, lines[at][0], depth + 1)
                steps.extend(substeps * int(count))
            else:
                match = step_pattern.fullmatch(line)
                if not match or match[1] not in SKILLS:
                    raise DecisionError('模型返回了25项技能以外的内容：' + line[:100])
                target, params = _target_and_params(match[1], match[2], command_ids, selected)
                if 'center_drone_id' in params and not re.search('中心|基准|参考', command):
                    raise DecisionError('模型增加了口令未指定的编队中心')
                steps.append({'skill': match[1], 'target': target, 'params': params})
                at += 1
            if len(steps) > LIMIT:
                raise DecisionError('展开后超过200步，请拆分任务')
        if at < len(lines) and lines[at][0] > indent:
            raise DecisionError('存在未归属的缩进步骤')
        return steps, at

    steps, end = block(0, lines[0][0], 0)
    if end != len(lines):
        raise DecisionError('存在未解析的模型输出')
    steps = [dict(id=i+1, skill=s['skill'], target=dict(s['target']), params=dict(s['params'])) for i, s in enumerate(steps)]
    # A syntactically valid prefix is not a complete compound command. Check
    # literal skill requests independently of the model (synonyms remain model-owned).
    for skill in SKILLS:
        mentions = list(re.finditer(re.escape(skill), command))
        required = 0
        for mention in mentions:
            prefix = command[max(0, mention.start()-6):mention.start()]
            if re.search(r'(?:不要|无需|不必|不需要|别)[^,，。;；]{0,3}$', prefix):
                if any(s['skill'] == skill for s in steps):
                    raise DecisionError('模型包含口令明确否定的动作：' + skill)
            else:
                required += 1
        if sum(s['skill'] == skill for s in steps) < required:
            raise DecisionError('模型遗漏口令明确要求的动作：' + skill + '；本次未下发，请重新生成')
    return {'schema_version': VERSION, 'request_id': uuid.uuid4().hex, 'status': 'ready',
            'created_at': int(time.time()), 'command': command, 'selected_drone_ids': selected,
            'steps': steps, 'model_output': text,
            'note': '模型只规划。执行使用App绝对高度与实际回执；当前勾选机是本任务的参与机。'}


def audit(event, payload):
    directory = Path(os.environ.get('M3_V5_LOG_DIR', str(Path(__file__).with_name('v5-events'))))
    directory.mkdir(parents=True, exist_ok=True)
    row = dict(time=time.strftime('%Y-%m-%dT%H:%M:%S%z'), event=event, **payload)
    with _log_lock:
        with (directory / (time.strftime('%Y-%m-%d') + '.jsonl')).open('a', encoding='utf-8') as stream:
            stream.write(json.dumps(row, ensure_ascii=False) + '\n')


def handle_post(handler, path):
    if path not in (ROUTE, '/api/ai/v5/events'):
        return False
    try:
        # Called only after the formal web server's existing session-auth gate.
        import m3_account as account
        if not account.expires(handler.headers):
            raise DecisionError('请先登录网页账号', 401)
        origin = handler.headers.get('Origin')
        if origin and (urllib.parse.urlsplit(origin).scheme != 'https' or urllib.parse.urlsplit(origin).netloc != handler.headers.get('Host')):
            raise DecisionError('请从当前控制台提交', 403)
        if handler.headers.get('Content-Type', '').split(';')[0].strip() != 'application/json':
            raise DecisionError('需要JSON请求', 415)
        length = int(handler.headers.get('Content-Length', '0'))
        if not 0 < length <= 20000:
            raise DecisionError('请求长度无效', 413)
        data = json.loads(handler.rfile.read(length))
        if not isinstance(data, dict):
            raise DecisionError('请求须为JSON对象', 400)
        if path.endswith('/events'):
            if (not re.fullmatch(r'[a-f0-9]{32}', str(data.get('request_id', ''))) or
                    data.get('stage') not in ('start', 'step_start', 'step_done', 'completed', 'failed', 'cancelled') or
                    not isinstance(data.get('message'), str) or len(data['message']) > 600):
                raise DecisionError('执行日志格式无效', 400)
            audit('executor', {k: data[k] for k in ('request_id', 'stage', 'message')})
            handler._send_json(201, {'recorded': True})
            return True
        text = data.get('text')
        selected = fleet(data.get('selected_drone_ids'))
        if not isinstance(text, str) or not 1 <= len(text.strip()) <= 2000:
            raise DecisionError('口令应为1～2000字', 400)
        state = data.get('state', [])
        if not isinstance(state, list) or len(state) > 4 or any(not isinstance(s, dict) or
            set(s) != {'drone_id', 'airborne'} or type(s['drone_id']) is not int or not 1 <= s['drone_id'] <= 4 or
            s['airborne'] is not None and type(s['airborne']) is not bool for s in state):
            raise DecisionError('飞行状态格式无效', 400)
        if not SLOT.acquire(False):
            raise DecisionError('正在生成其他计划，请稍后重试', 429)
        try:
            url = os.environ.get('M3_V5_MODEL_URL', 'http://127.0.0.1:18715/v1/plan')
            parsed = urllib.parse.urlsplit(url)
            if parsed.scheme != 'http' or parsed.hostname not in ('localhost', '127.0.0.1', '::1') or parsed.username:
                raise DecisionError('v5模型接口必须为本机回环地址', 503)
            body = json.dumps({'text': text.strip(), 'state': state}, ensure_ascii=False).encode('utf-8')
            req = urllib.request.Request(url, body, {'Content-Type': 'application/json'})
            with urllib.request.urlopen(req, timeout=180) as response:
                raw = response.read(65537)
            if len(raw) > 65536:
                raise DecisionError('模型响应过长', 502)
            output = json.loads(raw)
            if not isinstance(output, dict):
                raise DecisionError('模型回包须为JSON对象', 502)
            if output.get('finish_reason') != 'stop':
                raise DecisionError('模型输出达到长度上限或未完整结束，未生成可执行计划')
            plan = parse_plan(output.get('text'), text.strip(), selected)
            elapsed = output.get('inference_ms')
            if type(elapsed) in (int, float) and math.isfinite(elapsed) and 0 <= elapsed <= 180000 and output.get('device') == 'cuda':
                plan['note'] += ' 台式机 GPU 推理 %.2f 秒。' % (elapsed / 1000)
            audit('plan', plan)
            handler._send_json(200, plan)
        finally:
            SLOT.release()
    except DecisionError as e:
        handler._send_json(e.status, {'detail': str(e)})
    except urllib.error.HTTPError as e:
        if e.code == 400:
            handler._send_json(422, {'detail': '当前模型上下文不足或输入无效，请缩短口令、拆分任务后重新生成；未下发动作'})
        else:
            handler._send_json(503, {'detail': 'v5模型服务拒绝请求（HTTP %s）；未下发动作' % e.code})
    except (OSError, TimeoutError):
        handler._send_json(503, {'detail': '执行日志保存失败，请核对载荷实际状态' if path.endswith('/events') else 'v5模型服务未启动、超时或日志无法保存；未下发动作'})
    except (ValueError, TypeError, KeyError):
        handler._send_json(400, {'detail': 'JSON请求或模型回包格式无效；未下发动作'})
    return True
