# -*- coding: utf-8 -*-
"""妙算3 App桥接中转 v2 (标准库零依赖) + 服务器端独立安全监视。
网页(控制端)与App(设备端)各连一条 WebSocket, 按机号配对, 双向透传文本行。
协议与载荷 NetBridge 完全一致: 文本帧、\n 结尾、握手 ?token= 校验。
路由: /?role=web&drone=N&token=...   控制端(网页)
      /?role=app&drone=N&token=...   设备端(App桥)

安全监视(网页关闭仍然生效, 500ms 周期):
  1) 任意两机三维距离 < DIST_ABORT(3m) 且至少一机任务执行中 → 双机 TRK,ABORT
     距离 < DIST_WARN(3m) → SYS,SAFE,WARN 广播
  2) 执行中 RTK 失去固定解持续 RTK_LOSS_S(2s) → 该机 ABORT
     (REQUIRE_RTK_FIXED=False 时关闭, 模拟器无固定解; 真机部署改 True)
  3) 执行中 POS 超时 POS_TIMEOUT_S(5s) 或 App 链断 → 该机 ABORT
  触发后广播 SYS,SAFE,ABORT,<drone>,<原因> 供网页显示。
配置可用环境变量覆盖: M3_REQUIRE_RTK=1 / M3_DIST_ABORT=3 / M3_DIST_WARN=3
"""
import sys
sys.path.insert(0,r'C:\asr')
import m3_account as account
import socket, threading, base64, hashlib, struct, time, sys, os, math
import hmac
import json
import re
import secrets
from pathlib import Path
from urllib.parse import urlparse, parse_qs

PORT = 8770
TOKEN = json.loads(Path(r"C:\asr\relay_config.json").read_text(encoding="utf-8"))["token"]
GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

REQUIRE_RTK = os.environ.get("M3_REQUIRE_RTK", "0") == "1"
DIST_ABORT = float(os.environ.get("M3_DIST_ABORT", "3"))
DIST_WARN = float(os.environ.get("M3_DIST_WARN", "3"))
RTK_LOSS_S = 2.0
POS_TIMEOUT_S = 5.0
ABORT_COOLDOWN_S = 10.0

AIRCRAFT1_GIMBAL_KEY_FILE = Path(r"C:\Users\Administrator\m3-aircraft1-gimbal.key")
AIRCRAFT1_GIMBAL_PACKET = re.compile(
    r"CG1,([0-9]{13}),([a-f0-9]{32}),(PITCH_UP|PITCH_DOWN|RECENTER),([a-f0-9]{64})"
)
AIRCRAFT1_STATUS = re.compile(
    r"(?:VIS,STAT|MAP,STAT|TRK,[0-9]{1,9},"
    r"(?:VOICE_LATEST,STATUS|HELLO|RTK|STAT|BOX_STAT|TRACK_CAPS|FOLLOW_STAT|FOLLOW_PING|"
    r"LIST,[0-9]{1,8},(?:[1-9]|1[0-9]|20)))"
)
AIRCRAFT1_DEVICE_KEY_FILE = Path(r"C:\Users\Administrator\m3-aircraft1-device.key")
AIRCRAFT1_FLIGHT_PACKET = re.compile(
    r"CF1,([0-9]{13}),([a-f0-9]{32}),([A-Za-z0-9_-]{1,683}),([a-f0-9]{64})"
)
AIRCRAFT1_FLIGHT_TRACK = re.compile(
    r"TRK,[0-9]{1,9},(?:STAT|ABORT|TRACK_STOP|TRACK_RETURN|BOX_STOP|BOX_GO|BEGIN|CLEAR|CAPTURE|"
    r"FOLLOW_DETECT|FOLLOW_DETECT_STOP|FOLLOW_STOP|"
    r"(?:LOAD_SESSION|SAVE|DEL|GET|PUT|PTP|PTE|PUT_RTK|PTP_RTK|PTE_RTK|EXEC|EXEC_RTK|EXEC_V2|PHOTO_FLAG|BOX_START|BOX_START_V2|BOX_START_V3|TASK_START|TASK_SPEED|ROI_SET|VOICE_LATEST|"
    r"FOLLOW_RECON|FOLLOW_RECON_V2|FOLLOW_START),[ -~]+)"
)
AIRCRAFT1_FLIGHT_CONTROLS = frozenset((
    "TAKEOFF", "LANDING", "FLY_TO_TARGET", "MOVE_FORWARD", "MOVE_BACKWARD",
    "MOVE_LEFT", "MOVE_RIGHT", "GO_HOME", "GO_HOME_RTK",
))
AIRCRAFT1_FLIGHT_AGE_MS = 8_000
AIRCRAFT1_FLIGHT_FUTURE_MS = 3_000
FLEET_STATUS_REQUEST = "TRK,999991001,"
PAYLOAD_KEY_FILE = Path(r"C:\Users\Administrator\m3-payload-presence-keys.json")
PAYLOAD_TTL_S = 15
payload_seen = {}
aircraft1_flight_nonces = {}
AIRCRAFT1_GIMBAL_AGE_MS = 12_000
AIRCRAFT1_GIMBAL_FUTURE_MS = 3_000
aircraft1_nonces = {}

def load_private_key(path):
    try:
        value = path.read_text(encoding="ascii").strip()
        return bytes.fromhex(value) if re.fullmatch(r"[a-f0-9]{64}", value) else None
    except (OSError, ValueError):
        return None

