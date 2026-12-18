"""Same-origin skill API. Browser connections retain their existing authentication."""
import argparse
import copy
import json
import queue
import secrets
import signal
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

from .assistant2 import DEFAULT_PORT as ASSISTANT2_PORT, assistant2_status
from .catalog import valid_catalog_call
from .fleet_runtime import FleetRuntime
from .preset_catalog import SKILLS as PRESETS
from .runtime import RuntimeSkills
from .swarm import GROUP_SKILLS
from .upstream import SkillError, TrackClient
from .visual_catalog import SKILLS as VISUAL
from .planner import Planner, targets, validate_steps
from .plan_execution import PlanExecution, TERMINAL

ROOT = Path(__file__).resolve().parents[1]


class BrowserConnection:
    def __init__(self):
        self.incoming = queue.Queue(maxsize=1024)
        self.outgoing = queue.Queue(maxsize=128)
        self.closed = False

    def send(self, line):
        if self.closed:
            raise OSError('closed')
        self.outgoing.put_nowait((time.monotonic(), line))

    def recv(self):
        return self.incoming.get()

    def shutdown(self):
        self.closed = True
        try:
            self.incoming.put_nowait('')
        except queue.Full:
            self.incoming.get_nowait()
            self.incoming.put_nowait('')


class Session:
    def __init__(self):
        self.lock = threading.RLock()
        self.clients, self.runtimes, self.bindings = {}, {}, {}
        self.last_seen = time.monotonic()
        self.previews = {}
        self.fleet = FleetRuntime(self.clients)
        self.plans = {}
        self.job = None
        self.job_id = None
        self.pending_plans = 0
        self.closed = False

    def plan_preview(self, plan_id):
        with self.lock:
            if self.closed:
                raise SkillError('session_expired')
            plan = self.plans.get(plan_id)
            if not plan or time.monotonic()-plan['at'] > 300:
                raise SkillError('plan_expired')
            steps = validate_steps({'steps': plan['steps']})
            if not steps:
                raise SkillError('empty_plan')
            ids = targets(steps)
            if not set(ids) <= self.bindings.keys():
                raise SkillError('aircraft_not_bound')
            modes = {self.bindings[i]['mode'] for i in ids}
            if len(modes) != 1:
                raise SkillError('mixed_simulation_and_real')
            token = secrets.token_hex(16)
            self.previews[token] = dict(kind='plan', steps=steps, at=time.monotonic(),
                                       bindings={i:self.bindings[i]['id'] for i in ids})
            return {'preview_id':token, 'steps':steps, 'mode':modes.pop(), 'expires_in':20,
                    'note':'按顺序等待回执；协同路径在执行该步骤前按实时导航重新检查。'}

    def _in_return_home(self):
        return bool(self.job and self.job.in_return_home)

    def _is_continuous_task_active(self):
        return bool(
            (self.job and self.job.state['status'] == 'active' and not self.job.in_return_home)
            or (self.fleet.thread and self.fleet.thread.is_alive())
        )

    def plan_execute(self, preview_id, session_id, timeout):
        with self.lock:
            if self.closed:
                raise SkillError('session_expired')
            if self._in_return_home():
                raise SkillError('return_home_in_progress', '返航任务优先级最高，正在执行返航，不可被其他任务打断。')
            preview = self.previews.get(preview_id)
            if not preview or preview.get('kind') != 'plan' or time.monotonic()-preview['at'] >= 20:
                self.previews.pop(preview_id, None)
                raise SkillError('preview_expired')
            is_rth = bool(preview['steps']) and all(s.get('action') == 'return_home' for s in preview['steps'])
            # Finite running steps cannot be preempted; continuous maintaining tasks ('active' / fleet)
            # can cleanly hand over to the next confirmed plan (e.g. disband formation, RTH, or new mission).
            if self.job and self.job.state['status'] not in TERMINAL:
                if self.job.state['status'] == 'active':
                    old_job = self.job
                    old_job.cancel()
                    old_job.thread.join(timeout=2)
                else:
                    raise SkillError('plan_busy')
            if self.fleet.thread and self.fleet.thread.is_alive():
                self.fleet.stop()
                self.fleet.thread.join(timeout=2)
            preview = self.previews.pop(preview_id)
            if any(self.bindings.get(i, {}).get('id') != b for i,b in preview['bindings'].items()):
                raise SkillError('binding_changed')
            self.job_id = secrets.token_hex(16)
            self.job = PlanExecution(self, preview['steps'], preview['bindings'], session_id, stage_timeout=timeout)
            self.job.start()
            return {'job_id':self.job_id, 'accepted':True, 'completed':False, 'priority':'return_home' if is_rth else 'normal'}

    def get_job(self, job_id):
        if not self.job or not isinstance(job_id, str) or not secrets.compare_digest(job_id, self.job_id):
            raise SkillError('unknown_plan_job')
        return self.job

    def bind(self, aircraft, generation, mode, *, priority=None):
        if type(aircraft) is not int or aircraft not in (1, 2, 3) or mode not in ('sim', 'ws'):
            raise SkillError('invalid_aircraft')
        if not isinstance(generation, str) or not 1 <= len(generation) <= 80:
            raise SkillError('invalid_binding')
        with self.lock:
            if self.closed:
                raise SkillError('session_expired')
            existing = self.bindings.get(aircraft)
            if existing and existing['generation'] == generation and existing['mode'] == mode:
                return {'binding': existing['id']}
            if self._in_return_home():
                raise SkillError('return_home_in_progress', '返航任务执行中，暂不可变更绑定。')
            allow_over_continuous = (
                not self.job or self.job.state['status'] in (*TERMINAL, 'active')
            )
            if not allow_over_continuous:
                raise SkillError('plan_busy')
            if aircraft in self.bindings and self.fleet.thread and self.fleet.thread.is_alive():
                raise SkillError('fleet_busy')
            if aircraft in self.clients:
                self.clients.pop(aircraft).close()
            connection = BrowserConnection()
            self.clients[aircraft] = TrackClient(connection)
            self.runtimes[aircraft] = RuntimeSkills(self.clients[aircraft], aircraft_id=aircraft)
            self.bindings[aircraft] = dict(id=secrets.token_hex(16), generation=generation,
                                          mode=mode, connection=connection, seen=time.monotonic())
            return {'binding': self.bindings[aircraft]['id']}

    def io(self, aircraft, binding, lines):
        with self.lock:
            if self.closed:
                raise SkillError('session_expired')
            state = self.bindings.get(aircraft)
            if not state or not secrets.compare_digest(state['id'], str(binding)):
                raise SkillError('binding_changed')
            if not isinstance(lines, list) or len(lines) > 200 or any(
                    not isinstance(line, str) or len(line) > 16384 or '\n' in line or '\r' in line for line in lines):
                raise SkillError('invalid_telemetry')
            if time.monotonic()-state['seen'] > 3 or state['connection'].closed:
                state['connection'].shutdown()
                raise SkillError('transport_expired')
            state['seen'] = time.monotonic()
            self.last_seen = state['seen']
            connection = state['connection']
            try:
                for line in lines:
                    connection.incoming.put_nowait(line+'\n')
            except queue.Full:
                connection.shutdown()
                raise SkillError('telemetry_overflow') from None
            has_trk = any(line.startswith('TRK,') for line in lines)
        # If we just delivered a TRK reply, briefly wait outside the lock so the
        # worker thread can enqueue its immediate next command in the same HTTP reply.
        first_item = None
        if has_trk and connection.outgoing.empty() and not connection.closed:
            try:
                first_item = connection.outgoing.get(timeout=0.02)
            except queue.Empty:
                first_item = None
        with self.lock:
            outgoing = []
            if first_item is not None:
                at, line = first_item
                if time.monotonic()-at < 1.5:
                    outgoing.append(line.rstrip('\n'))
            while not connection.outgoing.empty():
                at, line = connection.outgoing.get_nowait()
                if time.monotonic()-at < 1.5:
                    outgoing.append(line.rstrip('\n'))
            return {'commands': outgoing, 'fleet': copy.deepcopy(self.fleet.state)}

    def preview(self, step):
        if not isinstance(step, (dict, list)):
            raise SkillError('invalid_skill_call')
        if isinstance(step, list) or step.get('op') in GROUP_SKILLS:
            plan = self.fleet.preview(step)
            aircraft = sorted(plan['samples'])
            result = {'step': step, 'routes': plan['routes']}
        else:
            if set(step) != {'skill', 'args', 'ids'} or not (
                    valid_catalog_call({**VISUAL, **PRESETS}, {k: step[k] for k in ('skill', 'args')})):
                raise SkillError('invalid_skill_call')
            aircraft = step['ids']
            if (not isinstance(aircraft, list) or not aircraft or len(set(aircraft)) != len(aircraft)
                    or any(type(i) is not int or i not in (1, 2, 3) for i in aircraft)):
                raise SkillError('invalid_aircraft')
            role = step['args'].get('role')
            if role is not None and aircraft != [role]:
                raise SkillError('wrong_aircraft_role', '带role的预设任务每次只能选择对应的一架飞机。')
            result = {'step': step}
        with self.lock:
            if self.closed:
                raise SkillError('session_expired')
            if not set(aircraft) <= self.bindings.keys():
                raise SkillError('aircraft_not_bound')
            modes = {self.bindings[i]['mode'] for i in aircraft}
            if len(modes) != 1:
                raise SkillError('mixed_simulation_and_real')
            preview_id = secrets.token_hex(16)
            self.previews = {k: v for k, v in self.previews.items() if time.monotonic()-v['at'] < 20}
            self.previews[preview_id] = dict(step=copy.deepcopy(step), at=time.monotonic(),
                bindings={i: self.bindings[i]['id'] for i in aircraft})
        return {**result, 'preview_id': preview_id, 'mode': modes.pop(), 'expires_in': 20}

    def execute(self, preview_id, session_id):
        if self._in_return_home():
            raise SkillError('return_home_in_progress', '返航任务优先级最高，执行期间不可被其他技能打断。')
        if self.job and self.job.state['status'] not in TERMINAL:
            raise SkillError('plan_busy', '请先取消当前自然语言计划。')
        with self.lock:
            if self.closed:
                raise SkillError('session_expired')
            preview = self.previews.pop(preview_id, None)
            if not preview or time.monotonic()-preview['at'] >= 20:
                raise SkillError('preview_expired')
            if preview.get('kind') == 'plan':
                raise SkillError('wrong_execution_entry')
            if any(self.bindings.get(i, {}).get('id') != b for i, b in preview['bindings'].items()):
                raise SkillError('binding_changed')
        step = preview['step']
        if isinstance(step, list) or step.get('op') in GROUP_SKILLS:
            return {'fleet': self.fleet.start(step)}
        if self.fleet.thread and self.fleet.thread.is_alive() and step['skill'] not in ('flight_stop', 'visual_stop'):
            raise SkillError('fleet_busy')
        if step['skill'] == 'flight_stop':
            self.fleet.stop()
        result = {}
        for aircraft in step['ids']:
            try:
                call = {**step, 'ids': [aircraft]}
                result[str(aircraft)] = self.runtimes[aircraft].execute(call, session_id=session_id)
            except SkillError as error:
                result[str(aircraft)] = {'accepted': False, 'completed': False, 'error': error.code,
                                         'detail': error.detail}
        return {'aircraft': result}

    def close(self):
        with self.lock:
            self.closed = True
            job = self.job
            clients = list(self.clients.values())
        if job:
            try:
                job.cancel()
            except SkillError:
                pass
        self.fleet.cancel.set()
        for client in clients:
            client.close()


