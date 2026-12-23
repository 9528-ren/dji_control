"""One real Qwen call produces a reviewed, closed-schema skill plan. No rule fallback."""
import copy
from functools import lru_cache
import hashlib
import json
import re
from pathlib import Path
import threading
import time
import unicodedata
from urllib.request import Request, urlopen

from .catalog import valid_catalog_call
from .command_params import valid_params
from .fleet_runtime import valid_group
from .preset_catalog import SKILLS as PRESETS
from .prompts import load_system_prompt
from .registry import EXECUTABLE_ACTIONS, execution_schema
from .swarm import escort_group
from .upstream import SkillError
from .visual_catalog import SKILLS as VISUAL

ROOT = Path(__file__).resolve().parents[1]
INTENT_WORDS = {
    'person_detect': r'识别|检测|PERSON_DETECT',
    'person_follow': r'跟踪|跟人|跟随.*(?:人|目标)|PERSON_FOLLOW',
    'directional_recon': r'侦察|侦查|搜索|寻找|找人|DIRECTIONAL_RECON',
    'visual_stop': r'停止|结束(?!编队|队形|伴飞|护航|协同)|取消(?!编队|队形|伴飞|护航|协同)|关闭|中止|VISUAL_STOP',
    'flight_prepare': r'准备|备飞|PREPARE', 'flight_ascend': r'(?:升高|抬升)(?!\s*[0-9一二两三四五六七八九十])|ASCEND',
    'flight_depart': r'出发|DEPART', 'formation_front': r'前后(?!编队)|前队形|FORM_FRONT',
    'formation_vertical': r'竖队形|上下变阵|上下队形|FORM_VERTICAL',
    'formation_origin': r'归位|回原点|回到原点|FORM_ORIGIN',
    'flight_stop': (
        r'停止|停下|中断|中止|解散|STOP|'
        r'(?:退出|解除|取消|结束)(?:编队|队形|伴飞|护航|协同)'
    ),
    'formation': (
        r'(?<!解散)(?<!退出)(?<!解除)(?<!取消)(?<!停止)(?<!结束)'
        r'(?:编队|(?<!前后)(?<!前)(?<!上下)(?<!竖)队形)|横队|纵队|三角队|人字队|FORMATION'
    ),
    'escort': r'(?<!解散)(?<!退出)(?<!解除)(?<!取消)(?<!停止)(?<!结束)(?:伴飞|护航)|ESCORT',
    'takeoff': r'起飞|升空|TAKEOFF',
    'land': r'降落|着陆|落地|LAND',
    'return_home': r'返航|回家|飞回起点|RETURN_HOME',
    'relative_move': (
        r'向(?:前|后|上|下)(?!转|偏转|旋转)|向(?:左|右)(?!转|偏转|旋转)|前进|后退|左移|右移|上升|下降|'
        r'抬高|拉高|爬升|降高|(?:升高|抬升)\s*[0-9一二两三四五六七八九十]|平移|正方形|'
        r'往(?:前|后|左|右|上|下|东|西|南|北)|(?<!起)(?<!伴)飞(?:行|往)?[0-9一二两三四五六七八九十]|'
        r'(?<!朝)(?<!面)向(?:正)?(?:东北|东南|西南|西北|东|西|南|北)(?!.{0,4}(?:侦察|侦查|搜索|寻找|找人|转))|RELATIVE_MOVE'
    ),
    'rotate': r'转向|左转|右转|偏转|旋转|掉头|调头|朝向|面向|回到正[东西南北]|ROTATE',
    'hover': r'悬停|停顿|停留|HOVER',
    'wait': r'等待|稍等|WAIT',
}


def detection_polarity(text):
    matches = re.findall(r'(开启|打开|开始|启动|关闭|停止|结束|取消)[^，。；,;]{0,16}?(?:识别|检测)', text)
    values = {word in ('开启', '打开', '开始', '启动') for word in matches}
    if not values and re.search(r'识别|检测', text):
        values = {True}
    return values