aircraft1_gimbal_key = load_private_key(AIRCRAFT1_GIMBAL_KEY_FILE)
aircraft1_device_key = load_private_key(AIRCRAFT1_DEVICE_KEY_FILE)

def matching_payload_key(drone, value):
    if drone not in ("1", "2", "3", "4") or not re.fullmatch(r"[a-f0-9]{64}", value):
        return False
    try:
        parsed = json.loads(PAYLOAD_KEY_FILE.read_text(encoding="utf-8-sig"))
        expected = parsed.get(drone) if isinstance(parsed, dict) else None
        return (
            isinstance(expected, str)
            and re.fullmatch(r"[a-f0-9]{64}", expected) is not None
            and hmac.compare_digest(expected, value)
        )
    except (OSError, ValueError):
        return False
lock = threading.Lock()
channels = {}   # drone -> {"app": conn, "webs": set}
# drone -> 状态快照(监视线程读, forward 写, 均持 lock)
state = {}

def log(*a):
    print(time.strftime("%H:%M:%S"), *a, flush=True)

def st(drone):
    return state.setdefault(drone, {
        "lat": None, "lon": None, "alt": None, "posAt": 0.0,
        "flt": None, "rtkFixed": None, "rtkLossSince": 0.0,
        "running": False, "routeRunning": False, "routePending": {}, "routeStatusOnly": False, "rtkStatusConnected": False, "rtkStatusAt": 0.0, "searchRunning": False, "personRunning": False, "personRid": None, "searchRid": None, "searchStrictRtk": False, "personStrictRtk": False, "taskPending": {}, "lastAbort": 0.0, "warned": False,
    })

class Conn:
    def __init__(self, sock, role, drone, ip="", device_authenticated=False):
        self.sock = sock
        self.role = role
        self.drone = drone
        self.ip = ip
        self.device_authenticated = device_authenticated
        self.alive = True
        self.account_expiry = 0
        self.last_rx = time.time()   # 最近收到对端数据时刻(判活跃, 防双网卡互踢)
        self.slock = threading.Lock()

    def send_text(self, text):
        if self.role == "web" and self.account_expiry <= time.time():
            self.alive=False
            self.sock.close()
        if not self.alive:
            return
        data = text.encode("utf-8")
        n = len(data)
        if n < 126:
            hdr = struct.pack("!BB", 0x81, n)
        elif n <= 65535:
            hdr = struct.pack("!BBH", 0x81, 126, n)
        else:
            hdr = struct.pack("!BBQ", 0x81, 127, n)
        try:
            with self.slock:
                self.sock.sendall(hdr + data)
        except OSError:
            self.alive = False

    def close(self):
        self.alive = False
        try:
            self.sock.shutdown(socket.SHUT_RDWR)
        except OSError:
            pass
        try:
            self.sock.close()
        except OSError:
            pass