class SkillServer(ThreadingHTTPServer):
    daemon_threads = True

    def __init__(self, address, planner=None):
        self.planner = planner or Planner()
        self.sessions = {}
        self.sessions_lock = threading.Lock()
        self.closed_event = threading.Event()
        super().__init__(address, Handler)
        threading.Thread(target=self._expire, daemon=True).start()

    def _prune_expired_locked(self, now):
        expired = []
        for key, s in list(self.sessions.items()):
            if not s.pending_plans and now - s.last_seen > 15:
                s.closed = True
                expired.append(self.sessions.pop(key))
        return expired

    def _expire(self):
        while not self.closed_event.wait(1):
            with self.sessions_lock:
                expired = self._prune_expired_locked(time.monotonic())
            for session in expired:
                session.close()

    def server_close(self):
        self.closed_event.set()
        for session in list(self.sessions.values()):
            session.close()
        super().server_close()


class Handler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT/'wwwroot/m3'), **kwargs)

    def log_message(self, *_):
        pass

    def _origin(self):
        host = self.headers.get('Host', '')
        allowed = {f'127.0.0.1:{self.server.server_port}', f'localhost:{self.server.server_port}'}
        if host not in allowed or self.headers.get('Origin', f'http://{host}') != f'http://{host}':
            raise SkillError('origin_denied')

    def end_headers(self):
        if not any(b'cache-control:' in line.lower() for line in getattr(self, '_headers_buffer', [])):
            self.send_header('Cache-Control', 'no-store')
        super().end_headers()

    def reply(self, code, body):
        data = json.dumps(body, ensure_ascii=False, allow_nan=False).encode()
        self.send_response(code)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(data)))
        self.send_header('Cache-Control', 'no-store')
        self.send_header('X-Content-Type-Options', 'nosniff')
        self.end_headers()
        try:
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_GET(self):
        parsed = urlsplit(self.path)
        if parsed.path == '/api/skills/model-status':
            return self.reply(200, self.server.planner.health())
        if parsed.path == '/api/skills/assistant2-status':
            query = parse_qs(parsed.query)
            raw_port = query.get('port', [str(ASSISTANT2_PORT)])[0]
            try:
                port = int(raw_port)
                if not 1024 <= port <= 65535:
                    raise ValueError
            except ValueError:
                return self.reply(400, {'error': 'invalid_port', 'detail': 'Assistant 2 桥接端口须为 1024–65535。'})
            return self.reply(200, assistant2_status(port))
        if parsed.path == '/api/skills/catalog':
            catalog = {**VISUAL, **PRESETS}
            for name, group in GROUP_SKILLS.items():
                schema = copy.deepcopy(group.spec['function']['parameters'])
                catalog[name] = dict(title='通用编队' if name == 'formation' else '伴飞',
                    description=group.spec['function']['description'], fields=schema['properties'],
                    required=schema['required'])
            return self.reply(200, {'skills': catalog})
        if parsed.path == '/api/skills/prompts':
            from .prompts import execution_prompt
            from .registry import execution_schema
            return self.reply(200, {'system_prompt': execution_prompt(), 'schema': execution_schema()})
        if parsed.path.startswith('/api/'):
            return self.reply(404, {'error': 'api_not_available'})
        super().do_GET()

    def do_POST(self):
        try:
            self._origin()
            if self.headers.get('Content-Type', '').split(';')[0] != 'application/json':
                raise SkillError('json_required')
            length = int(self.headers.get('Content-Length', '0'))
            if not 0 < length <= 262144:
                raise SkillError('invalid_request_size')
            data = json.loads(self.rfile.read(length), parse_constant=lambda _: (_ for _ in ()).throw(ValueError()))
            if not isinstance(data, dict):
                raise SkillError('invalid_request')
            if self.path == '/api/skills/session':
                key = secrets.token_hex(32)
                expired = []
                try:
                    with self.server.sessions_lock:
                        expired = self.server._prune_expired_locked(time.monotonic())
                        if len(self.server.sessions) >= 32:
                            raise SkillError('too_many_sessions')
                        self.server.sessions[key] = Session()
                finally:
                    for stale in expired:
                        stale.close()
                return self.reply(200, {'session_id': key})
            key = self.headers.get('X-Skill-Session', '')
            path = self.path.removeprefix('/api/skills/')
            with self.server.sessions_lock:
                session = self.server.sessions.get(key)
                if session is None or session.closed:
                    raise SkillError('session_expired')
                session.last_seen = time.monotonic()
                if path == 'plan':
                    session.pending_plans += 1
            if path == 'session-ping':
                result = {'alive':True}
            elif path == 'plan':
                try:
                    result = self.server.planner.plan(data['text'], data['selected_ids'])
                finally:
                    with self.server.sessions_lock:
                        session.pending_plans -= 1
                        session.last_seen = time.monotonic()
                with session.lock:
                    if session.closed:
                        raise SkillError('session_closed', '连接已改变，请重新生成计划。')
                    plan_id = secrets.token_hex(16)
                    session.plans = {k:v for k,v in session.plans.items() if time.monotonic()-v['at']<300}
                    if len(session.plans) >= 16:
                        session.plans.pop(next(iter(session.plans)))
                    session.plans[plan_id] = {'steps':copy.deepcopy(result['steps']), 'at':time.monotonic()}
                result['plan_id'] = plan_id
            elif path == 'plan-preview':
                result = session.plan_preview(data['plan_id'])
            elif path == 'plan-execute':
                result = session.plan_execute(data['preview_id'], key, self.server.planner.config['stage_timeout'])
            elif path == 'plan-status':
                result = session.get_job(data['job_id']).snapshot()
            elif path == 'plan-heartbeat':
                result = session.get_job(data['job_id']).heartbeat()
            elif path == 'plan-cancel':
                result = session.get_job(data['job_id']).cancel()
            elif path == 'plan-preempt':
                result = session.get_job(data['job_id']).cancel(preempt=True)
            elif path == 'bind':
                result = session.bind(data['aircraft_id'], data['generation'], data['mode'], priority=data.get('priority'))
            elif path == 'io':
                result = session.io(data['aircraft_id'], data['binding'], data['lines'])
            elif path == 'preview':
                result = session.preview(data['step'])
            elif path == 'execute':
                result = session.execute(data['preview_id'], key)
            elif path == 'heartbeat':
                result = session.fleet.heartbeat(data['lease_id']) if data.get('fleet') else (
                    session.runtimes[data['aircraft_id']].heartbeat(key, data['lease_id']))
            elif path == 'status':
                result = {'aircraft': {str(i): {'vision': runtime.vision.status(), 'preset': runtime.preset.status()}
                                       for i, runtime in session.runtimes.items()}, 'fleet': session.fleet.state}
            elif path == 'stop':
                result = session.fleet.stop()
            elif path == 'preempt':
                result = session.fleet.preempt()
            elif path == 'close':
                with self.server.sessions_lock:
                    session.closed = True
                    self.server.sessions.pop(key, None)
                session.close()
                result = {'closed': True}
            else:
                return self.reply(404, {'error': 'unknown_api'})
            self.reply(200, result)
        except SkillError as error:
            result = {'error': error.code, 'detail': error.detail}
            if hasattr(error, 'model_output'):
                result['model_output'] = error.model_output
            self.reply(409, result)
        except (ValueError, KeyError, TypeError, OverflowError):
            self.reply(400, {'error': 'invalid_request'})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port', type=int, default=18840)
    args = parser.parse_args()
    def interrupt(*_):
        raise KeyboardInterrupt
    signal.signal(signal.SIGTERM, interrupt)
    with SkillServer(('127.0.0.1', args.port)) as server:
        print(f'DJI Control + 技能服务：http://127.0.0.1:{args.port}/', flush=True)
        try:
            server.serve_forever(poll_interval=.25)
        except KeyboardInterrupt:
            pass


if __name__ == '__main__':
    main()