_NEGATIVE_PREFIX = re.compile(r'(?:不要|不用|无需|不必|禁止|不能|别|已经|已|不)(?:让|飞机|无人机|[一二两三123]号机?|再|先|执行|自动|开启|打开|开始|启动)*$')
_STOP_VISUAL_PREFIX = re.compile(r'(?:停止|结束|取消|关闭|中止|退出|解除)(?:(?![，,。；;！？!\n]|然后|接着|再|后|并).){0,10}$')
_PAYLOAD_PREFIX = re.compile(r'(?:云台|镜头|相机)(?:(?![，,。；;！？!\n]|然后|接着|再|并).){0,6}$')
_INVALID_AIRCRAFT_RE = re.compile(r'(?<![0-9])(?:[04-9]|[1-9][0-9]+)号(?:机|飞机|无人机)?|[零四五六七八九十]号(?:机|飞机|无人机)?')


def explicitly_requested(name, text):
    pattern = INTENT_WORDS[name]
    for match in re.finditer(pattern, text, re.I):
        prefix = text[:match.start()]
        if _NEGATIVE_PREFIX.search(prefix):
            continue
        if name in ('person_follow', 'directional_recon') and _STOP_VISUAL_PREFIX.search(prefix):
            continue
        if name in ('relative_move', 'rotate') and _PAYLOAD_PREFIX.search(prefix):
            continue
        return True
    return False


def config():
    result = json.loads((ROOT/'cfg/skill_planner.json').read_text())
    local = ROOT/'cfg/skill_planner.local.json'
    if local.is_file():
        result.update(json.loads(local.read_text()))
    return result


@lru_cache(maxsize=4)
def file_digest(path, size, mtime):
    digest = hashlib.sha256()
    with Path(path).open('rb') as stream:
        for block in iter(lambda: stream.read(1024*1024), b''):
            digest.update(block)
    return digest.hexdigest()


def units(steps):
    """Consecutive escort nodes describe one atomic relationship batch."""
    result = []
    for step in steps:
        if step.get('op') == 'escort' and result and isinstance(result[-1], list):
            result[-1].append(step)
        elif step.get('op') == 'escort':
            result.append([step])
        else:
            result.append(step)
    return result


def targets(steps):
    return sorted({i for s in steps for i in [*s['ids'], *([s['leader']] if 'leader' in s else [])]})


def step_name(step):
    return step.get('skill') or step.get('op') or step.get('action')


def _valid_ids(ids, *, max_items=3):
    return (isinstance(ids, list) and 1 <= len(ids) <= max_items and len(set(ids)) == len(ids)
            and all(type(i) is int and i in (1, 2, 3) for i in ids))


def _validate_action_step(step):
    action = step.get('action')
    if action not in EXECUTABLE_ACTIONS or not set(step) <= {'action', 'ids', 'params'}:
        raise SkillError('invalid_model_skill', '模型输出了不支持的基础飞行动作。')
    if not _valid_ids(step.get('ids')):
        raise SkillError('invalid_model_aircraft')
    params = step.get('params')
    if action in ('land', 'return_home'):
        if params not in (None, {}):
            raise SkillError('invalid_model_skill', f'{action} 不接受参数。')
        return
    if action == 'takeoff':
        if params is None:
            return
        if not valid_params('takeoff', params) or not 1 <= params['target_height_m'] <= 50:
            raise SkillError('invalid_model_skill', '起飞高度须在 1–50 米之间。')
        return
    if action == 'relative_move':
        if not valid_params('relative_move', params):
            raise SkillError('invalid_model_skill', '相对移动需要明确方向和距离（米）。')
        if not 0 < params['distance_m'] <= 100:
            raise SkillError('invalid_model_skill', '单次相对移动距离须在 0–100 米之间。')
        return
    if action == 'rotate':
        if not valid_params('rotate', params, partial=True):
            raise SkillError('invalid_model_skill', '转向需要指定方向（left/right）或目标罗盘航向（0–360°）。')
        if 'angle_deg' in params and not 0 < params['angle_deg'] <= 360:
            raise SkillError('invalid_model_skill', '相对转向角度须在 0–360 度之间。')
        return
    if action in ('hover', 'wait'):
        if params is None:
            return
        if not valid_params(action, params) or not 0 < params['duration_s'] <= 60:
            raise SkillError('invalid_model_skill', '悬停或等待时长须在 0–60 秒之间。')


