"""Fleet skills use existing PTP/EXEC/STAT/TRACK_STOP, never a second flight loop."""
import copy
import math
import threading
import time
import uuid

from .swarm import SHAPES, build_group, escort_group
from .upstream import SkillError


def valid_group(step):
    if not isinstance(step, dict) or step.get('op') not in ('formation', 'escort'):
        raise SkillError('invalid_group')
    if set(step) - {'op', 'ids', 'leader', 'spacing', 'shape', 'side'}:
        raise SkillError('invalid_group')
    ids, leader = step.get('ids'), step.get('leader')
    if (not isinstance(ids, list) or not ids or any(type(i) is not int or i not in (1, 2, 3) for i in ids)
            or len(set(ids)) != len(ids) or type(leader) is not int or leader not in (1, 2, 3)):
        raise SkillError('invalid_group')
    spacing = step.get('spacing', 4)
    if type(spacing) not in (int, float) or not 3 <= spacing <= 12:
        raise SkillError('invalid_spacing')
    if step['op'] == 'formation':
        if leader not in ids or len(ids) < 2 or step.get('shape') not in SHAPES or 'side' in step:
            raise SkillError('invalid_group')
    elif leader in ids or 'shape' in step or step.get('side', 'both') not in ('left', 'right', 'both'):
        raise SkillError('invalid_group')
    elif len(ids) > 2 or len(ids) > 1 and step.get('side', 'both') != 'both':
        raise SkillError('invalid_group')
    return copy.deepcopy(step)


def xyz(p, origin):
    return [(p['lon']-origin['lon'])*111320*math.cos(math.radians(origin['lat'])),
            (p['lat']-origin['lat'])*111320, p['absolute']-origin['absolute']]


def segment_distance(a, b, c, d):
    """Minimum 3D separation over two complete paths, including stationary aircraft."""
    sub = lambda x, y: [i-j for i, j in zip(x, y)]
    dot = lambda x, y: sum(i*j for i, j in zip(x, y))
    u, v, w = sub(b, a), sub(d, c), sub(a, c)
    aa, bb, cc, dd, ee = dot(u, u), dot(u, v), dot(v, v), dot(u, w), dot(v, w)
    clamp = lambda x: max(0, min(1, x))
    candidates = [(0, clamp(ee/cc) if cc else 0),
                  (1, clamp((ee+bb)/cc) if cc else 0),
                  (clamp(-dd/aa) if aa else 0, 0),
                  (clamp((bb-dd)/aa) if aa else 0, 1)]
    determinant = aa*cc-bb*bb
    if determinant > 1e-10:
        s, t = (bb*ee-cc*dd)/determinant, (aa*ee-bb*dd)/determinant
        if 0 <= s <= 1 and 0 <= t <= 1:
            candidates.append((s, t))
    return min(math.sqrt(sum((w[i]+s*u[i]-t*v[i])**2 for i in range(3))) for s, t in candidates)