def handshake(sock):
    head = b""
    sock.settimeout(10)
    while b"\r\n\r\n" not in head:
        c = sock.recv(1)
        if not c:
            return None
        head += c
        if len(head) > 16384:
            return None
    text = head.decode("latin-1")
    lines = text.split("\r\n")
    req = lines[0].split(" ")
    if len(req) < 2:
        return None
    headers = {}
    for ln in lines[1:]:
        if ":" in ln:
            k, v = ln.split(":", 1)
            headers[k.strip().lower()] = v.strip()
    key = headers.get("sec-websocket-key")
    if not key:
        return None
    q = parse_qs(urlparse(req[1]).query)
    token = (q.get("token") or [""])[0]
    role = (q.get("role") or [""])[0]
    drone = (q.get("drone") or [""])[0]
    protected_device = role == "app" and drone == "1"
    device_authenticated = False
    if protected_device and aircraft1_device_key is not None and sock.getpeername()[0] == "127.0.0.1":
        presented = headers.get("x-m3-device-key", "")
        device_authenticated = (
            re.fullmatch(r"[a-f0-9]{64}", presented) is not None
            and hmac.compare_digest(aircraft1_device_key.hex(), presented)
        )
    if role == "payload":
        allowed = sock.getpeername()[0] == "127.0.0.1" and matching_payload_key(
            drone, headers.get("x-m3-payload-key", "")
        )
    elif role == "web":
        allowed = bool(account.expires(headers)) and drone.isdigit()
    else:
        # Device links keep their automatic credentials; web access uses login.
        allowed = token == TOKEN and role == "app" and drone.isdigit() and (
            not protected_device or device_authenticated
        )
    expiry=account.expires(headers) if role=="web" else 0
    if role=="web" and not expiry:allowed=False
    if not allowed:
        sock.sendall(b"HTTP/1.1 401 Unauthorized\r\nConnection: close\r\nContent-Length: 0\r\n\r\n")
        return None
    accept = base64.b64encode(hashlib.sha1((key + GUID).encode()).digest()).decode()
    sock.sendall(("HTTP/1.1 101 Switching Protocols\r\n"
                  "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                  "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").encode())
    sock.settimeout(None)
    return role, drone, device_authenticated, expiry

def recv_exact(sock, n):
    buf = b""
    while len(buf) < n:
        c = sock.recv(n - len(buf))
        if not c:
            raise ConnectionError("closed")
        buf += c
    return buf

def read_frame(sock):
    h = recv_exact(sock, 2)
    b0, b1 = h[0], h[1]
    fin = b0 & 0x80
    op = b0 & 0x0F
    masked = b1 & 0x80
    ln = b1 & 0x7F
    if ln == 126:
        ln = struct.unpack("!H", recv_exact(sock, 2))[0]
    elif ln == 127:
        ln = struct.unpack("!Q", recv_exact(sock, 8))[0]
    if ln > 1 << 20:
        raise ConnectionError("frame too big")
    mask = recv_exact(sock, 4) if masked else b""
    payload = recv_exact(sock, ln) if ln else b""
    if masked:
        payload = bytes(payload[i] ^ mask[i % 4] for i in range(ln))
    return fin, op, payload

def send_pong(sock, payload):
    try:
        sock.sendall(struct.pack("!BB", 0x8A, len(payload)) + payload)
    except OSError:
        pass

def register(conn):
    """app 单会话仲裁(防双网卡互踢):
    - 无旧连接/旧已死: 直接接管
    - 同 IP 重连: 视为同一设备换连接, 立即替换
    - 异 IP 且旧连接 45s 内有数据(活跃): 保留旧连接, 拒绝新连接(返回 False)。
      遥控器 WiFi/蜂窝双出口交替重连时, 不再把健康桥接踢掉。
    - 异 IP 且旧连接静默超 45s: 视为旧链路已死, 接管。"""
    with lock:
        ch = channels.setdefault(conn.drone, {"app": None, "webs": set()})
        if conn.role == "app":
            old = ch["app"]
            if old and old is not conn and old.alive:
                same_ip = (old.ip == conn.ip)
                fresh = (time.time() - old.last_rx) < 45
                if not same_ip and fresh:
                    log("KEEP_OLD app drone=%s old_ip=%s new_ip=%s (active, reject new)"
                        % (conn.drone, old.ip, conn.ip))
                    return False
                old.close()
            ch["app"] = conn
            return True
        else:
            ch["webs"].add(conn)
            return True

def unregister(conn):
    with lock:
        ch = channels.get(conn.drone)
        if not ch:
            return
        if conn.role == "app":
            if ch["app"] is conn:
                ch["app"] = None
                return True
        else:
            ch["webs"].discard(conn)
        return False

def observe_native_rtk(s, fields, now):
    s["nativeRtkAt"]=0;s["nativeRtk"]=None
    try:
        valid,alt,age,lat,lon,solution,ready=fields[:7]
        alt,age,lat,lon=map(float,(alt,age,lat,lon))
        if valid!="1" or ready!="1":return
        if not all(math.isfinite(v) for v in (alt,age,lat,lon)) or not 0<=age<=2500 or not -1000<=alt<=12000 or not -90<=lat<=90 or not -180<=lon<=180 or (abs(lat)<1e-6 and abs(lon)<1e-6):return
        s["nativeRtkSource"]=fields[fields.index("NAVSRC1")+1] if "NAVSRC1" in fields else "rtk_native"
        s["nativeRtk"]=(lat,lon,alt);s["nativeRtkAt"]=now-age/1000.0
    except (ValueError,TypeError):pass

def native_rtk_ready(s,now):
    return s.get("nativeRtk") is not None and 0<=now-s.get("nativeRtkAt",0)<=2.5

def observe_up(drone, line):
    """app->web 方向: 更新状态快照。"""
    f = line.split(",")
    s = st(drone)
    now = time.time()
    if f[0]=="RTKABS":
        observe_native_rtk(s,f[1:],now);return
    if len(f)>=24 and f[0]=="TRK" and f[2]=="OK" and "RTKABS1" in f:
        at=f.index("RTKABS1");observe_native_rtk(s,f[at+1:],now)
    if f[0]=="ALTMSL":
        observe_sea_level(s,f[1:],now);return
    if len(f)>=24 and f[:1]==["TRK"] and f[2]=="OK":
        height=sea_level_from_stat(f)
        # A legacy payload does not provide MSL; never reinterpret its old slot.
        observe_sea_level(s,height or [],now)
    if f[0]=="TRKPOL" and len(f)==4 and f[1]=="status":
        try:
            age=float(f[3])
            if not math.isfinite(age) or age<0:return
            s["routeStatusOnly"]=True;s["rtkStatusConnected"]=f[2]=="1";s["rtkStatusAt"]=now-age/1000.0
        except ValueError:
            pass
        return
    policy=route_policy_from_stat(f)
    if policy is not None:
        s["routeStatusOnly"]=True;s["rtkStatusConnected"],age=policy;s["rtkStatusAt"]=now-age/1000.0
    if len(f)>=3 and f[0]=="TRK" and (f[2]=="OK" or f[2].startswith("ERROR:")):
        route=s.setdefault("routePending",{}).pop(f[1],None)
        if route is not None:
            log("ROUTE_ACK","drone="+drone,"rid="+f[1],f[2])
            if f[2]=="OK":
                s["routeNativeRtk"]=s.setdefault("routeNativePending",{}).pop(f[1],False)
                s["routeRunning"]=True;s["running"]=True
            else:s.setdefault("routeNativePending",{}).pop(f[1],None)
    pending=s.get("taskPending",{}).pop(f[1],None) if len(f)>=3 and f[0]=="TRK" and (f[2]=="OK" or f[2].startswith("ERROR:")) else None
    if pending:
        log("VISION_TASK_ACK", "drone="+drone, "rid="+f[1], "kind="+pending[0], ",".join(f[2:]))
        if f[2]=="OK":
            kind,strict=pending
            s[kind+"StrictRtk"]=strict;s[kind+"Rid"]=f[1]
    if len(f)>=3 and f[0]=="TRK" and f[2].startswith("ERROR:"):
        log("COMMAND_REJECT", "drone="+drone, "rid="+f[1], f[2])
    if len(f)>=3 and f[0]=="TRK" and f[2].startswith("ERROR:") and f[1]==s.get("searchRid"):
        s["searchRunning"]=False;s["running"]=(s.get("routeRunning",False) or s.get("personRunning",False))
    if len(f)>=3 and f[0]=="TRK" and f[2].startswith("ERROR:") and f[1]==s.get("personRid"):
        s["personRunning"]=False;s["running"]=s.get("routeRunning",False) or s.get("searchRunning",False)
    if len(f)>=4 and f[:2]==["TRK","TASK_EVT"]:
        log("VISION_TASK_EVENT", "drone="+drone, ",".join(f[2:]))
        if len(f)==5 and f[2]=="POLICY" and f[3] in ("PHOTO","FOLLOW") and f[4] in ("0","1"):
            s[("search" if f[3]=="PHOTO" else "person")+"StrictRtk"]=f[4]=="1"
        return
    follow_stage=None
    if len(f)>=3 and f[0]=="TRK" and f[1]=="FOLLOW_EVT":follow_stage=f[2]
    elif len(f)>=4 and f[0]=="TRK" and f[2]=="FOLLOW_EVT":follow_stage=f[3]
    if follow_stage is not None and not follow_stage.startswith("DETECT_"):
        if s.get("lastFollowAudit")!=follow_stage:
            log("VISION_PHASE", "drone="+drone, "FOLLOW", follow_stage);s["lastFollowAudit"]=follow_stage
        if s.get("taskPending"):
            for rid,(kind,strict) in list(s["taskPending"].items()):
                if kind=="person" and follow_stage in ("RECON_TURN","ACQUIRING"):
                    s["personStrictRtk"]=strict
        s["personRunning"]=follow_stage in ("RECON_TURN","RECON_AIM","RECON_VIDEO_WAIT","RECON_ADVANCE","RECON_SEARCH","RECON_SWEEP","RECON_LOCKED","ACQUIRING","LOCKED","TRACKING","HOLD","COAST")
        s["running"]=s.get("routeRunning",False) or s.get("searchRunning",False) or s["personRunning"]
        return
    box_state=None
    if len(f)>=3 and f[0]=="TRK" and f[1]=="BOX_EVT":box_state=f[2]
    elif len(f)>=4 and f[0]=="TRK" and f[2]=="BOX_EVT":box_state=f[3]
    elif len(f)>=5 and f[0]=="TRK" and f[2]=="OK" and f[3]=="BOX":box_state=f[4]
    if box_state is not None:
        if s.get("lastBoxAudit")!=box_state:
            log("VISION_PHASE", "drone="+drone, "PHOTO", box_state, ",".join(f[-2:]));s["lastBoxAudit"]=box_state
        if box_state=="TURN" and s.get("taskPending"):
            for rid,(kind,strict) in list(s["taskPending"].items()):
                if kind=="search":s["searchStrictRtk"]=strict
        s["searchRunning"]=box_state not in ("IDLE","SUCCESS","NOT_FOUND","FAILED","STOPPED")
        s["running"]=(s.get("routeRunning",False) or s.get("personRunning",False)) or s["searchRunning"]
        return
    try:
        if f[0] == "POS" and len(f) >= 6:
            s["lat"] = float(f[1]); s["lon"] = float(f[2]); s["alt"] = float(f[3])
            s["posAt"] = now
            # POS altitude is relative to this aircraft's takeoff point, never MSL.
        elif f[0] == "FLT" and len(f) >= 2:
            s["flt"] = int(f[1])
        elif f[0] == "RTK" and len(f) >= 3:
            fixed = f[2] == "1"
            satellites = int(f[3]) if len(f) >= 4 and f[3].isdigit() else 0
            s["rtkFixed"] = fixed
            s["rtkUsable"] = fixed or int(f[1]) in (5, 34, 50) or satellites >= 25
            if s["rtkUsable"]:
                s["rtkLossSince"] = 0.0
            elif s["rtkLossSince"] == 0.0:
                s["rtkLossSince"] = now
        elif f[0] == "TRK" and ((len(f)>=3 and f[1]=="EVT") or (len(f)>=4 and f[2]=="EVT")):
            ev = f[2] if f[1]=="EVT" else f[3]
            if ev == "RUN":
                s["routeRunning"] = True;s["running"] = True
            elif ev in ("DONE", "ERR", "ABORT", "RTKLOSS"):
                s.setdefault("routePending",{}).clear()
                s["routeRunning"] = False;s["running"] = (s.get("searchRunning",False) or s.get("personRunning",False))
    except (ValueError, IndexError):
        pass

def observe_down(drone, line):
    """web->app 方向: 跟踪任务启停。"""
    f = line.split(",")
    s = st(drone)
    if f[0] == "TRK" and len(f) >= 3:
        if f[2]=="TASK_START":
            log("VISION_TASK_REQUEST", "drone="+drone, "rid="+f[1], ",".join(f[2:]))
            if len(f) in (11,13) and f[3] in ("PHOTO","FOLLOW","ROI_PHOTO","ROI_FOLLOW") and f[9] in ("0","1"):
                # A request is pending until a real native ACK/event, never treated as execution.
                pending=s.setdefault("taskPending",{})
                if len(pending)>=32:pending.pop(next(iter(pending)))
                pending[f[1]]=("search" if f[3] in ("PHOTO","ROI_PHOTO") else "person",f[9]=="1")
        elif f[2]=="TASK_SPEED":
            log("VISION_SPEED_REQUEST", "drone="+drone, "rid="+f[1], ",".join(f[3:]))
        elif f[2] in ("EXEC", "EXEC_V2", "EXEC_RTK"):
            log("ROUTE_REQUEST", "drone="+drone, "rid="+f[1], f[2])
            pending=s.setdefault("routePending",{})
            if len(pending)>=32:pending.pop(next(iter(pending)))
            pending[f[1]]=time.time()
            native=s.setdefault("routeNativePending",{})
            if len(native)>=32:native.pop(next(iter(native)))
            native[f[1]]=f[2]=="EXEC_RTK"
        elif f[2] in ("BOX_START","BOX_START_V2","BOX_START_V3"):
            log("VISION_TASK_REQUEST", "drone="+drone, "rid="+f[1], ",".join(f[2:]))
            s["searchStrictRtk"]=False;s["searchRid"]=f[1];s["searchRunning"]=True;s["running"]=True
        elif f[2] in ("FOLLOW_RECON_V2","FOLLOW_START"):
            log("VISION_TASK_REQUEST", "drone="+drone, "rid="+f[1], ",".join(f[2:]))
            s["personStrictRtk"]=False;s["personRid"]=f[1];s["personRunning"]=True;s["running"]=True
        elif f[2] == "ABORT":
            s["routeRunning"]=False;s["running"]=(s.get("searchRunning",False) or s.get("personRunning",False))

def relay_flight_packet(timestamp, nonce, command):
    encoded = base64.urlsafe_b64encode(command.encode("ascii")).decode("ascii").rstrip("=")
    return f"RF1,{timestamp},{nonce},{encoded}\n"

def aircraft1_flight_packet(channel, line):
    packet = AIRCRAFT1_FLIGHT_PACKET.fullmatch(line)
    app = channel["app"]
    if not packet or not aircraft1_gimbal_key or not app or not app.alive or not app.device_authenticated:
        return None
    timestamp, nonce, encoded, signature = packet.groups()
    now_ms = int(time.time() * 1000)
    issued = int(timestamp)
    if not now_ms - AIRCRAFT1_FLIGHT_AGE_MS <= issued <= now_ms + AIRCRAFT1_FLIGHT_FUTURE_MS:
        return None
    signed = f"m3:flight:v1,1,{timestamp},{nonce},{encoded}".encode("ascii")
    expected = hmac.new(aircraft1_gimbal_key, signed, hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, signature):
        return None
    try:
        command = base64.urlsafe_b64decode(encoded + "=" * (-len(encoded) % 4)).decode("ascii")
    except (ValueError, UnicodeDecodeError):
        return None
    if len(command) > 512 or not all(" " <= char <= "~" for char in command):
        return None
    if command not in AIRCRAFT1_FLIGHT_CONTROLS and not AIRCRAFT1_FLIGHT_TRACK.fullmatch(command):
        return None

    now = time.monotonic()
    for previous, expires in list(aircraft1_flight_nonces.items()):
        if expires <= now:
            del aircraft1_flight_nonces[previous]
    if nonce in aircraft1_flight_nonces or len(aircraft1_flight_nonces) >= 128:
        return None
    aircraft1_flight_nonces[nonce] = now + (AIRCRAFT1_FLIGHT_AGE_MS + AIRCRAFT1_FLIGHT_FUTURE_MS) / 1000
    return command, relay_flight_packet(timestamp, nonce, command)

def sea_level_from_stat(fields):
    if len(fields)<24 or fields[:1]!=["TRK"] or fields[2]!="OK":return None
    try:
        at=fields.index("ALTMSL1")
        return fields[at+1:at+6] if len(fields)>at+5 else None
    except ValueError:return None

def observe_sea_level(s,fields,now):
    s["mslAltitude"]=None;s["mslAt"]=0
    try:
        valid,value,age,relative,source=fields
        if valid!="1" or source!="fused" or any(not str(x).strip() for x in (value,age,relative)):return
        value,age,relative=map(float,(value,age,relative))
        if not all(map(math.isfinite,(value,age,relative))) or not 0<=age<=2500:return
        s["mslAltitude"]=value;s["mslBase"]=value-relative;s["mslAt"]=now-age/1000.0;s["heightSource"]=source
    except (ValueError,TypeError):pass

def route_policy_from_stat(fields):
    if len(fields)<24 or fields[:1]!=["TRK"] or fields[2]!="OK":return None
    try:
        marker=fields.index("TRKPOL1")
        if fields[marker+1]!="status" or fields[11] not in ("0","1"):return None
        age=float(fields[21])
        if not math.isfinite(age) or age<0:return None
        return fields[11]=="1",age
    except (ValueError,IndexError):return None

def fleet_telemetry(line):
    fields = line.split(",")
    if len(fields) < 25 or fields[2] != "OK":
        return []
    try:
        if fields[10] != "1":
            return []
        if "RTKABS1" in fields:
            at=fields.index("RTKABS1")
            native=["RTKABS,"+",".join(fields[at+1:at+8])]
        else:native=[]
        flight = int(fields[13])
        out = native + ([f"FLT,{flight}"] if flight in (0, 1, 2) else [])
        height=sea_level_from_stat(fields)
        if height is not None:out.append("ALTMSL,"+",".join(height))
        else:out.append("ALTMSL,0,0,4294967295,0,fused")
        policy=route_policy_from_stat(fields)
        if policy is not None:
            connected,rtk_age=policy
            out.append("TRKPOL,status,%d,%.0f" % (int(connected),rtk_age))
        age = int(fields[22])
        lat, lon, height, yaw = map(float, (fields[16], fields[17], fields[15], fields[19]))
        if (
            fields[14] == "1" and 0 <= age <= 2500
            and all(map(math.isfinite, (lat, lon, height, yaw)))
            and -90 <= lat <= 90 and -180 <= lon <= 180
            and (abs(lat) > 1e-6 or abs(lon) > 1e-6)
        ):
            out.append(f"POS,{lat:.9f},{lon:.9f},{height:.3f},{yaw:.2f},{int(fields[7])},{int(time.time()*1000)-age}")
        return out
    except (ValueError, IndexError):
        return []

def fleet_telemetry_loop():
    while True:
        time.sleep(1.5)
        with lock:
            apps = [ch["app"] for drone, ch in channels.items() if drone in ("1", "2", "3", "4")]
            now = time.monotonic()
            expired = [drone for drone, at in payload_seen.items() if now - at >= PAYLOAD_TTL_S]
            for drone in expired:
                del payload_seen[drone]
        for app in apps:
            if app and app.alive:
                app.send_text(FLEET_STATUS_REQUEST + "STAT\n")

def receive_payload_presence(conn):
    # Presence reporters have their own credential and never enter the App/command channels.
    conn.sock.settimeout(5)
    fin, op, data = read_frame(conn.sock)
    if not fin or op != 1 or data != b"HB\n":
        return
    with lock:
        payload_seen[conn.drone] = time.monotonic()
    forward_sys(conn.drone, "SYS,PAYLOAD_HEARTBEAT," + conn.drone)
    conn.send_text("SYS,PAYLOAD_ACK\n")

def aircraft1_web_packet(conn, channel, line):
    if AIRCRAFT1_STATUS.fullmatch(line):
        return line + "\n"
    packet = AIRCRAFT1_GIMBAL_PACKET.fullmatch(line)
    app = channel["app"]
    if not packet or not aircraft1_gimbal_key or not app or not app.alive:
        return None
    timestamp, nonce, command, signature = packet.groups()
    now_ms = int(time.time() * 1000)
    if not (now_ms - AIRCRAFT1_GIMBAL_AGE_MS <= int(timestamp) <= now_ms + AIRCRAFT1_GIMBAL_FUTURE_MS):
        return None
    signed = ("m3:gimbal:v1,1," + timestamp + "," + nonce + "," + command).encode("ascii")
    expected = hmac.new(aircraft1_gimbal_key, signed, hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected, signature):
        return None

    now = time.monotonic()
    for previous, expires in list(aircraft1_nonces.items()):
        if expires <= now:
            del aircraft1_nonces[previous]
    if nonce in aircraft1_nonces or len(aircraft1_nonces) >= 24:
        return None

    legacy_app = app.ip != "127.0.0.1"
    pending = channel.get("gimbal_ack")
    if legacy_app and pending and pending[1] is app and pending[3] > now:
        return None
    aircraft1_nonces[nonce] = now + (AIRCRAFT1_GIMBAL_AGE_MS + AIRCRAFT1_GIMBAL_FUTURE_MS) / 1000
    if legacy_app:
        channel["gimbal_ack"] = (conn, app, nonce, now + 8)
        return command + "\n"
    return line + "\n"

def forward(conn, text):
    if conn.role=="web":
        if conn.account_expiry<=time.time():return
        command=text.strip()
        with lock:
            app=channels.get(conn.drone,{}).get("app")
        if not app or not app.alive:
            fields=command.split(",")
            if len(fields)>=3 and fields[0]=="TRK":conn.send_text("TRK,"+fields[1]+",ERROR:app_offline\n")
            return
        if conn.drone=="1" and not app.device_authenticated:
            fields=command.split(",")
            if len(fields)>=3 and fields[0]=="TRK":conn.send_text("TRK,"+fields[1]+",ERROR:control_not_authenticated\n")
            return
        if conn.drone=="1" and (command in ("PITCH_UP","PITCH_DOWN","RECENTER") or command in AIRCRAFT1_FLIGHT_CONTROLS or AIRCRAFT1_FLIGHT_TRACK.fullmatch(command)):
            if aircraft1_gimbal_key is None:return
            ts=str(int(time.time()*1000));nonce=secrets.token_hex(16)
            if command in ("PITCH_UP","PITCH_DOWN","RECENTER"):
                body=','.join(('m3:gimbal:v1','1',ts,nonce,command))
                sig=hmac.new(aircraft1_gimbal_key,body.encode(),'sha256').hexdigest()
                text=','.join(('CG1',ts,nonce,command,sig))+'\n'
            else:
                encoded=base64.urlsafe_b64encode(command.encode('ascii')).decode().rstrip('=')
                body=','.join(('m3:flight:v1','1',ts,nonce,encoded))
                sig=hmac.new(aircraft1_gimbal_key,body.encode(),'sha256').hexdigest()
                text=','.join(('CF1',ts,nonce,encoded,sig))+'\n'
    with lock:
        ch = channels.get(conn.drone)
        if not ch:
            return
        if conn.role == "web":
            if conn.drone == "1" and text.startswith("CF1,"):
                authorized = aircraft1_flight_packet(ch, text.strip())
                if authorized is None:
                    return
                command, text = authorized
                observe_down(conn.drone, command)
            else:
                if conn.drone == "1":
                    text = aircraft1_web_packet(conn, ch, text.strip())
                    if text is None:
                        return
                for line in text.split("\n"):
                    if line.strip():
                        observe_down(conn.drone, line.strip())
            targets = [ch["app"]] if ch["app"] else []
        else:
            if ch["app"] is not conn:
                return
            targets = list(ch["webs"])
            if text.startswith(FLEET_STATUS_REQUEST):
                if not text.startswith(FLEET_STATUS_REQUEST + "OK,"):
                    return
                telemetry = fleet_telemetry(text.strip())
                text = "\n".join(["HB", *telemetry]) + "\n"
            pending = ch.get("gimbal_ack") if conn.drone == "1" else None
            line = text.strip()
            if pending and pending[1] is conn and (line == "OK" or line.startswith("ERROR:")):
                del ch["gimbal_ack"]
                origin, _, nonce, deadline = pending
                if time.monotonic() <= deadline:
                    result = "OK" if line == "OK" else "UNCONFIRMED"
                    targets = [origin]
                    text = f"CG1_ACK,{nonce},{result}\n"
            for line in text.split("\n"):
                if line.strip():
                    observe_up(conn.drone, line.strip())
    for t in targets:
        if t and t.alive:
            t.send_text(text)

def handle(sock, addr):
    conn = None
    registered = False
    try:
        hs = handshake(sock)
        if not hs:
            sock.close()
            return
        role, drone, device_authenticated, expiry = hs
        conn = Conn(sock, role, drone, addr[0], device_authenticated)
        conn.account_expiry=expiry
        if role == "payload":
            receive_payload_presence(conn)
            return
        if not register(conn):
            # 异IP活跃旧连接保留, 新连接被拒: 不记 CONNECT/DISCONNECT, 静默关闭
            conn.close()
            conn = None
            return
        registered = True
        log("CONNECT", role, "drone=" + drone, addr[0])
        if role == "app":
            # 广播给所有网页(带机号): 各机位卡片据此显示真实设备在线
            broadcast_all("SYS,APP_ONLINE," + drone)
            if conn.device_authenticated:
                broadcast_all("SYS,CONTROL_READY," + drone)
        else:
            # 新网页连上: 推送当前各机号 App 在线快照, 无需等下一次上下线
            with lock:
                online = [d for d, ch in channels.items()
                          if ch["app"] and ch["app"].alive]
            for d in sorted(online):
                conn.send_text("SYS,APP_ONLINE," + d + "\n")
            with lock:
                ready = channels.get("1", {}).get("app")
                reported_at = payload_seen.get(drone)
            if reported_at is not None and time.monotonic() - reported_at < PAYLOAD_TTL_S:
                conn.send_text("SYS,PAYLOAD_HEARTBEAT," + drone + "\n")
            if ready and ready.alive and ready.device_authenticated:
                conn.send_text("SYS,CONTROL_READY,1\n")
        buf = b""
        while conn.alive:
            fin, op, payload = read_frame(sock)
            conn.last_rx = time.time()
            if op == 0x8:
                break
            if op == 0x9:
                send_pong(sock, payload)
                continue
            if op == 0xA:
                continue
            if op in (0x1, 0x0):
                buf += payload
                if fin:
                    text = buf.decode("utf-8", "replace")
                    buf = b""
                    for line in text.split("\n"):
                        if line.strip():
                            forward(conn, line + "\n")
    except (ConnectionError, OSError, socket.timeout):
        pass
    finally:
        if conn and registered:
            removed_current_app = unregister(conn)
            log("DISCONNECT", conn.role, "drone=" + conn.drone)
            if removed_current_app:
                broadcast_all("SYS,APP_OFFLINE," + conn.drone)
            conn.close()
        else:
            try:
                sock.close()
            except OSError:
                pass

def forward_sys(drone, msg):
    with lock:
        ch = channels.get(drone)
        webs = list(ch["webs"]) if ch else []
    for w in webs:
        if w.alive:
            w.send_text(msg + "\n")

def broadcast_all(msg):
    with lock:
        webs = [w for ch in channels.values() for w in ch["webs"]]
    for w in webs:
        if w.alive:
            w.send_text(msg + "\n")

def send_abort(drone, reason):
    """向该机 App 链注入 ABORT(与网页下发同路径), 并广播告警。"""
    with lock:
        s = st(drone)
        now = time.time()
        if now - s["lastAbort"] < ABORT_COOLDOWN_S:
            return
        s["lastAbort"] = now
        search_running=s.get("searchRunning",False)
        route_running=s.get("routeRunning",False)
        person_running=s.get("personRunning",False)
        s["routeRunning"]=False;s["running"]=search_running or person_running
        ch = channels.get(drone)
        app = ch["app"] if ch else None
    commands=[]
    if search_running:commands.append("TRK,999,BOX_STOP")
    if person_running:commands.append("TRK,997,FOLLOW_STOP")
    if route_running or not (search_running or person_running):commands.append("TRK,998,ABORT")
    if app and app.alive:
        for command in commands:
            if drone == "1":
                if app.device_authenticated:
                    app.send_text(relay_flight_packet(int(time.time()*1000), secrets.token_hex(16), command))
            else:app.send_text(command+"\n")
    log("SAFETY_ABORT drone=%s reason=%s" % (drone, reason))
    broadcast_all("SYS,SAFE,ABORT,%s,%s" % (drone, reason))

def dist3(a, b):
    now=time.time()
    if native_rtk_ready(a,now) and native_rtk_ready(b,now) and a.get("nativeRtkSource")==b.get("nativeRtkSource"):
        aa,bb=a["nativeRtk"],b["nativeRtk"]
        north=(aa[0]-bb[0])*111320.0
        east=(aa[1]-bb[1])*111320.0*math.cos(math.radians(aa[0]))
        return math.sqrt(north*north+east*east+(aa[2]-bb[2])**2)
    dN = (a["lat"] - b["lat"]) * 111320.0
    dE = (a["lon"] - b["lon"]) * 111320.0 * math.cos(math.radians(a["lat"]))
    # Missing shared altitude gives conservative horizontal separation; independent
    # takeoff-relative heights must never create fictitious vertical clearance.
    now=time.time()
    valid=lambda s: s.get("heightSource")=="fused" and s.get("mslAltitude") is not None and 0<=now-s.get("mslAt",0)<=2.5
    dU=(a["mslAltitude"]-b["mslAltitude"]) if not(a.get("routeNativeRtk") or b.get("routeNativeRtk")) and valid(a) and valid(b) else 0.0
    return math.sqrt(dN * dN + dE * dE + dU * dU)

def needs_rtk(s):
    # Saved routes use the policy advertised by that payload; visual policies are independent.
    return s.get("routeRunning",False) or (s.get("searchRunning",False) and s.get("searchStrictRtk",False)) or (s.get("personRunning",False) and s.get("personStrictRtk",False))

def route_rtk_ready(s,now):
    if s.get("routeRunning",False) and s.get("routeNativeRtk",False) and not native_rtk_ready(s,now):return False
    strict_visual=(s.get("searchRunning",False) and s.get("searchStrictRtk",False)) or (s.get("personRunning",False) and s.get("personStrictRtk",False))
    if strict_visual and not s.get("rtkUsable",False):return False
    if s.get("routeRunning",False) and s.get("routeStatusOnly",False):
        return s.get("rtkStatusConnected",False) and 0<=now-s.get("rtkStatusAt",0)<=2.5
    return bool(s.get("rtkUsable",False))

def safety_loop():
    log("SAFETY monitor started: dist_abort=%.1fm warn=%.1fm require_rtk=%s"
        % (DIST_ABORT, DIST_WARN, REQUIRE_RTK))
    loss_since={}
    while True:
        time.sleep(0.5)
        now = time.time()
        with lock:
            snap = {d: dict(s) for d, s in state.items()}
            appAlive = {d: bool(ch["app"] and ch["app"].alive)
                        for d, ch in channels.items()}
        # 单机检查: 执行中失联 / 掉固定解
        for d, s in snap.items():
            if not s["running"]:
                loss_since.pop(d,None)
                continue
            if not appAlive.get(d):
                send_abort(d, "link_down")
                continue
            if s["posAt"] and now - s["posAt"] > POS_TIMEOUT_S:
                send_abort(d, "pos_timeout")
                continue
            if REQUIRE_RTK and needs_rtk(s):
                if route_rtk_ready(s,now):loss_since.pop(d,None)
                elif now-loss_since.setdefault(d,now)>RTK_LOSS_S:
                    send_abort(d,"rtk_absolute_unavailable" if s.get("routeNativeRtk",False) else "rtk_status_unavailable" if s.get("routeStatusOnly",False) else "rtk_loss")
            else:loss_since.pop(d,None)
        # 两机检查: 至少一机执行中才干预(地面停放不报)
        ds = [d for d, s in snap.items()
              if s["lat"] is not None and now - s["posAt"] < POS_TIMEOUT_S]
        for i in range(len(ds)):
            for j in range(i + 1, len(ds)):
                a, b = ds[i], ds[j]
                sa, sb = snap[a], snap[b]
                if not (sa["running"] or sb["running"]):
                    continue
                if sa["flt"] != 2 and sb["flt"] != 2:
                    continue
                d = dist3(sa, sb)
                if d < DIST_ABORT:
                    send_abort(a, "dist_%.1fm_to_%s" % (d, b))
                    send_abort(b, "dist_%.1fm_to_%s" % (d, a))
                elif d < DIST_WARN:
                    key = (a, b)
                    if not sa["warned"]:
                        sa["warned"] = True
                        log("SAFETY_WARN %s-%s dist=%.1fm" % (a, b, d))
                        broadcast_all("SYS,SAFE,WARN,%s,%s,%.1f" % (a, b, d))
                else:
                    sa["warned"] = False

def main():
    if aircraft1_device_key is None or aircraft1_gimbal_key is None:
        raise RuntimeError("Missing private aircraft 1 control credentials")
    threading.Thread(target=safety_loop, daemon=True).start()
    threading.Thread(target=fleet_telemetry_loop, daemon=True).start()
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", PORT))
    srv.listen(16)
    log("RELAY v2 listening 0.0.0.0:%d" % PORT)
    while True:
        sock, addr = srv.accept()
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        threading.Thread(target=handle, args=(sock, addr), daemon=True).start()

if __name__ == "__main__":
    main()