def validate_steps(plan):
    if (not isinstance(plan, dict) or set(plan) != {'steps'} or not isinstance(plan['steps'], list)
            or len(plan['steps']) > 12):
        raise SkillError('invalid_model_plan', '模型输出必须是最多12步的技能计划。')
    steps = copy.deepcopy(plan['steps'])
    for step in steps:
        if not isinstance(step, dict):
            raise SkillError('invalid_model_plan')
        if 'op' in step:
            valid_group(step)
        elif 'action' in step:
            _validate_action_step(step)
        else:
            if set(step) != {'skill', 'args', 'ids'} or not valid_catalog_call(
                    {**VISUAL, **PRESETS}, {key: step[key] for key in ('skill', 'args')}):
                raise SkillError('invalid_model_skill', '模型输出了不支持的技能或参数。')
            ids = step['ids']
            if not _valid_ids(ids):
                raise SkillError('invalid_model_aircraft')
            if 'role' in step['args']:
                if len(ids) != 1 or step['args']['role'] != ids[0]:
                    raise SkillError('wrong_aircraft_role')
    sequence = units(steps)
    for index, unit in enumerate(sequence):
        if isinstance(unit, list):
            if len(unit) > 2:
                raise SkillError('invalid_group')
            try:
                escort_group(None, unit)
            except ValueError as error:
                raise SkillError('invalid_group', str(error)) from None
        name = unit.get('skill') if isinstance(unit, dict) else None
        action_name = unit.get('action') if isinstance(unit, dict) else None
        continuous = isinstance(unit, list) or 'op' in unit or name in ('person_follow', 'directional_recon')
        if action_name == 'return_home' and index < len(sequence)-1:
            later = sequence[index+1:]
            if any(not (isinstance(u, dict) and u.get('action') == 'return_home') for u in later):
                raise SkillError('return_home_must_be_last', '返航任务优先级最高，返航后不可串联其他打断任务。')
        if continuous and index < len(sequence)-1:
            next_unit = sequence[index+1]
            next_skill = next_unit.get('skill') if isinstance(next_unit, dict) else None
            next_action = next_unit.get('action') if isinstance(next_unit, dict) else None
            is_formation = isinstance(unit, dict) and unit.get('op') == 'formation'
            allowed_after = (
                next_skill in ('visual_stop', 'flight_stop')
                or next_action == 'return_home'
                or (is_formation and next_action in ('hover', 'wait', 'land'))
            )
            if not allowed_after:
                raise SkillError('continuous_skill_must_be_last', '持续跟踪或协同应放在计划末尾；切换前请明确停止。')
    return steps


NUMBERS = {'一': 1, '二': 2, '两': 2, '三': 3, '1': 1, '2': 2, '3': 3}
STOP_SKILLS = {'visual_stop', 'flight_stop'}
FORMATION_SKILLS = {'formation', 'formation_vertical'}


def _mentioned_ids(text):
    if re.search(r'[三3]机|[三3]架|全部|所有', text):
        return {1, 2, 3}
    return {NUMBERS[n] for n in re.findall(r'([一二两三123])号', text)}


def _has_any_intent_word(text):
    return any(re.search(pattern, text, re.I) for pattern in INTENT_WORDS.values())


