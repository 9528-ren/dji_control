"""Upstream VoiceFlightScript commands, distinct from generic formation."""
from .catalog import call_nodes_for, valid_catalog_call

ROLE = {'type': 'integer', 'enum': [1, 2, 3]}
COMMANDS = {
    'flight_prepare': 'PREPARE', 'flight_ascend': 'ASCEND',
    'flight_depart': 'DEPART', 'formation_front': 'FORM_FRONT',
    'formation_vertical': 'FORM_VERTICAL', 'formation_origin': 'FORM_ORIGIN',
    'flight_stop': 'STOP',
}
SKILLS = {
    'flight_prepare': {'title': '预设准备', 'description': '主仓库预设脚本准备：地面自动起飞，到本次起飞点以上约1米。', 'fields': {}},
    'flight_ascend': {'title': '预设升高', 'description': '主仓库预设脚本升高：准备完成后再上升1米。', 'fields': {}},
    'flight_depart': {'title': '预设出发', 'description': '主仓库固定场地出发，按role机号1/2/3到固定站位，场地航向33度、高7米；必须明确role，不是任意地点前进。', 'fields': {'role': ROLE}, 'required': ['role']},
    'formation_front': {'title': '预设前后变阵', 'description': '主仓库出发完成后的固定前后变阵，沿用出发锁定的机号。', 'fields': {'role': ROLE}},
    'formation_vertical': {'title': '预设上下变阵', 'description': '主仓库固定前后队形转上下错位队形，5米偏移；不是通用formation的vertical。', 'fields': {'role': ROLE}},
    'formation_origin': {'title': '预设归位', 'description': '主仓库固定上下队形回到出发完成后的初始编队站位；不是返航或降落。', 'fields': {'role': ROLE}},
    'flight_stop': {'title': '预设停止', 'description': '中断主仓库飞行脚本并请求制动悬停；不降落，不是visual_stop。', 'fields': {}},
}


def call_nodes():
    return call_nodes_for(SKILLS)


def valid_call(step):
    return valid_catalog_call(SKILLS, step)


def planner_prompt():
    rows = ['主仓库预设脚本也用 {"skill":"名称","args":{参数}}；只在用户明确要求这些预设流程时使用，不自动串联准备、升高或出发。普通起飞仍用takeoff。出发的role必须来自用户指定机号，缺少时返回空steps等待补充。']
    rows.extend(name + '：' + spec['description'] for name, spec in SKILLS.items())
    rows.extend([
        '例：1号执行预设出发 → {"steps":[{"skill":"flight_depart","args":{"role":1},"ids":[1]}]}',
        '例：执行预设准备 → {"steps":[{"skill":"flight_prepare","args":{}}]}',
        '预设脚本的停止用flight_stop；停止跟踪用visual_stop；普通悬停用hover。',
    ])
    return '\n'.join(rows)
