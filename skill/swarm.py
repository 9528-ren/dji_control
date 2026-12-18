"""多机协同技能：编队与伴飞几何定义。

机体系坐标轴为前向（+X）、左向（+Y）、上向（+Z）。
"""
import math

ID = dict(type='integer', enum=[1, 2, 3])
IDS = dict(type='array', items=ID, minItems=1, maxItems=3)
NUMBER = dict(type='number')
SPACING = dict(type='number', minimum=3, maximum=12, default=4)
SHAPES = ('triangle', 'line', 'column', 'v', 'vertical')


def tool(name, description, required=(), **fields):
    schema = dict(type='object', properties=dict(ids=IDS, **fields),
                  required=['ids', *required], additionalProperties=False)
    return dict(type='function', function=dict(name=name, description=description, parameters=schema))


class Formation:
    spec = tool(
        'formation',
        '编队。ids含领机和僚机，triangle三角、line横队、column纵队、v人字、vertical上下。上下编队领机居中，其余ids依次为上机、下机，spacing为高度差米。',
        ('leader', 'shape'),
        leader=ID,
        shape=dict(type='string', enum=list(SHAPES)),
        spacing=SPACING,
    )

    @staticmethod
    def slots(step):
        d = step.get('spacing', 4)
        return {
            'triangle': [(-math.sqrt(3) * d / 2, d / 2), (-math.sqrt(3) * d / 2, -d / 2)],
            'v': [(-d, d / 2), (-d, -d / 2)],
            'line': [(0, d), (0, -d)],
            'column': [(-d, 0), (-2 * d, 0)],
            'vertical': [(0, 0, d), (0, 0, -d)],
        }[step['shape']]


class Escort:
    spec = tool(
        'escort',
        '新增或修改伴飞关系。ids仅列本次新增的跟随者，leader是直接被跟随者，也可以是另一架僚机。不同leader分别调用一次。left为机头左侧，right为右侧，默认4米。',
        ('leader',),
        leader=ID,
        spacing=SPACING,
        side=dict(type='string', enum=['left', 'right', 'both']),
    )

    @staticmethod
    def slots(step):
        d = step.get('spacing', 4)
        side = step.get('side', 'both')
        if side not in ('left', 'right', 'both') or (side != 'both' and len(step['ids']) > 1):
            raise ValueError('单侧伴飞只支持一架僚机。')
        return [(0, -d)] if side == 'right' else [(0, d), (0, -d)]


GROUP_SKILLS = {'formation': Formation, 'escort': Escort}


def rotate(vector, yaw):
    x, y, z = vector
    c, s = math.cos(yaw), math.sin(yaw)
    return [c * x - s * y, s * x + c * y, z]


def build_group(step):
    mode, ids = step['op'], step['ids']
    leader = step.get('leader', ids[0] if mode == 'formation' else 1)
    followers = [i for i in ids if i != leader]
    slots = GROUP_SKILLS[mode].slots(step)
    return dict(
        mode=mode,
        leader=leader,
        followers=followers,
        spacing=step.get('spacing', 4),
        shape=step.get('shape', 'flank'),
        frame='body',
        offsets={str(i): list(slots[j]) if len(slots[j]) == 3 else [*slots[j], 0]
                 for j, i in enumerate(followers)},
    )


def goals(group, position, yaw):
    return {
        int(i): [a + b for a, b in zip(position, rotate(offset, yaw))]
        for i, offset in group.get('root_offsets', group['offsets']).items()
    }


def parent(group, child):
    return group.get('parents', {}).get(str(child), group['leader'])


def live_goals(group, drones):
    targets = {}
    for child in group['followers']:
        ref = drones[parent(group, child)]
        delta = rotate(group['offsets'][str(child)], ref['yaw'])
        targets[child] = [a + b for a, b in zip(ref['position'], delta)]
    return targets


def escort_group(current, steps):
    """在修改任何实时目标前先合并整批伴飞关系，确保每架僚机最多只有一条入边。"""
    parents, offsets = {}, {}
    if current and current['mode'] == 'escort':
        parents = {str(i): parent(current, i) for i in current['followers']}
        offsets.update(current['offsets'])
    changed = set()
    for step in steps:
        leader = step['leader']
        for child, slot in zip(step['ids'], Escort.slots(step)):
            if child in changed:
                raise ValueError('同一架飞机不能同时指定多个伴飞位置。')
            changed.add(child)
            parents[str(child)] = leader
            offsets[str(child)] = [*slot, 0]

    # 仅在做最终几何校验时累加偏移，实时跟随直接基于各自父机的实时遥测。
    absolute = {}
    roots = set()
    for child in parents:
        i, seen, lateral = int(child), set(), 0
        while str(i) in parents:
            if i in seen:
                raise ValueError('伴飞关系形成闭环，已保留原关系。')
            seen.add(i)
            lateral += offsets[str(i)][1]
            i = parents[str(i)]
        roots.add(i)
        absolute[child] = [0, lateral, 0]
    slots = [0] + [v[1] for v in absolute.values()]
    if any(abs(a - b) < 1.5 for j, a in enumerate(slots) for b in slots[j + 1:]):
        raise ValueError('伴飞站位重叠或间距过小，已保留原关系。')
    if len(roots) != 1:
        raise ValueError('伴飞关系缺少唯一根领机。')
    return dict(
        mode='escort',
        leader=roots.pop(),
        followers=list(map(int, parents)),
        parents=parents,
        offsets=offsets,
        root_offsets=absolute,
        frame='body',
        shape='flank',
        spacing=steps[-1].get('spacing', 4),
    )
