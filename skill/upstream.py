"""TRK request routing over the upstream NetBridge WebSocket (no flight loops)."""
from dataclasses import dataclass
import queue
import threading
import time
import secrets
import math


class SkillError(Exception):
    def __init__(self, code, detail=''):
        self.code = code
        self.detail = detail or code
        super().__init__(self.detail)


@dataclass(frozen=True)
class Detection:
    target_id: int
    class_id: int
    x: int
    y: int
    width: int
    height: int
    confidence: int


@dataclass(frozen=True)
class Snapshot:
    epoch: int
    frame: int
    age_ms: int
    received_at: float
    boxes: tuple

    def fresh(self, now):
        return 0 <= self.age_ms + (now - self.received_at) * 1000 <= 1200


def parse_detection(line, now):
    """VDET epoch/frame/age/size/count; boxes use COCO class IDs and 1/10000 units."""
    try:
        f = line.split(',')
        if f[0] != 'VDET' or len(f) < 7:
            raise ValueError
        epoch, frame, age, width, height, count = map(int, f[1:7])
        if not (0 < epoch <= 2**64-1 and frame >= 0 and age >= 0
                and width > 0 and height > 0 and 0 <= count <= 32
                and len(f) == 7 + count * 7):
            raise ValueError
        boxes = tuple(Detection(*map(int, f[i:i+7])) for i in range(7, len(f), 7))
        if (len({b.target_id for b in boxes}) != count
                or any(not (0 < b.target_id <= 2**64-1 and 0 <= b.class_id < 80
                            and 0 <= b.x <= 10000 and 0 <= b.y <= 10000
                            and 0 < b.width <= 10500 and 0 < b.height <= 10500
                            and 0 <= b.confidence <= 100) for b in boxes)):
            raise ValueError
        return Snapshot(epoch, frame, age, now, boxes)
    except (ValueError, TypeError):
        raise SkillError('invalid_detection') from None


