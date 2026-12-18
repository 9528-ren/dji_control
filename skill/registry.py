"""统一 Schema：单机动作、视觉技能、预设脚本与通用编队/伴飞。"""
import copy
from itertools import permutations

from .command_params import PARAMETER_FIELDS
from .swarm import GROUP_SKILLS, IDS
from .visual_catalog import SKILLS as UPSTREAM_SKILLS, call_nodes as upstream_call_nodes
from .preset_catalog import SKILLS as PRESET_SKILLS, call_nodes as preset_call_nodes

UPSTREAM_ACTIONS = (
    'takeoff', 'land', 'return_home', 'relative_move',
    'rotate', 'hover', 'wait', 'photo', 'record',
)
EXECUTABLE_ACTIONS = (
    'takeoff', 'land', 'return_home', 'relative_move',
    'rotate', 'hover', 'wait',
)
VISUAL_SKILLS = tuple(UPSTREAM_SKILLS.keys())
DEVICE_SKILLS = {**UPSTREAM_SKILLS, **PRESET_SKILLS}
TOOLS = [s.spec for s in GROUP_SKILLS.values()]
SPECS = {t['function']['name']: t['function']['parameters'] for t in TOOLS}


def execution_schema():
    """The web execution API supports the 13 skills plus the 7 executable flight actions."""
    schema = copy.deepcopy(plan_schema())
    nodes = schema['properties']['steps']['items']['anyOf']
    kept = []
    for node in nodes:
        props = node['properties']
        if 'action' in props:
            action = props['action']['enum'][0]
            if action not in EXECUTABLE_ACTIONS:
                continue
            node['required'] = ['action', 'ids'] + (['params'] if action in ('relative_move', 'rotate') else [])
            props['ids'] = copy.deepcopy(IDS)
            kept.append(node)
        elif 'skill' in props:
            name = props['skill']['enum'][0]
            node['required'] = ['skill', 'args', 'ids']
            max_ids = 1 if name == 'flight_depart' else 3
            props['ids'] = {'type': 'array', 'items': copy.deepcopy(ID_SCHEMA),
                            'minItems': 1, 'maxItems': max_ids}
            kept.append(node)
        else:
            kept.append(node)
    nodes[:] = kept
    return schema


ID_SCHEMA = {'type': 'integer', 'enum': [1, 2, 3]}


def _group_nodes(scope=None, spacing=None, specified_leader=None, escort_order=None,
                 formation_shape=None, formation_order=None):
    """枚举三机合法角色组合。

    以字面量列表形式枚举，确保忽略 uniqueItems 的语法后端也能保证机号唯一；
    同时保留僚机排列顺序以区分左右或上下站位。
    """
    aircraft = IDS['items']['enum']
    for name in GROUP_SKILLS:
        if scope and scope != name:
            continue
        fields = SPECS[name]['properties']
        sizes = (2, 3) if name == 'formation' else (1, 2)
        for leader in aircraft:
            if specified_leader is not None and leader != specified_leader:
                continue
            for size in (sizes[-1:] if scope else sizes):
                choices = [list(ids) for ids in permutations(aircraft, size)
                           if (leader in ids) == (name == 'formation')]
                if escort_order is not None:
                    if escort_order not in choices:
                        continue
                    choices = [escort_order]
                if name == 'formation' and formation_order is not None:
                    if formation_order not in choices:
                        continue
                    choices = [formation_order]
                props = {'op': {'const': name}, 'ids': {'enum': choices}, 'leader': {'const': leader}}
                if name == 'formation':
                    props['shape'] = fields['shape'] if formation_shape is None else {'const': formation_shape}
                else:
                    props['side'] = {'const': 'both'} if size == 2 else {'enum': ['left', 'right']}
                props['spacing'] = fields['spacing'] if spacing is None else {'const': spacing}
                yield {'type': 'object', 'properties': props, 'required': list(props),
                       'additionalProperties': False}


def plan_schema(numeric_params=True, requested=None, only_stop=False, *,
                group_only=None, spacing=None, leader=None, escort_order=None,
                formation_shape=None, formation_order=None, action_ids=None):
    """构造包含单机动作、视觉技能与多机编队/伴飞的 JSON Schema。"""
    if only_stop:
        nodes = upstream_call_nodes()
        detect = dict(nodes[0])
        detect['properties'] = dict(detect['properties'])
        detect['properties']['args'] = {
            'type': 'object',
            'properties': {'enabled': {'const': False}},
            'required': ['enabled'],
            'additionalProperties': False,
        }
        detect['properties']['ids'] = IDS
        stop_node = dict(nodes[-1])
        stop_node['properties'] = {**stop_node['properties'], 'ids': IDS}
        return {
            'type': 'object',
            'properties': {
                'steps': {'type': 'array', 'items': {'anyOf': [detect, stop_node]}, 'minItems': 1, 'maxItems': 1}
            },
            'required': ['steps'],
            'additionalProperties': False,
        }

    if group_only:
        if group_only not in GROUP_SKILLS:
            raise ValueError('未知编队技能')
        if leader is not None and (type(leader) is not int or leader not in IDS['items']['enum']):
            raise ValueError('领机编号无效。')
        bounds = SPECS[group_only]['properties']['spacing']
        if formation_shape is not None and formation_shape not in SPECS['formation']['properties']['shape']['enum']:
            raise ValueError('未知编队队形。')
        if spacing is not None and not bounds['minimum'] <= spacing <= bounds['maximum']:
            raise ValueError('编队间距应为3–12米。')
        nodes = list(_group_nodes(group_only, spacing, leader, escort_order, formation_shape, formation_order))
        if not nodes:
            raise ValueError('领机和伴飞成员存在冲突。')
        # 指令不明确时允许输出空 steps。
        return {'type': 'object', 'properties': {
            'steps': {'type': 'array', 'maxItems': 1,
                      'items': {'anyOf': nodes}}},
            'required': ['steps'], 'additionalProperties': False}

    scoped = {'takeoff', 'land', 'return_home', 'hover', 'wait'}
    allowed = lambda name: requested is None or name not in scoped or name in requested

    def action_node(name, fields=None):
        members = action_ids.get(name) if isinstance(action_ids, dict) else action_ids
        props = {'action': {'type': 'string', 'enum': [name]},
                 'ids': IDS if members is None else {'const': members}}
        if fields:
            filtered = fields if numeric_params else {
                k: v for k, v in fields.items() if v.get('type') == 'string' or k == 'heading_deg'
            }
            if filtered:
                props['params'] = {
                    'type': 'object',
                    'properties': filtered,
                    'minProperties': 1,
                    'additionalProperties': False,
                }
        return {'type': 'object', 'properties': props,
                'required': ['action'] if members is None else ['action', 'ids'], 'additionalProperties': False}

    items = []
    for name in ('land', 'return_home'):
        if allowed(name):
            items.append(action_node(name))
    for name in ('takeoff', 'relative_move', 'rotate', 'hover', 'wait', 'photo', 'record'):
        if allowed(name):
            items.append(action_node(name, PARAMETER_FIELDS[name]))
    for node in upstream_call_nodes() + preset_call_nodes():
        name = node['properties']['skill']['enum'][0]
        members = {**IDS, 'maxItems': 1} if name in PRESET_SKILLS else IDS
        items.append({**node, 'properties': {**node['properties'], 'ids': members}})
    items.extend(_group_nodes(specified_leader=leader))

    return {
        'type': 'object',
        'properties': {
            'steps': {'type': 'array', 'items': {'anyOf': items}, 'maxItems': 12},
        },
        'required': ['steps'],
        'additionalProperties': False,
    }