def _clause_segments(spoken):
    segments = []
    for sentence in re.split(r'[。；;！？!\n]+', spoken):
        sentence = sentence.strip()
        if not sentence:
            continue
        raw_parts = [p.strip() for p in re.split(r'[，,]', sentence) if p.strip()]
        parts = []
        for raw in raw_parts:
            sub = [s.strip() for s in re.split(r'(?=然后|接着|随后|之后|再|最后)', raw) if s.strip()]
            buf_sub = ''
            for s in sub:
                if buf_sub and _has_any_intent_word(buf_sub) and (
                        _has_any_intent_word(s) or re.search(r'以[一二两三123]号(?:机)?为(?:基准|领机)', s)):
                    parts.append(buf_sub)
                    buf_sub = s
                else:
                    buf_sub = (buf_sub + s) if buf_sub else s
            if buf_sub:
                parts.append(buf_sub)
        buf = ''
        for part in parts:
            if buf and _has_any_intent_word(buf) and (
                    _has_any_intent_word(part) or re.search(r'以[一二两三123]号(?:机)?为(?:基准|领机)', part)):
                segments.append(buf)
                buf = part
            else:
                buf = (buf + '，' + part) if buf else part
        if buf:
            segments.append(buf)
    return segments


def validate_intent(text, steps):
    """Reject added or silently dropped flight phases/targets; never repair or synthesize."""
    spoken = unicodedata.normalize('NFKC', text)
    for step in steps:
        name = step_name(step)
        if name in INTENT_WORDS and not explicitly_requested(name, spoken):
            raise SkillError('unrequested_flight_phase', '模型添加了原话未要求的飞行阶段；计划已拒绝，请改写指令。')
        if name == 'person_detect' and step['args'].get('enabled', True) not in detection_polarity(spoken):
            raise SkillError('model_polarity_mismatch', '模型未保留识别的开启／关闭要求，计划已拒绝。')
    if not steps:
        return
    actual_names = {step_name(step) for step in steps}
    requested = {name for name in INTENT_WORDS if explicitly_requested(name, spoken)}
    detect_off = 'person_detect' in requested and False in detection_polarity(spoken)
    missing_skills = []
    for name in sorted(requested):
        if detect_off and name in STOP_SKILLS:
            continue
        if name in STOP_SKILLS and (requested & STOP_SKILLS) == STOP_SKILLS:
            if not (actual_names & STOP_SKILLS):
                missing_skills.append('stop')
            continue
        if name in FORMATION_SKILLS and (requested & FORMATION_SKILLS) == FORMATION_SKILLS:
            if not (actual_names & FORMATION_SKILLS):
                missing_skills.append('formation')
            continue
        if name not in actual_names:
            missing_skills.append(name)
    if missing_skills:
        missing_str = '、'.join(dict.fromkeys(missing_skills))
        raise SkillError('model_plan_incomplete', f'模型遗漏了原话明确要求的步骤（{missing_str}），计划已拒绝，请改写或拆分指令。')
    per_aircraft = {*VISUAL, *PRESETS, *EXECUTABLE_ACTIONS}
    actual_pairs = {
        (step_name(step), aircraft_id)
        for step in steps
        if ('skill' in step or 'action' in step)
        for aircraft_id in step['ids']
    }
    for segment in _clause_segments(spoken):
        seg_ids = _mentioned_ids(segment)
        if not seg_ids:
            continue
        seg_skills = {name for name in per_aircraft if explicitly_requested(name, segment)}
        if 'person_detect' in seg_skills and False in detection_polarity(segment):
            seg_skills -= STOP_SKILLS
        if (seg_skills & STOP_SKILLS) == STOP_SKILLS:
            seg_skills -= STOP_SKILLS
        if (seg_skills & FORMATION_SKILLS) == FORMATION_SKILLS:
            seg_skills -= FORMATION_SKILLS
        for name in sorted(seg_skills):
            missing_ids = sorted(i for i in seg_ids if (name, i) not in actual_pairs)
            if missing_ids:
                ids_str = '、'.join(f'{i}号机' for i in missing_ids)
                raise SkillError('model_target_incomplete',
                                 f'模型遗漏了 {name} 的目标机（{ids_str}），计划已拒绝，请重新生成或拆分指令。')