class FleetRuntime:
    def __init__(self, clients):
        self.clients = clients
        self.lock = threading.RLock()
        self.group = None
        self.lease = None
        self.deadline = 0
        self.thread = None
        self.state = {'status': 'idle'}
        self.cancel = threading.Event()
        self.preempted = False

    def preview(self, step):
        try:
            if isinstance(step, list):
                if not 1 <= len(step) <= 2 or any(valid_group(s)['op'] != 'escort' for s in step):
                    raise SkillError('invalid_group')
                group = escort_group(None, step)
            else:
                step = valid_group(step)
                group = (escort_group(self.group, [step]) if step['op'] == 'escort' else build_group(step))
        except (ValueError, KeyError) as error:
            raise SkillError('invalid_group', str(error)) from None
        members = {group['leader'], *group['followers']}
        if not members <= self.clients.keys():
            raise SkillError('aircraft_not_bound')
        samples = {i: client.telemetry() for i, client in self.clients.items()}
        origin = samples[group['leader']]
        targets = {}
        for child in group['followers']:
            parent_id = group.get('parents', {}).get(str(child), group['leader'])
            ref = samples[parent_id]
            forward, left, up = group['offsets'][str(child)]
            heading = math.radians(ref['yaw'])
            north = forward*math.cos(heading)+left*math.sin(heading)
            east = forward*math.sin(heading)-left*math.cos(heading)
            targets[child] = dict(lat=ref['lat']+north/111320,
                                  lon=ref['lon']+east/(111320*math.cos(math.radians(ref['lat']))),
                                  absolute=ref['absolute']+up, yaw=ref['yaw'])
        routes = {}
        for i, target in targets.items():
            start = samples[i]
            relative = target['absolute']-start['ground']
            if not 1 - 1e-6 <= relative <= 20 + 1e-6 or math.dist(xyz(start, origin), xyz(target, origin)) > 40 + 1e-6:
                raise SkillError('fleet_target_out_of_bounds')
            # Change altitude before traversing, so vertical formation doesn't fly through its leader.
            corner = {**start, 'absolute': target['absolute']}
            routes[i] = [start, corner, {**target, 'relative': relative}]
        paths = {i: [xyz(p, origin) for p in routes.get(i, [s, s])]
                 for i, s in samples.items()}
        for i, path in paths.items():
            for j, other in paths.items():
                if i >= j:
                    continue
                if any(segment_distance(a, b, c, d) < 2.0
                       for a, b in zip(path, path[1:]) for c, d in zip(other, other[1:])):
                    raise SkillError('fleet_paths_too_close', '航迹交叉或距其他飞机不足2米，请先调整站位。')
        return {'group': group, 'routes': routes, 'samples': samples}

    def start(self, step):
        with self.lock:
            if self.thread and self.thread.is_alive():
                raise SkillError('fleet_busy', '请先停止当前协同任务。')
            plan = self.preview(step)
            self.group = plan['group']
            self.lease = uuid.uuid4().hex
            self.deadline = time.monotonic()+3
            self.cancel.clear()
            self.preempted = False
            self.state = {'status': 'accepted', 'group': self.group, 'error': None}
            self.thread = threading.Thread(target=self._run, args=(step,), daemon=True)
            self.thread.start()
            return dict(accepted=True, completed=False, lease_id=self.lease)

    def heartbeat(self, lease):
        with self.lock:
            if lease != self.lease or self.cancel.is_set() or time.monotonic() >= self.deadline:
                raise SkillError('lease_expired')
            self.deadline = time.monotonic()+3
        return {'renewed': True}

    def _guard(self):
        if self.cancel.is_set() or time.monotonic() >= self.deadline:
            raise SkillError('fleet_lease_expired')

    def _run(self, step):
        active = {}
        holding = set()
        state_lock = threading.Lock()
        preview_lock = threading.Lock()
        errors = []

        followers = []

        def update_state():
            with state_lock:
                all_holding = bool(followers) and len(holding) == len(followers) and not active
                self.state = {'status': 'holding' if all_holding else 'running', 'group': self.group, 'error': None}

        def follower_loop(i):
            just_finished = False
            try:
                while not self.cancel.is_set():
                    self._guard()
                    client = self.clients[i]
                    with state_lock:
                        current_track = active.get(i)
                    if current_track is not None:
                        reply = client.request('STAT')
                        if len(reply) < 2 or reply[1] != current_track:
                            self.preempted = True
                            raise SkillError('fleet_task_changed')
                        if reply[0] in ('RUN', 'RETURN'):
                            self.cancel.wait(.025)
                            continue
                        if reply[0] != 'DONE':
                            raise SkillError('fleet_track_failed')
                        with state_lock:
                            active.pop(i, None)
                        just_finished = True

                    with preview_lock:
                        plan = self.preview(step)
                    route = plan['routes'].get(i)
                    if not route or math.dist(xyz(route[0], route[0]), xyz(route[-1], route[0])) < .5:
                        with state_lock:
                            holding.add(i)
                        update_state()
                        just_finished = False
                        self.cancel.wait(.15)
                        continue

                    with state_lock:
                        holding.discard(i)
                    if not just_finished:
                        reply = client.request('STAT')
                        if not reply or reply[0] not in ('IDLE', 'DONE', 'ABORT'):
                            raise SkillError('aircraft_busy')
                    just_finished = False

                    # Submit the complete collision-checked route directly for smooth continuous flight.
                    waypoints = [route[0]]
                    for pt in route[1:]:
                        if math.dist(xyz(waypoints[-1], waypoints[-1]), xyz(pt, waypoints[-1])) > .15:
                            waypoints.append(pt)
                    if len(waypoints) < 2:
                        waypoints.append(route[-1])
                    name = 'sk_'+self.lease[:12]+'_'+str(i)
                    client.request('PUT', name, len(waypoints))
                    for index, point in enumerate(waypoints, 1):
                        self._guard()
                        height = point['absolute']-plan['samples'][i]['ground']
                        client.request('PTP', name, index, format(point['lat'], '.9f'),
                                       format(point['lon'], '.9f'), format(height, '.3f'), -15, 0,
                                       format(route[-1]['yaw'], '.1f'), 0, 2)
                    if client.request('PTE', name, 'FORCE') != ['IMPORTED']:
                        raise SkillError('track_import_unconfirmed')
                    self._guard()
                    with state_lock:
                        active[i] = name  # An EXEC timeout may still mean the route was accepted.
                    receipt = client.request('EXEC', name, 1, 1)
                    if len(receipt) < 3:
                        raise SkillError('track_execution_unconfirmed')
                    update_state()
                    self.cancel.wait(.025)
            except Exception as exc:
                with state_lock:
                    errors.append(exc)
                self.cancel.set()

        try:
            self._guard()
            initial = self.preview(step)
            followers[:] = list(initial['routes'].keys())
            threads = [threading.Thread(target=follower_loop, args=(i,), daemon=True) for i in followers]
            for t in threads:
                t.start()
            while any(t.is_alive() for t in threads):
                if time.monotonic() >= self.deadline:
                    with state_lock:
                        if not errors:
                            errors.append(SkillError('fleet_lease_expired'))
                    self.cancel.set()
                    break
                self.cancel.wait(.1)
            for t in threads:
                t.join(timeout=2)
            if errors:
                raise errors[0]
        except Exception as error:
            self.cancel.set()
            self.state = {'status': 'stopped' if isinstance(error, SkillError) and error.code == 'fleet_lease_expired'
                          else 'failed', 'error': str(error), 'group': self.group}
        finally:
            errors = {}
            with state_lock:
                remaining = list(active)
            for i in ([] if self.preempted else remaining):
                try:
                    self.clients[i].request('TRACK_STOP')
                except SkillError as error:
                    errors[i] = error.code
            if errors:
                self.state['stop_unconfirmed'] = errors
            self.lease = None
            self.group = None

    def preempt(self):
        """A manual command takes ownership; never send a late stop over that command."""
        self.preempted = True
        self.cancel.set()
        return {'accepted': True, 'completed': False}

    def stop(self):
        self.cancel.set()
        if self.thread and self.thread is not threading.current_thread():
            self.thread.join(timeout=8)
        if self.thread and self.thread.is_alive():
            raise SkillError('stop_pending')
        return copy.deepcopy(self.state)
