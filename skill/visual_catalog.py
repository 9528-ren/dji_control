"""Four visual skills shared by planning, simulation and upstream execution."""
from .catalog import call_nodes_for, valid_catalog_call

DEFAULT_SPEED_MPS = 0.5
DEFAULT_HEIGHT_FRACTION = 0.35
FOLLOW_FIELDS = {
    'speed_mps': {'type': 'number', 'minimum': 0.2, 'maximum': 2},
    'height_fraction': {'type': 'number', 'minimum': 0.15, 'maximum': 0.65},
}
SKILLS = {
    'person_detect': {
        'title': '人员识别',
        'description': '开启或关闭人员识别，回传检测框和稳定编号；不移动飞机。',
        'fields': {'enabled': {'type': 'boolean'}},
    },
    'person_follow': {
        'title': '人员跟踪',
        'description': '跟踪人员；target_id只填原话编号，省略时只允许唯一有效人员，多人需指定编号。',
        'fields': {'target_id': {'type': 'integer', 'minimum': 1, 'maximum': 2**53-1}, **FOLLOW_FIELDS},
    },
    'directional_recon': {
        'title': '定向侦察',
        'description': '朝指定罗盘方位原地搜索人员并跟踪；不自动起降。必须提供heading_deg，北0东90南180西270。',
        'fields': {'heading_deg': {'type': 'number', 'minimum': 0, 'exclusiveMaximum': 360}, **FOLLOW_FIELDS},
        'required': ['heading_deg'],
    },
    'visual_stop': {
        'title': '停止视觉任务',
        'description': '停止人员跟踪或侦察并关闭人员识别；不降落，不停止独立的目标观测或找箱任务。',
        'fields': {},
    },
}


def call_nodes():
    return call_nodes_for(SKILLS)


def valid_call(step):
    return valid_catalog_call(SKILLS, step)


def planner_prompt():
    from .prompts import visual_planner_prompt
    return visual_planner_prompt(SKILLS)