class TrackClient:
    """One receiver, request-ID matching, no replay/reconnect after ambiguous delivery.

    The supplied connection needs send(str), recv(), and shutdown(). Tests can
    inject one; connect() creates the real upstream WebSocket connection.
    """
    def __init__(self, connection, *, timeout=2.0, clock=time.monotonic):
        self.connection, self.timeout, self.clock = connection, timeout, clock
        self._lock = threading.Lock()
        self._send_lock = threading.Lock()
        self._pending = {}
        self._snapshot = None
        self._telemetry = {}
        self._closed = False
        self._receiver = threading.Thread(target=self._receive, daemon=True)
        self._receiver.start()

    @classmethod
    def connect(cls, url, **kwargs):
        from urllib.parse import urlsplit
        parsed = urlsplit(url)
        if parsed.scheme not in ('ws', 'wss') or not parsed.hostname or parsed.fragment or parsed.username:
            raise SkillError('invalid_url')
        try:
            from websocket import create_connection
        except ImportError:
            raise SkillError('missing_dependency', 'Install skill/requirements-upstream.txt') from None
        try:
            connection = create_connection(url, timeout=kwargs.get('timeout', 2.0), enable_multithread=True)
            # The receiver blocks; each request has its own bounded deadline.
            connection.settimeout(None)
        except Exception:
            raise SkillError('connection_failed') from None
        return cls(connection, **kwargs)

    def _fail(self):
        with self._lock:
            self._closed = True
            self._snapshot = None
            for reply in self._pending.values():
                reply.put_nowait(SkillError('connection_lost', 'Command delivery/completion is unknown; do not replay.'))
            self._pending.clear()

    def _receive(self):
        buffer = ''
        try:
            while True:
                packet = self.connection.recv()
                if not isinstance(packet, str) or not packet or len(packet) > 65536:
                    break
                buffer += packet
                if len(buffer) > 262144:
                    break
                while '\n' in buffer:
                    line, buffer = buffer.split('\n', 1)
                    line = line.rstrip('\r')
                    self._observe(line)
                    if line.startswith('VDET,'):
                        try:
                            snapshot = parse_detection(line, self.clock())
                        except SkillError:
                            self.clear_snapshot()
                            continue
                        with self._lock:
                            previous = self._snapshot
                            if previous is None or snapshot.epoch != previous.epoch or snapshot.frame > previous.frame:
                                self._snapshot = snapshot
                    elif line.startswith('TRK,'):
                        fields = line.split(',')
                        if len(fields) >= 3:
                            with self._lock:
                                reply = self._pending.pop(fields[1], None)
                            if reply is not None:
                                reply.put_nowait(fields[2:])
        except Exception:
            pass
        finally:
            self._fail()

    def request(self, verb, *args):
        fields = (verb, *(str(value) for value in args))
        if any(not f or any(c in f for c in ',\r\n') for f in fields):
            raise SkillError('invalid_command')
        # The relay's aircraft-1 signed-command whitelist accepts 1–9 digit rids.
        # Reserve the high range to avoid the page's 1–99999 request counter.
        rid = str(100000000 + secrets.randbelow(900000000))
        reply = queue.Queue()
        with self._lock:
            if self._closed:
                raise SkillError('connection_lost')
            self._pending[rid] = reply
        try:
            with self._send_lock:
                self.connection.send(','.join(('TRK', rid, *fields)) + '\n')
            try:
                result = reply.get(timeout=self.timeout)
            except queue.Empty:
                raise SkillError('request_timeout', 'Command delivery/completion is unknown; do not replay.') from None
            if isinstance(result, SkillError):
                raise result
            if result[0].startswith('ERROR:'):
                raise SkillError(result[0][6:])
            if result[0] != 'OK':
                raise SkillError('invalid_reply')
            return result[1:]
        except SkillError:
            raise
        except Exception:
            raise SkillError('send_failed', 'Command delivery/completion is unknown; do not replay.') from None
        finally:
            with self._lock:
                self._pending.pop(rid, None)

    def send_raw(self, line):
        if not isinstance(line, str) or not line or '\n' in line or '\r' in line:
            raise SkillError('invalid_command')
        with self._lock:
            if self._closed:
                raise SkillError('connection_lost')
        try:
            with self._send_lock:
                self.connection.send(line + '\n')
        except Exception:
            raise SkillError('send_failed', 'Command delivery/completion is unknown; do not replay.') from None

    def flight_state(self):
        with self._lock:
            if self._closed:
                raise SkillError('connection_lost')
            entry = self._telemetry.get('FLT')
        if not entry:
            return None
        try:
            return int(entry[0][1]), self.clock() - entry[1]
        except (IndexError, ValueError, TypeError):
            return None

    def snapshot(self):
        with self._lock:
            if self._closed:
                raise SkillError('connection_lost')
            return self._snapshot

    def _observe(self, line):
        fields = line.split(',')
        keys = ('POS', 'NAV3', 'FLT', 'RTK')
        with self._lock:
            for key in keys:
                if key in fields:
                    at = fields.index(key)
                    self._telemetry[key] = (fields[at:], self.clock(), time.time())

    def telemetry(self):
        """Fresh, same-datum navigation for fleet control; never infer MSL from POS."""
        with self._lock:
            if self._closed:
                raise SkillError('connection_lost')
            values = dict(self._telemetry)
        try:
            for key in ('POS', 'NAV3', 'FLT', 'RTK'):
                if not 0 <= self.clock() - values[key][1] <= 1.5:
                    raise ValueError
            p, nav, flight, rtk = (values[key][0] for key in ('POS', 'NAV3', 'FLT', 'RTK'))
            lat, lon, absolute, relative = map(float, nav[1:5])
            timestamp = float(nav[6]) / 1000
            if not all(math.isfinite(v) for v in (lat, lon, absolute, relative, timestamp)):
                raise ValueError
            if not (-85 < lat < 85 and -180 <= lon <= 180 and 1 <= relative <= 500
                    and abs(time.time() - timestamp) <= 1.5 and nav[5] in ('4', '50')
                    and rtk[1] in ('4', '50') and rtk[2] == '1' and flight[1] == '2'):
                raise ValueError
            attitude = p.index('ATT')
            yaw, pitch, roll, age = map(float, p[attitude + 1:attitude + 5])
            if (not all(math.isfinite(v) for v in (yaw, pitch, roll, age))
                    or not 0 <= age + (self.clock()-values['POS'][1])*1000 <= 1500):
                raise ValueError
            return dict(lat=lat, lon=lon, absolute=absolute, relative=relative, yaw=yaw,
                        ground=absolute-relative)
        except (KeyError, IndexError, ValueError, TypeError, OverflowError):
            raise SkillError('fresh_fleet_navigation_required',
                             '编队需要空中状态、RTK固定解、实时NAV3统一高程及ATT姿态。') from None

    def clear_snapshot(self):
        with self._lock:
            self._snapshot = None

    def close(self):
        self._fail()
        self.connection.shutdown()
        self._receiver.join(timeout=2)


def queued(reply, *, target_id=None):
    expected = ['QUEUED'] if target_id is None else ['QUEUED', str(target_id)]
    if reply != expected:
        raise SkillError('invalid_reply', 'Unexpected acceptance receipt; execution is unconfirmed.')
    return {'accepted': True, 'completed': False}


def follow_status(client):
    f = client.request('FOLLOW_STAT')
    try:
        if len(f) != 7 or any(f[i] not in ('0', '1') for i in (1, 2, 3)):
            raise ValueError
        epoch, target, frames = int(f[0]), int(f[4]), int(f[6])
        if not (0 <= epoch <= 2**64-1 and target >= 0 and frames >= 0
                and (epoch > 0 or f[1:4] == ['0', '0', '0'])):
            raise ValueError
        return {'epoch': epoch, 'running': f[1] == '1', 'inference': f[2] == '1',
                'following': f[3] == '1', 'target_id': target, 'error': f[5], 'frames': frames}
    except (ValueError, TypeError):
        raise SkillError('invalid_status') from None
