"""Sequential execution of an immutable, operator-confirmed model plan."""
import copy
import math
import threading
import time
import uuid

from .command_params import DIRECTION_VECTORS, GROUND_DIRECTION_VECTORS
from .planner import units, validate_steps
from .preset_catalog import SKILLS as PRESETS
from .upstream import SkillError


TERMINAL = ('completed', 'failed', 'cancelled', 'preempted')


class PlanExecution:
    def __init__(self, session, steps, bindings, session_id, *, stage_timeout=120):
        self.session, self.session_id = session, session_id
        self.steps = validate_steps({'steps': steps})
        self.bindings = dict(bindings)
        self.stage_timeout = stage_timeout
        self.lock = threading.RLock()
        self.cancel_event = threading.Event()
        self.preempted = False
        self.deadline = time.monotonic()+3
        self.visual = {}
        self.fleet_lease = None
        self.current_presets = set()
        self.active_tracks = set()
        self.return_home_active = False
        self.state = {'status': 'running', 'index': 0, 'steps': self.steps, 'receipts': [], 'error': None, 'return_home_active': False}
        self.thread = threading.Thread(target=self._run, daemon=True)

    def start(self):
        self.thread.start()

    @property
    def in_return_home(self):
        with self.lock:
            return self.return_home_active and self.state['status'] not in TERMINAL

    def snapshot(self):
        with self.lock:
            result = copy.deepcopy(self.state)
            result['return_home_active'] = self.return_home_active
            result['leader'] = self.session.fleet.group['leader'] if self.fleet_lease and self.session.fleet.group else None
            result['fleet_status'] = self.session.fleet.state.get('status') if self.fleet_lease else None
            return result

    def guard(self):
        if self.return_home_active:
            # Highest priority: never interrupt an in-progress return_home due to cancel or lease hiccups.
            return
        if self.cancel_event.is_set():
            raise SkillError('plan_cancelled')
        if time.monotonic() >= self.deadline:
            raise SkillError('plan_lease_expired')
        with self.session.lock:
            if any(self.session.bindings.get(i, {}).get('id') != binding for i, binding in self.bindings.items()):
                raise SkillError('binding_changed')

    def heartbeat(self):
        self.guard()
        self.deadline = time.monotonic()+3
        with self.lock:
            visual = list(self.visual.items())
            lease = self.fleet_lease
        try:
            for aircraft, token in visual:
                self.session.runtimes[aircraft].heartbeat(self.session_id, token)
            if lease:
                self.session.fleet.heartbeat(lease)
        except SkillError:
            self.cancel_event.set()
            raise
        return {'renewed': True}

    def cancel(self, *, preempt=False):
        with self.lock:
            if self.state['status'] in TERMINAL:
                return self.snapshot()
            if self.return_home_active:
                raise SkillError('return_home_protected', '返航任务优先级最高，执行期间不可被其他任务打断。')
        self.preempted = preempt
        if preempt:
            self.session.fleet.preempt()
        self.cancel_event.set()
        return {'accepted': True, 'completed': False}

    def _receipt(self, step, receipt, status):
        with self.lock:
            self.state['receipts'].append({'step': copy.deepcopy(step), 'receipt': receipt, 'status': status})
            return len(self.state['receipts']) - 1

    def _update_receipt(self, idx, receipt, status):
        with self.lock:
            self.state['receipts'][idx].update(receipt=receipt, status=status)

    def _wait_preset(self, aircraft, receipt, name):
        wanted = {'flight_prepare': 'PREPARED', 'flight_ascend': 'READY', 'flight_stop': 'HELD'}.get(name, 'COMPLETE')
        deadline = time.monotonic()+self.stage_timeout
        while True:
            self.guard()
            if receipt.get('stage') == 'FAILED' or not receipt.get('accepted'):
                raise SkillError('preset_failed', receipt.get('detail', ''))
            if receipt.get('stage') == wanted:
                return receipt
            if time.monotonic() >= deadline:
                raise SkillError('preset_timeout', '等待机载阶段完成超时，后续动作已取消。')
            self.cancel_event.wait(.25)
            self.guard()
            received = self.session.runtimes[aircraft].preset.status()
            if received.get('request_id') != receipt['request_id']:
                self.preempted = True
                raise SkillError('voice_request_mismatch')
            receipt = received

    def _wait_detection(self, aircraft, enabled=True):
        deadline = time.monotonic()+10
        client = self.session.clients[aircraft]
        while time.monotonic() < deadline:
            self.guard()
            status = self.session.runtimes[aircraft].vision.status()
            snapshot = client.snapshot()
            if not enabled and not status['running'] and not status['inference']:
                return
            if (enabled and status['running'] and status['inference'] and snapshot
                    and snapshot.epoch == status['epoch'] and snapshot.fresh(time.monotonic())):
                return
            self.cancel_event.wait(.2)
        raise SkillError('detection_timeout', '检测未就绪，后续技能已取消。')

    def _wait_visual_stop(self, aircraft):
        deadline = time.monotonic()+10
        while time.monotonic()<deadline:
            self.guard()
            status = self.session.runtimes[aircraft].vision.status()
            if not status['running'] and not status['following']:
                return
            self.cancel_event.wait(.2)
        raise SkillError('visual_stop_timeout', '未确认视觉任务停止，后续步骤已取消。')

    def _wait_telemetry(self, aircraft, timeout=3.0):
        client = self.session.clients[aircraft]
        deadline = time.monotonic() + timeout
        last_error = None
        while time.monotonic() < deadline:
            self.guard()
            try:
                return client.telemetry()
            except SkillError as error:
                last_error = error
                self.cancel_event.wait(.2)
        raise last_error or SkillError('fresh_fleet_navigation_required', '等待飞机实时位置与姿态遥测超时。')

    def _wait_flight_state(self, aircraft, wanted_state, timeout):
        client = self.session.clients[aircraft]
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            self.guard()
            state = client.flight_state()
            if state is not None and state[0] == wanted_state and state[1] <= 3.0:
                return
            self.cancel_event.wait(.2)
        raise SkillError('flight_state_timeout', '等待飞行状态切换超时，后续动作已取消。')

    def _fly_waypoint(self, aircraft, start, lat, lon, rel_height, yaw, speed=2):
        client = self.session.clients[aircraft]
        name = 'act_' + uuid.uuid4().hex[:10] + '_' + str(aircraft)
        client.request('PUT', name, 2)
        points = [
            (start['lat'], start['lon'], start['relative'], start['yaw']),
            (lat, lon, rel_height, yaw),
        ]
        for idx, (plat, plon, palt, pyaw) in enumerate(points, 1):
            self.guard()
            client.request('PTP', name, idx, format(plat, '.9f'), format(plon, '.9f'),
                           format(palt, '.3f'), -15, 0, format(pyaw, '.1f'), 0, speed)
        if client.request('PTE', name, 'FORCE') != ['IMPORTED']:
            raise SkillError('track_import_unconfirmed')
        self.guard()
        with self.lock:
            self.active_tracks.add(aircraft)
        try:
            receipt = client.request('EXEC', name, 1, 1)
            if len(receipt) < 3:
                raise SkillError('track_execution_unconfirmed')
            deadline = time.monotonic() + self.stage_timeout
            while True:
                self.guard()
                if time.monotonic() >= deadline:
                    raise SkillError('action_timeout', '等待基础飞行动作完成超时，后续动作已取消。')
                reply = client.request('STAT')
                if len(reply) >= 2 and reply[1] and reply[1] != name:
                    self.preempted = True
                    raise SkillError('flight_task_changed')
                if reply and reply[0] == 'DONE':
                    return {'accepted': True, 'completed': True, 'track': name,
                            'target': {'lat': lat, 'lon': lon, 'relative': round(rel_height, 2), 'yaw': round(yaw, 1)}}
                if reply and reply[0] not in ('RUN', 'RETURN'):
                    raise SkillError('action_track_failed', f'航迹执行异常终止：{reply[0]}')
                self.cancel_event.wait(.2)
        finally:
            with self.lock:
                self.active_tracks.discard(aircraft)

    def _run_action_for_aircraft(self, aircraft, action, params):
        client = self.session.clients[aircraft]
        if action == 'takeoff':
            target_h = params.get('target_height_m')
            state = client.flight_state()
            already_airborne = state is not None and state[0] == 2 and state[1] <= 3.0
            if not already_airborne:
                client.send_raw('TAKEOFF')
                self._wait_flight_state(aircraft, 2, min(self.stage_timeout, 30))
            if target_h is not None:
                pose = self._wait_telemetry(aircraft)
                if abs(pose['relative'] - float(target_h)) > 0.3:
                    return self._fly_waypoint(aircraft, pose, pose['lat'], pose['lon'], float(target_h), pose['yaw'], speed=2)
            return {'accepted': True, 'completed': True, 'action': 'takeoff',
                    'target_height_m': float(target_h) if target_h is not None else None}
        if action == 'land':
            client.send_raw('LANDING')
            self._wait_flight_state(aircraft, 0, min(self.stage_timeout, 45))
            return {'accepted': True, 'completed': True, 'action': 'land'}
        if action == 'return_home':
            # Highest priority: preempt any competing fleet, visual, or track tasks before RTH.
            try:
                self.session.fleet.preempt()
            except Exception:
                pass
            with self.lock:
                self.fleet_lease = None
                self.visual.pop(aircraft, None)
                self.current_presets.discard(aircraft)
                self.active_tracks.discard(aircraft)
            for stop_verb in ('TRACK_STOP', 'FOLLOW_STOP', 'FOLLOW_DETECT_STOP'):
                try:
                    client.request(stop_verb)
                except Exception:
                    pass
            client.send_raw('GO_HOME')
            self._wait_flight_state(aircraft, 0, min(self.stage_timeout, 60))
            return {'accepted': True, 'completed': True, 'action': 'return_home'}
        if action in ('hover', 'wait'):
            duration = float(params.get('duration_s', 2.0))
            deadline = time.monotonic() + duration
            while time.monotonic() < deadline:
                self.guard()
                self.cancel_event.wait(min(.2, max(0.0, deadline - time.monotonic())))
            return {'accepted': True, 'completed': True, 'action': action, 'duration_s': duration}
        if action == 'relative_move':
            pose = self._wait_telemetry(aircraft)
            direction = params['direction']
            distance = float(params['distance_m'])
            if direction in DIRECTION_VECTORS:
                fwd, left, up = (v * distance for v in DIRECTION_VECTORS[direction])
                heading = math.radians(pose['yaw'])
                north = fwd * math.cos(heading) + left * math.sin(heading)
                east = fwd * math.sin(heading) - left * math.cos(heading)
            else:
                north, east, up = (v * distance for v in GROUND_DIRECTION_VECTORS[direction])
            target_lat = pose['lat'] + north / 111320.0
            target_lon = pose['lon'] + east / (111320.0 * math.cos(math.radians(pose['lat'])))
            target_rel = pose['relative'] + up
            if not 1.0 <= target_rel <= 50.0:
                raise SkillError('target_height_out_of_bounds', '目标相对高度超出安全范围（1–50米）。')
            return self._fly_waypoint(aircraft, pose, target_lat, target_lon, target_rel, pose['yaw'], speed=2)
        if action == 'rotate':
            pose = self._wait_telemetry(aircraft)
            if 'heading_deg' in params:
                target_yaw = float(params['heading_deg']) % 360.0
            else:
                angle = float(params.get('angle_deg', 90.0))
                delta = angle if params.get('direction', 'right') == 'right' else -angle
                target_yaw = (pose['yaw'] + delta) % 360.0
            return self._fly_waypoint(aircraft, pose, pose['lat'], pose['lon'], pose['relative'], target_yaw, speed=2)
        raise SkillError('invalid_model_skill', f'不支持的动作：{action}')

    def _run_parallel_aircraft(self, ids, worker):
        if len(ids) == 1:
            return {str(ids[0]): worker(ids[0])}
        results, errors = {}, []
        lock = threading.Lock()

        def run_one(aircraft):
            try:
                res = worker(aircraft)
                with lock:
                    results[str(aircraft)] = res
            except Exception as exc:
                with lock:
                    errors.append(exc)

        threads = [threading.Thread(target=run_one, args=(i,), daemon=True) for i in ids]
        for t in threads:
            t.start()
        for t in threads:
            t.join()
        if errors:
            raise errors[0]
        return results

    def _run_single_skill(self, unit, aircraft):
        name = unit['skill']
        if name == 'flight_stop':
            if self.fleet_lease or (self.session.fleet.thread and self.session.fleet.thread.is_alive()):
                try:
                    self.session.fleet.stop()
                except SkillError:
                    pass
                self.fleet_lease = None
            with self.lock:
                self.visual.pop(aircraft, None)
        elif name == 'visual_stop' or name == 'person_detect' and unit['args'].get('enabled') is False:
            with self.lock:
                self.visual.pop(aircraft, None)
        self.guard()
        runtime = self.session.runtimes[aircraft]
        if name in PRESETS:
            with self.lock:
                self.current_presets.add(aircraft)
        call = {**unit, 'ids': [aircraft]}
        receipt = runtime.execute(call, session_id=self.session_id)
        try:
            if name in PRESETS:
                receipt = self._wait_preset(aircraft, receipt, name)
            elif name == 'person_detect':
                self._wait_detection(aircraft, unit['args'].get('enabled', True))
                receipt = {**receipt, 'completed': True, 'observed': True}
            elif name == 'visual_stop':
                self._wait_visual_stop(aircraft)
                receipt = {**receipt, 'completed': True, 'observed': True}
        finally:
            if name in PRESETS:
                with self.lock:
                    self.current_presets.discard(aircraft)
        if receipt.get('lease_id'):
            with self.lock:
                self.visual[aircraft] = receipt['lease_id']
        return receipt

    def _run(self):
        try:
            sequence = units(self.steps)
            for index, unit in enumerate(sequence):
                self.guard()
                with self.lock:
                    self.state['index'] = index
                if isinstance(unit, list) or 'op' in unit:
                    self.guard()
                    receipt = self.session.fleet.start(unit)
                    with self.lock:
                        self.fleet_lease = receipt['lease_id']
                    self._receipt(unit, receipt, 'active')
                    if index == len(sequence)-1:
                        break
                    deadline = time.monotonic()+self.stage_timeout
                    while self.session.fleet.state['status'] != 'holding':
                        self.guard()
                        if self.session.fleet.state['status'] in ('failed', 'stopped') or time.monotonic() >= deadline:
                            raise SkillError('fleet_failed')
                        self.cancel_event.wait(.2)
                    self.session.fleet.stop()
                    self.fleet_lease = None
                    continue
                if 'action' in unit:
                    action = unit['action']
                    params = unit.get('params') or {}
                    ids = unit['ids']
                    if action == 'return_home':
                        with self.lock:
                            self.return_home_active = True
                            self.state['return_home_active'] = True
                    idx = self._receipt(unit, {'accepted': True, 'completed': False}, 'accepted')
                    try:
                        per_aircraft = self._run_parallel_aircraft(
                            ids, lambda i: self._run_action_for_aircraft(i, action, params)
                        )
                    finally:
                        if action == 'return_home':
                            with self.lock:
                                self.return_home_active = False
                                self.state['return_home_active'] = False
                    receipt = per_aircraft[str(ids[0])] if len(ids) == 1 else {'accepted': True, 'completed': True, 'aircraft': per_aircraft}
                    self._update_receipt(idx, receipt, 'completed')
                    continue
                ids = unit['ids']
                idx = self._receipt(unit, {'accepted': True, 'completed': False}, 'accepted')
                per_aircraft = self._run_parallel_aircraft(ids, lambda i: self._run_single_skill(unit, i))
                if len(ids) == 1:
                    receipt = per_aircraft[str(ids[0])]
                    status = 'active' if receipt.get('lease_id') else 'completed' if receipt.get('completed') else 'accepted'
                else:
                    any_active = any(r.get('lease_id') for r in per_aircraft.values())
                    all_done = all(r.get('completed') for r in per_aircraft.values())
                    receipt = {'accepted': True, 'completed': all_done, 'aircraft': per_aircraft}
                    status = 'active' if any_active else 'completed' if all_done else 'accepted'
                self._update_receipt(idx, receipt, status)
            with self.lock:
                self.state['status'] = 'active' if self.visual or self.fleet_lease else 'completed'
            # Keep monitoring cancellation/transport failure even after the final ongoing skill starts.
            while self.state['status'] == 'active':
                self.guard()
                if self.fleet_lease and self.session.fleet.state['status'] in ('failed', 'stopped'):
                    raise SkillError('fleet_failed', str(self.session.fleet.state.get('error')))
                self.cancel_event.wait(.1)
        except Exception as error:
            with self.lock:
                self.state['status'] = 'preempted' if self.preempted else (
                    'cancelled' if self.cancel_event.is_set() else 'failed')
                self.state['error'] = getattr(error, 'code', 'execution_failed')
                self.state['detail'] = str(error)
            if not self.preempted:
                self._stop_owned()

    def _stop_owned(self):
        errors = {}
        if self.fleet_lease:
            try:
                self.session.fleet.stop()
            except SkillError as error:
                errors['fleet'] = error.code
        for aircraft in list(self.visual):
            if self.session.bindings.get(aircraft, {}).get('id') != self.bindings.get(aircraft):
                continue
            try:
                self.session.runtimes[aircraft].execute(
                    {'skill': 'visual_stop', 'args': {}, 'ids': [aircraft]}, session_id=self.session_id)
            except SkillError as error:
                errors[str(aircraft)] = error.code
        with self.lock:
            presets = list(self.current_presets)
            tracks = list(self.active_tracks)
        for aircraft in presets:
            if self.session.bindings.get(aircraft, {}).get('id') != self.bindings.get(aircraft):
                continue
            try:
                self.session.runtimes[aircraft].execute(
                    {'skill': 'flight_stop', 'args': {}, 'ids': [aircraft]}, session_id=self.session_id)
            except SkillError as error:
                errors[str(aircraft)] = error.code
        for aircraft in tracks:
            if self.session.bindings.get(aircraft, {}).get('id') != self.bindings.get(aircraft):
                continue
            try:
                self.session.clients[aircraft].request('TRACK_STOP')
            except SkillError as error:
                errors[f'track_{aircraft}'] = error.code
        if errors:
            with self.lock:
                self.state['stop_unconfirmed'] = errors
