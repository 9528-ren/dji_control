"""Execute registered device skills using the existing upstream flight worker."""
import threading
import time
import uuid

from .preset_catalog import COMMANDS, SKILLS as PRESET_SKILLS, valid_call as valid_preset
from .upstream import SkillError, follow_status, queued
from .visual_catalog import DEFAULT_HEIGHT_FRACTION, DEFAULT_SPEED_MPS, valid_call as valid_visual


def number(value):
    return format(value, '.15g')


class VisionControl:
    def __init__(self, client, *, clock=time.monotonic):
        self.client, self.clock = client, clock

    def status(self):
        return follow_status(self.client)

    def detect(self, enabled=True):
        self.client.clear_snapshot()
        return queued(self.client.request('FOLLOW_DETECT' if enabled else 'FOLLOW_DETECT_STOP'))

    def follow(self, args):
        status = self.status()
        snapshot = self.client.snapshot()
        if not status['running'] or not status['inference']:
            raise SkillError('follow_not_ready')
        if snapshot is None or not snapshot.fresh(self.clock()) or snapshot.epoch != status['epoch']:
            raise SkillError('fresh_target_required')
        people = [box for box in snapshot.boxes if box.class_id == 0]
        target = args.get('target_id')
        if target is None:
            if len(people) != 1:
                raise SkillError('target_id_required' if people else 'target_not_found')
            target = people[0].target_id
        if not any(box.target_id == target for box in people):
            raise SkillError('target_not_found')
        # Never use upstream's abbreviated auto-selection forms; pass epoch+ID.
        reply = self.client.request('FOLLOW_START', snapshot.epoch, target,
                                    number(args.get('speed_mps', DEFAULT_SPEED_MPS)),
                                    number(args.get('height_fraction', DEFAULT_HEIGHT_FRACTION)))
        return {**queued(reply, target_id=target), 'target_id': target, 'epoch': snapshot.epoch}

    def recon(self, args):
        reply = self.client.request('FOLLOW_RECON', number(args['heading_deg']),
                                    number(args.get('speed_mps', DEFAULT_SPEED_MPS)),
                                    number(args.get('height_fraction', DEFAULT_HEIGHT_FRACTION)))
        return queued(reply)

    def stop(self):
        self.client.clear_snapshot()
        errors = {}
        # Try both even if the first fails. A partial stop must not report success.
        for verb in ('FOLLOW_STOP', 'FOLLOW_DETECT_STOP'):
            try:
                queued(self.client.request(verb))
            except SkillError as error:
                errors[verb] = error.code
        if errors:
            raise SkillError('stop_unconfirmed', str(errors))
        return {'accepted': True, 'completed': False}


class PresetFlightControl:
    def __init__(self, client):
        self.client = client

    @staticmethod
    def _parse(reply, request_id=None):
        if len(reply) != 4 or reply[0] != 'VOICE1':
            raise SkillError('invalid_voice_reply')
        stage, received_id, detail = reply[1:]
        if stage not in ('IDLE', 'PREPARING', 'PREPARED', 'ASCENDING', 'READY',
                         'DEPARTING', 'FORMING', 'HOLDING', 'HELD', 'COMPLETE', 'FAILED'):
            raise SkillError('invalid_voice_reply')
        if request_id is not None and received_id != request_id:
            raise SkillError('voice_request_mismatch')
        return {'accepted': stage != 'FAILED', 'completed': stage in ('PREPARED', 'READY', 'HELD', 'COMPLETE'),
                'stage': stage, 'request_id': received_id, 'detail': detail}

    def execute(self, name, args, request_id):
        values = [COMMANDS[name], request_id]
        if 'role' in args:
            values.append(args['role'])
        return self._parse(self.client.request('VOICE', *values), request_id)

    def status(self):
        return self._parse(self.client.request('VOICE', 'STATUS'))


class RuntimeSkills:
    """Single aircraft runtime. Session leases guard this adapter, not other clients.

    The caller sends heartbeat(session_id, lease_id) at least once per 3 seconds.
    No background task renews a flight after the operator stops sending heartbeats.
    """
    def __init__(self, client, *, aircraft_id=1, clock=time.monotonic):
        if type(aircraft_id) is not int or aircraft_id not in (1, 2, 3):
            raise ValueError('aircraft_id must be 1, 2 or 3')
        self.client, self.aircraft_id, self.clock = client, aircraft_id, clock
        self.vision = VisionControl(client, clock=clock)
        self.preset = PresetFlightControl(client)
        self._lock = threading.Lock()
        self._owner = None

    def execute(self, step, *, session_id, request_id=None):
        if not isinstance(session_id, str) or not session_id or len(session_id) > 128:
            raise SkillError('invalid_session')
        if (not isinstance(step, dict) or not {'skill', 'args'} <= step.keys()
                or not step.keys() <= {'skill', 'args', 'ids', 'op'}
                or 'op' in step and step['op'] != step['skill']):
            raise SkillError('invalid_skill_call')
        if 'ids' in step and (step['ids'] != [self.aircraft_id]
                              or any(type(i) is not int for i in step['ids'])):
            raise SkillError('wrong_aircraft')
        call = {key: step[key] for key in ('skill', 'args')}
        name, args = call['skill'], call['args']
        if not (valid_visual(call) or valid_preset(call)):
            raise SkillError('invalid_skill_call')
        if name in PRESET_SKILLS and args.get('role', self.aircraft_id) != self.aircraft_id:
            raise SkillError('wrong_aircraft_role')
        if request_id is not None and (not isinstance(request_id, str) or len(request_id) != 32
                                      or any(c not in '0123456789abcdef' for c in request_id)):
            raise SkillError('invalid_request_id')
        with self._lock:
            if name in PRESET_SKILLS:
                self._owner = None  # Script commands preempt visual flight ownership.
                return self.preset.execute(name, args, request_id or uuid.uuid4().hex)
            if name == 'person_detect':
                if not args.get('enabled', True):
                    self._owner = None
                return self.vision.detect(args.get('enabled', True))
            self._owner = None
            if name == 'visual_stop':
                return self.vision.stop()
            result = self.vision.follow(args) if name == 'person_follow' else self.vision.recon(args)
            lease_id = uuid.uuid4().hex
            self._owner = (session_id, lease_id, self.clock() + 3)
            return {**result, 'lease_id': lease_id}

    def heartbeat(self, session_id, lease_id):
        with self._lock:
            if not self._owner or self._owner[:2] != (session_id, lease_id):
                raise SkillError('not_owner')
            if self.clock() >= self._owner[2]:
                self._owner = None
                raise SkillError('lease_expired')
            try:
                if not self.vision.status()['following']:
                    raise SkillError('follow_inactive')
                if self.client.request('FOLLOW_PING') != []:
                    raise SkillError('invalid_reply')
            except SkillError:
                self._owner = None
                raise
            self._owner = (session_id, lease_id, self.clock() + 3)
            return {'renewed': True}