class Planner:
    def __init__(self, settings=None):
        self.config = config() if settings is None else settings
        self.lock = threading.Lock()

    def health(self):
        settings = self.config
        try:
            with urlopen(settings['model_url']+'/v1/models', timeout=2) as response:
                models = json.load(response)['data']
            model = next(item for item in models if item['id'] == settings['model_alias'])
            with urlopen(settings['model_url']+'/props', timeout=2) as response:
                props = json.load(response)
            path = Path(props['model_path']).expanduser()
            expected_path = Path(settings['model_path']).expanduser().resolve()
            if path.resolve() != expected_path:
                raise ValueError('model path mismatch')
            stat = path.stat()
            digest = file_digest(str(path), stat.st_size, stat.st_mtime_ns)
            meta = model['meta']
            if (digest != settings['model_sha256'] or meta.get('n_params') != 1720574976
                    or meta.get('ftype') != 'Q8_0' or meta.get('n_ctx', 0) < settings['context_size']):
                raise ValueError('model identity mismatch')
            return {'ready': True, 'model': settings['model_alias'],
                    'model_label': settings.get('model_label', settings['model_alias']),
                    'prompt_file': settings.get('system_prompt_file'),
                    'sha256': digest,
                    'context_size': meta['n_ctx'], 'thinking': False}
        except (OSError, ValueError, KeyError, TypeError, StopIteration):
            return {'ready': False, 'model': settings['model_alias'],
                    'model_label': settings.get('model_label', settings['model_alias']),
                    'prompt_file': settings.get('system_prompt_file'),
                    'error': '模型未就绪或权重身份不匹配，请检查启动器及本机模型路径。'}

    def system_prompt(self):
        return load_system_prompt(self.config.get('system_prompt_file'))

    def plan(self, text, selected_ids):
        if not isinstance(text, str) or not text.strip() or len(text) > 1000:
            raise SkillError('invalid_command', '请输入1–1000字的任务指令。')
        if (not isinstance(selected_ids, list) or not selected_ids or len(set(selected_ids)) != len(selected_ids)
                or any(type(i) is not int or i not in (1, 2, 3) for i in selected_ids)):
            raise SkillError('invalid_aircraft')
        if not self.lock.acquire(blocking=False):
            raise SkillError('planner_busy', '模型正在规划另一项任务，请稍后重新提交。')
        try:
            identity = self.health()
            if not identity['ready']:
                raise SkillError('model_unavailable', identity['error'])
            # Preserve the fine-tuned model's configured prompt/user-message layout.
            # Unnamed aircraft are constrained by the selected-ID grammar, not by
            # rewriting the user's sentence or injecting JSON ahead of it.
            prompt = self.system_prompt()
            schema = execution_schema()
            spoken = unicodedata.normalize('NFKC', text)
            if _INVALID_AIRCRAFT_RE.search(spoken):
                raise SkillError('invalid_aircraft', '目前仅支持 1–3 号机，已拒绝该指令。')
            def _node_name(node):
                props = node['properties']
                if 'skill' in props:
                    return props['skill']['enum'][0]
                if 'action' in props:
                    return props['action']['enum'][0]
                return props['op']['const']
            requested = {name for name in INTENT_WORDS if explicitly_requested(name, spoken)}
            if requested:
                nodes = schema['properties']['steps']['items']['anyOf']
                nodes[:] = [node for node in nodes if _node_name(node) in requested]
            if 'formation' in requested:
                shape_patterns = (
                    ('column', r'前后编队|纵队'),
                    ('line', r'左右编队|横队'),
                    ('vertical', r'上下编队'),
                    ('triangle', r'三角(?:队|编队|队形)'),
                    ('v', r'人字(?:队|编队|队形)'),
                )
                matched_shapes = [s for s, pat in shape_patterns if re.search(pat, spoken)]
                if len(matched_shapes) == 1:
                    for node in schema['properties']['steps']['items']['anyOf']:
                        if _node_name(node) == 'formation':
                            node['properties']['shape'] = {'const': matched_shapes[0]}
            polarity = detection_polarity(spoken)
            if len(polarity) == 1:
                for node in schema['properties']['steps']['items']['anyOf']:
                    if node['properties'].get('skill', {}).get('enum') == ['person_detect']:
                        node['properties']['args']['properties']['enabled']['const'] = next(iter(polarity))
                        node['properties']['args']['required'] = ['enabled']
            named = re.search(r'[一二两三123]号(?:机|飞机|无人机)|(?:^|让|请)[一二两三123]号|[三3]机|[三3]架|全部|所有|领机|伴飞',
                              spoken)
            mentioned_ids = sorted(_mentioned_ids(spoken)) if named else []
            if not named:
                selected_sorted = sorted(selected_ids)
                for node in schema['properties']['steps']['items']['anyOf']:
                    if 'skill' in node['properties']:
                        if node['properties']['skill']['enum'] == ['flight_depart']:
                            node['properties']['ids'] = {'enum': [[i] for i in selected_sorted]}
                        else:
                            choices = [[i] for i in selected_sorted]
                            if len(selected_sorted) > 1:
                                choices.append(selected_sorted)
                            node['properties']['ids'] = {'enum': choices}
                    elif 'action' in node['properties']:
                        node['properties']['ids'] = {'const': selected_sorted}
            elif mentioned_ids and not re.search(r'不要|不用|无需|不必|禁止|不能|别', spoken):
                # Map each non-group skill/action to the set(s) of aircraft IDs explicitly
                # requested for it across clauses (inheriting the active subject when a
                # follow-up clause omits the aircraft name, e.g. "3机右转45度，向前飞10米").
                per_node_sets = {}
                active_ids = None
                for seg in _clause_segments(spoken):
                    seg_ids = _mentioned_ids(seg)
                    seg_is_group = (explicitly_requested('formation', seg) or explicitly_requested('escort', seg))
                    if seg_ids and not seg_is_group:
                        active_ids = seg_ids
                    effective_ids = seg_ids if (seg_ids and not seg_is_group) else active_ids
                    if not effective_ids:
                        continue
                    for name in (*VISUAL, *PRESETS, *EXECUTABLE_ACTIONS):
                        if explicitly_requested(name, seg):
                            per_node_sets.setdefault(name, []).append(sorted(effective_ids))
                for node in schema['properties']['steps']['items']['anyOf']:
                    if 'skill' in node['properties'] or 'action' in node['properties']:
                        name = _node_name(node)
                        sets = per_node_sets.get(name)
                        if sets and all(s == sets[0] for s in sets):
                            target_ids = sets[0]
                            if name == 'flight_depart':
                                node['properties']['ids'] = {'enum': [[i] for i in target_ids]}
                            else:
                                node['properties']['ids'] = {'const': target_ids}
                        elif name == 'flight_depart':
                            node['properties']['ids'] = {'enum': [[i] for i in mentioned_ids]}
                        else:
                            choices = [[i] for i in mentioned_ids]
                            if len(mentioned_ids) > 1:
                                choices.append(mentioned_ids)
                            node['properties']['ids'] = {'enum': choices}
            if (len(requested) == 1 and requested <= ({*VISUAL, *PRESETS}) and len(polarity) <= 1
                    and not re.search(r'然后|接着|再|重复|次|轮|反复|之后|以后|twice|repeat', spoken, re.I)):
                numbers = {'一':1, '二':2, '两':2, '三':3, '1':1, '2':2, '3':3}
                mentioned = {numbers[n] for n in re.findall(r'([一二两三123])号', spoken)}
                count = 3 if re.search(r'[三3]机|[三3]架|全部|所有', spoken) else len(mentioned) if named and mentioned else len(selected_ids)
                schema['properties']['steps']['maxItems'] = max(1, count)
                if requested <= {'flight_stop', 'visual_stop'} and not re.search(r'不要|不用|无需|不必|禁止|不能|别', spoken):
                    schema['properties']['steps']['minItems'] = 1
                    if not named or re.search(r'[三3]机|[三3]架|全部|所有', spoken):
                        schema['properties']['steps']['maxItems'] = 1
                        for node in schema['properties']['steps']['items']['anyOf']:
                            node['properties']['ids'] = {'const': sorted(selected_ids) if not named else [1, 2, 3]}
            elif requested and not re.search(r'不要|不用|无需|不必|禁止|不能|别', spoken):
                detect_off = 'person_detect' in requested and False in polarity
                distinct = set(requested)
                if detect_off:
                    distinct -= STOP_SKILLS
                if (distinct & STOP_SKILLS) == STOP_SKILLS:
                    distinct = (distinct - STOP_SKILLS) | {'_stop'}
                if (distinct & FORMATION_SKILLS) == FORMATION_SKILLS:
                    distinct = (distinct - FORMATION_SKILLS) | {'_formation'}
                if len(distinct) >= 2:
                    schema['properties']['steps']['minItems'] = min(12, len(distinct))
                    # Build an ordered Draft-07 tuple schema when each clause unambiguously maps
                    # to one requested skill/action so the 1.7B model cannot loop or drop steps.
                    all_nodes = schema['properties']['steps']['items']['anyOf']
                    if not re.search(r'正方形|重复|次|轮|反复|twice|repeat', spoken, re.I):
                        ordered_slots = []
                        active_ids = sorted(selected_ids) if not named else None
                        can_tuple = True
                        for seg in _clause_segments(spoken):
                            seg_ids = _mentioned_ids(seg)
                            seg_req = {n for n in requested if explicitly_requested(n, seg)}
                            if 'person_detect' in seg_req and False in detection_polarity(seg):
                                seg_req -= STOP_SKILLS
                            if (seg_req & STOP_SKILLS) == STOP_SKILLS:
                                seg_req -= STOP_SKILLS
                                can_tuple = False
                                break
                            if (seg_req & FORMATION_SKILLS) == FORMATION_SKILLS:
                                can_tuple = False
                                break
                            if not seg_req:
                                if seg_ids:
                                    active_ids = sorted(seg_ids)
                                continue
                            if len(seg_req) != 1:
                                can_tuple = False
                                break
                            slot_name = next(iter(seg_req))
                            if slot_name == 'escort':
                                can_tuple = False
                                break
                            is_group = slot_name == 'formation'
                            if seg_ids and not is_group:
                                active_ids = sorted(seg_ids)
                            slot_nodes = [copy.deepcopy(n) for n in all_nodes if _node_name(n) == slot_name]
                            if not slot_nodes:
                                can_tuple = False
                                break
                            if not is_group and active_ids and slot_name != 'flight_depart':
                                for node in slot_nodes:
                                    node['properties']['ids'] = {'const': active_ids}
                            if slot_name == 'relative_move':
                                dir_patterns = (
                                    ('up', r'抬高|拉高|爬升|上升|升高|抬升|向上|往上'),
                                    ('down', r'下降|降高|向下|往下'),
                                    ('forward', r'向前|前进|往前'),
                                    ('backward', r'向后|后退|往后'),
                                    ('left', r'向左(?!转|偏转|旋转)|左移|往左'),
                                    ('right', r'向右(?!转|偏转|旋转)|右移|往右'),
                                )
                                matched_dirs = [d for d, pat in dir_patterns if re.search(pat, seg)]
                                if len(matched_dirs) == 1:
                                    for node in slot_nodes:
                                        node['properties']['params']['properties']['direction'] = {'const': matched_dirs[0]}
                            ordered_slots.append({'anyOf': slot_nodes} if len(slot_nodes) > 1 else slot_nodes[0])
                        if can_tuple and 2 <= len(ordered_slots) <= 12:
                            schema['properties']['steps'] = {
                                'type': 'array',
                                'items': ordered_slots,
                                'additionalItems': False,
                                'minItems': len(ordered_slots),
                                'maxItems': len(ordered_slots),
                            }
                elif len(distinct) == 1 and distinct <= {'takeoff', 'land', 'return_home', 'hover', 'wait', 'flight_stop', 'visual_stop'}:
                    schema['properties']['steps']['minItems'] = 1
                    schema['properties']['steps']['maxItems'] = 3
            try:
                with urlopen(Request(self.config['model_url']+'/tokenize',
                        data=json.dumps({'content':prompt+'\n'+text}, ensure_ascii=False).encode(),
                        headers={'Content-Type':'application/json'}), timeout=3) as response:
                    prompt_tokens = len(json.load(response)['tokens'])
            except (OSError, ValueError, KeyError, TypeError):
                raise SkillError('model_unavailable', '无法核对模型上下文，未提交规划。') from None
            budget = min(self.config['max_tokens'], self.config['context_size']-prompt_tokens-96)
            if budget < 256:
                raise SkillError('command_too_long', '指令超出原模型的上下文，请拆成更短的任务。')
            payload = {'model': self.config['model_alias'], 'messages': [
                {'role': 'system', 'content': prompt},
                {'role': 'user', 'content': text}],
                'response_format': {'type': 'json_object', 'schema': schema},
                'temperature': 0, 'seed': 1147, 'max_tokens': budget, 'stream': False,
                'chat_template_kwargs': {'enable_thinking': False}, 'reasoning_budget': 0}
            started = time.monotonic()
            raw = None
            request = Request(self.config['model_url']+'/v1/chat/completions',
                              data=json.dumps(payload, ensure_ascii=False).encode(),
                              headers={'Content-Type': 'application/json'})
            try:
                with urlopen(request, timeout=self.config['request_timeout']) as response:
                    completion = json.load(response)
                choice = completion['choices'][0]
                message = choice['message']
                raw = message['content']
                if (choice.get('finish_reason') != 'stop' or not isinstance(raw, str)
                        or message.get('reasoning_content') or len(raw) > 32768):
                    raise ValueError('truncated or reasoning response')
                parsed = json.loads(raw, parse_constant=lambda _: (_ for _ in ()).throw(ValueError()))
                steps = validate_steps(parsed)
                if len(steps) > schema['properties']['steps']['maxItems']:
                    raise SkillError('model_schema_mismatch')
                validate_intent(text, steps)
                if steps and not named and targets(steps) != sorted(selected_ids):
                    raise SkillError('model_target_mismatch', '模型未覆盖当前选择的目标机，请明确机号后重新规划。')
            except SkillError as error:
                error.model_output = raw
                raise
            except (OSError, ValueError, KeyError, TypeError, IndexError):
                error = SkillError('model_response_invalid', '模型请求失败、超时或输出不完整；没有执行任何动作。')
                error.model_output = raw
                raise error from None
            return {'steps': steps, 'raw': raw, 'model': identity['model'],
                    'model_ms': round((time.monotonic()-started)*1000, 1),
                    'prompt_sha256': hashlib.sha256(prompt.encode()).hexdigest(),
                    'usage': completion.get('usage', {}), 'thinking_used': False,
                    'clarification': '' if steps else '这条指令没有形成当前可执行技能或基础飞行动作的任务，请补充或改写。'}
        finally:
            self.lock.release()
