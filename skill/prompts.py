"""单机、视觉、M4E 与多机编队规划器的统一提示词定义。"""
from pathlib import Path


_PROMPT_ROOT = Path(__file__).resolve().parents[1] / "prompts"


def _load_prompt(filename):
    return (_PROMPT_ROOT / filename).read_text(encoding="utf-8")


def execution_prompt():
    """Only the thirteen skills supported by the current execution service."""
    return SWARM_BASIC_PROMPT + '\n' + _load_prompt('skill-system.txt')


def load_system_prompt(filename=None):
    """Load a configured prompt file under prompts/, falling back to execution_prompt()."""
    if not filename:
        return execution_prompt()
    project_root = _PROMPT_ROOT.parent.resolve()
    target = Path(filename)
    path = (target if target.is_absolute() else project_root / target).resolve()
    if not path.is_relative_to(_PROMPT_ROOT.resolve()) or not path.is_file():
        raise ValueError(f'Invalid system_prompt_file: {filename}')
    return path.read_text(encoding="utf-8").strip()


from .visual_catalog import SKILLS as VISUAL_SKILL_SPECS
from .preset_catalog import planner_prompt as preset_planner_prompt


# ---------------------------------------------------------------------------
# 1. 单机紧凑飞行与视觉技能提示词（M400 与多机基础共用）
# ---------------------------------------------------------------------------
BASIC_PROMPT = _load_prompt('basic-prompt.txt')


# ---------------------------------------------------------------------------
# 2. 多机编队与伴飞提示词（独立编队模式 / 组合模式）
# ---------------------------------------------------------------------------
GROUP_HEADER = _load_prompt('group-header.txt')

GROUP_RULES = _load_prompt('group-rules.txt')

GROUP_PROMPT = "\n" + GROUP_HEADER + "\n" + GROUP_RULES + "\n"

SWARM_PROMPT_ADDENDUM = _load_prompt('swarm-prompt-addendum.txt')

DEVICE_PROMPT = BASIC_PROMPT.rstrip() + "\n" + preset_planner_prompt() + "\n"
SWARM_BASIC_PROMPT = (
    DEVICE_PROMPT + GROUP_RULES + "\n" + SWARM_PROMPT_ADDENDUM + "\n"
)


# ---------------------------------------------------------------------------
# 3. 视觉技能规划提示词片段（供 M400 完整规划器与视觉目录复用）
# ---------------------------------------------------------------------------
def visual_planner_prompt(skills=None):
    catalog = VISUAL_SKILL_SPECS if skills is None else skills
    rows = [
        '人员识别、跟踪、侦察和停止视觉任务使用技能节点 {"skill":"名称","args":{参数}}。技能节点放在 steps 中。仅填写原话明确给出的参数，不猜编号、方位、速度或画面比例。'
    ]
    rows += [
        name + "：" + spec["description"] + " 可用参数：" + ",".join(spec["fields"])
        for name, spec in catalog.items()
    ]
    rows += [
        '原话：开启人员识别\n计划：{"steps":[{"skill":"person_detect","args":{"enabled":true}}]}',
        '原话：关闭人员识别\n计划：{"steps":[{"skill":"person_detect","args":{"enabled":false}}]}',
        '原话：跟踪目标编号3\n计划：{"steps":[{"skill":"person_follow","args":{"target_id":3}}]}',
        '原话：向北侦察人员\n计划：{"steps":[{"skill":"directional_recon","args":{"heading_deg":0}}]}',
        '原话：停止跟踪\n计划：{"steps":[{"skill":"visual_stop","args":{}}]}',
    ]
    return "\n".join(rows)


# ---------------------------------------------------------------------------
# 4. M400 完整结构化规划提示词（支持条件、循环与重试反馈）
# ---------------------------------------------------------------------------
M400_SCOPE_RULES = _load_prompt('m400-scope-rules.txt')

M400_SQUARE_EXAMPLE = _load_prompt('m400-square-example.txt')

M400_COMPACT_PROMPT_TEMPLATE = _load_prompt('m400-compact-prompt-template.txt')

M400_RETRY_FEEDBACK = _load_prompt('m400-retry-feedback.txt')


def build_m400_compact_prompt(actions_text, visual_prompt=None):
    body = M400_COMPACT_PROMPT_TEMPLATE.replace("__ACTIONS__", actions_text)
    visual = visual_planner_prompt() if visual_prompt is None else visual_prompt
    return M400_SCOPE_RULES + "\n" + body + M400_SQUARE_EXAMPLE + "\n" + visual


# ---------------------------------------------------------------------------
# 5. M4E 巡检动作标签规划提示词
# ---------------------------------------------------------------------------
M4E_COMPACT_PROMPT = _load_prompt('m4e-compact-prompt.txt')

M4E_ARRIVAL_PROMPT = _load_prompt('m4e-arrival-prompt.txt')


# ---------------------------------------------------------------------------
# 6. 语音起降直接意图分类提示词（M400 与 M4E 共用）
# ---------------------------------------------------------------------------
INTENT_PROMPT = _load_prompt('intent-prompt.txt')

BENCH_INTENT_PROMPT_ADDENDUM = _load_prompt('bench-intent-prompt-addendum.txt')

BENCH_SEQUENCE_PROMPT_ADDENDUM = _load_prompt('bench-sequence-prompt-addendum.txt')
