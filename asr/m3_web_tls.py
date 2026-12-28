# -*- coding: utf-8 -*-
"""妙算3 云端作业平台 · HTTPS 服务（静态托管 + 腾讯云实时语音识别签名）

一个进程同时做两件事：
  1) 用 TLS 在 443 端口托管 C:\\wwwroot\\m3 下的页面（浏览器因此具备安全上下文，可以开麦）
  2) 提供 GET /api/asr/sign，用服务端保存的 SecretKey 签发 wss 连接地址

依赖：只用到 Python 3.8 标准库，无需安装任何包。
配置：同目录 asr_config.json  {"appid":"...","secretid":"...","secretkey":"..."}
"""

import m3_account as account
from track_library import handle_get as tracks_get, handle_post as tracks_post
from formation_archive import handle_get as formation_get, handle_post as formation_post, resume_pending
import base64
import hashlib
import hmac
import json
import os
import secrets
import socket
import ssl
import sys
import threading
import time
import urllib.parse
import uuid
import urllib.request
import urllib.error
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from m3_tls_server import ThreadedTLSServer
from ai_planner import ROUTE as AI_PLAN_ROUTE, handle_plan
from uav_v5_decision import handle_post as v5_post

BASE = os.path.dirname(os.path.abspath(__file__))
WEB_ROOT = r"C:\wwwroot\m3"
CERT_FILE = os.path.join(BASE, "cert.pem")
KEY_FILE = os.path.join(BASE, "key.pem")
CONF_FILE = os.path.join(BASE, "asr_config.json")

ASR_HOST = "asr.cloud.tencent.com"
SIGN_TTL = int(os.environ.get("ASR_SIGN_TTL", "300"))

# HTTPS 页面不能直连明文 ws://，这些本机端口通过 /ws?port= 加密转发
WS_PROXY_PORTS = frozenset([8770] + list(range(18766, 18770)))

# 单 IP 并发上限与连接空闲超时：防止半开连接长期占线程把监听套接字拖死
MAX_PER_IP = int(os.environ.get("M3_MAX_PER_IP", "12"))
IDLE_TIMEOUT = int(os.environ.get("M3_IDLE_TIMEOUT", "20"))

_login_failures = {}
_active = {}
_active_lock = threading.Lock()

with open(CONF_FILE, "r", encoding="utf-8") as f:
    CONF = json.load(f)
APP_ID = str(CONF.get("appid", "")).strip()
SECRET_ID = str(CONF.get("secretid", "")).strip()
SECRET_KEY = str(CONF.get("secretkey", "")).strip()


def build_signed_url(params):
    """签名原文 = asr.cloud.tencent.com/asr/v2/<appid>?<参数按字典序拼接，值不编码>"""
    keys = sorted(params.keys())
    raw_query = "&".join("%s=%s" % (k, params[k]) for k in keys)
    sign_origin = "%s/asr/v2/%s?%s" % (ASR_HOST, APP_ID, raw_query)
    digest = hmac.new(SECRET_KEY.encode("utf-8"), sign_origin.encode("utf-8"), hashlib.sha1).digest()
    signature = urllib.parse.quote(base64.b64encode(digest).decode("utf-8"), safe="")
    sent_query = "&".join("%s=%s" % (k, urllib.parse.quote(str(params[k]), safe="")) for k in keys)
    return "wss://%s/asr/v2/%s?%s&signature=%s" % (ASR_HOST, APP_ID, sent_query, signature)


def clamp(raw, default, lo, hi):
    try:
        v = int(raw)
    except (TypeError, ValueError):
        return default
    return max(lo, min(hi, v))


class Handler(SimpleHTTPRequestHandler):
    server_version = "M3Web/1.0"
    timeout = IDLE_TIMEOUT

    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=WEB_ROOT, **kwargs)

    def setup(self):
        ip = self.client_address[0]
        with _active_lock:
            if _active.get(ip, 0) >= MAX_PER_IP:
                raise ConnectionResetError("too many connections from %s" % ip)
            _active[ip] = _active.get(ip, 0) + 1
        try:
            super().setup()
        except Exception:
            self._release_slot()
            raise

    def finish(self):
        try:
            super().finish()
        finally:
            self._release_slot()

    def _release_slot(self):
        ip = self.client_address[0]
        with _active_lock:
            left = _active.get(ip, 0) - 1
            if left > 0:
                _active[ip] = left
            else:
                _active.pop(ip, None)

    def log_message(self, fmt, *args):
        sys.stderr.write("%s %s\n" % (time.strftime("%Y-%m-%d %H:%M:%S"), fmt % args))
        sys.stderr.flush()

    def _send_json(self, status, body):
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def do_HEAD(self):
        if not self._authenticated():return self._redirect("/login")
        return super().do_HEAD()

    def do_OPTIONS(self):
        self.send_response(204)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Headers", "X-Api-Token, Content-Type")
        self.send_header("Access-Control-Allow-Methods", "GET, OPTIONS")
        self.end_headers()

    def _redirect(self, target, cookie=None):
        self.send_response(303)
        self.send_header("Location", target)
        self.send_header("Content-Length", "0")
        if cookie:self.send_header("Set-Cookie", cookie)
        self.end_headers()

    def _login_page(self, error="", status=200):
        body=account.LOGIN.replace("ERROR_TEXT",error).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type","text/html; charset=utf-8")
        self.send_header("Content-Length",str(len(body)))
        self.end_headers();self.wfile.write(body)

    def _authenticated(self):
        return bool(account.expires(self.headers))

    def do_POST(self):
        if not isinstance(self.connection, ssl.SSLSocket):
            return self._redirect("https://122.51.8.93/login")
        if urllib.parse.urlsplit(self.path).path == "/login":
            now=time.monotonic(); ip=self.client_address[0]
            with _active_lock:
                failures=_login_failures.setdefault(ip,[])
                failures[:]=[t for t in failures if now-t<60]
                if len(failures)>=5:return self._login_page("尝试次数过多，请一分钟后重试",429)
            try:
                length=int(self.headers.get("Content-Length","0"))
                if not 0<length<=4096:return self._login_page("登录请求无效",400)
                fields=urllib.parse.parse_qs(self.rfile.read(length).decode("utf-8"))
                valid=account.password_ok(fields.get("username",[""])[0],fields.get("password",[""])[0])
            except (ValueError,UnicodeError):valid=False
            if valid:
                with _active_lock:_login_failures.pop(ip,None)
                return self._redirect("/",account.cookie(account.issue()))
            with _active_lock:_login_failures.setdefault(ip,[]).append(now)
            return self._login_page("账号或密码错误",401)
        if not self._authenticated():return self._send_json(401,{"detail":"请先登录"})
        if v5_post(self, urllib.parse.urlsplit(self.path).path):return
        if formation_post(self, urllib.parse.urlsplit(self.path).path):return
        if tracks_post(self, urllib.parse.urlsplit(self.path).path):return
        if urllib.parse.urlsplit(self.path).path == AI_PLAN_ROUTE:
            if not isinstance(self.connection, ssl.SSLSocket):
                return self._send_json(403, {"detail": "请通过 HTTPS 使用大模型规划。"})
            return handle_plan(self, require_session=True)
        self.send_error(404)

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        if not isinstance(self.connection, ssl.SSLSocket):
            return self._redirect("https://122.51.8.93/login")
        if parsed.path=="/login":return self._login_page()
        if parsed.path=="/logout":return self._redirect("/login",account.cookie("",logout=True))
        role=(urllib.parse.parse_qs(parsed.query).get("role") or [""])[0]
        device_ws=parsed.path=="/ws" and role in ("app","payload")
        if not device_ws and not self._authenticated():
            if parsed.path=="/ws" or parsed.path.startswith("/api/"):return self._send_json(401,{"detail":"请先登录"})
            return self._redirect("/login")
        if formation_get(self, parsed):return
        if tracks_get(self, parsed):return
        if parsed.path == "/ws":
            return self._proxy_ws(parsed)
        if parsed.path == "/api/ai/v5/status":
            try:
                with urllib.request.urlopen("http://127.0.0.1:18715/healthz", timeout=2) as response:
                    state = json.loads(response.read(4096))
                return self._send_json(200, {"ready": state.get("ready") is True, "provider": "desktop", "device": state.get("device"), "busy": state.get("busy") is True})
            except (OSError, ValueError):
                return self._send_json(200, {"ready": False, "provider": "desktop", "detail": "台式机推理服务离线"})
        if parsed.path == "/healthz":
            return self._send_json(200, {
                "ok": True,
                "configured": bool(APP_ID and SECRET_ID and SECRET_KEY),
                "web_root": WEB_ROOT,
            })
        if parsed.path == "/api/asr/sign":
            return self._handle_sign(parsed)
        return super().do_GET()

    def send_response(self, code, message=None):
        super().send_response(code, message)
        # 静态页面禁缓存: 部署新版后浏览器立即生效, 不再拿旧 HTML。
        # 必须在状态行之后发(重写 send_response), 直接 send_header 会排在状态行前损坏响应。
        if getattr(self, "path", "").split("?")[0] not in ("/ws", "/healthz", "/api/asr/sign"):
            self.send_header("Cache-Control", "no-store")

    def _proxy_ws(self, parsed):
        """把 TLS 上的 WebSocket 握手原样转给本机明文端口，随后双向透传字节。

        只转发握手，不解析帧——中转/设备各自负责编解码，这里相当于一条加密隧道。
        """
        q = urllib.parse.parse_qs(parsed.query)
        try:
            port = int((q.get("port") or [""])[0])
        except ValueError:
            return self._send_json(400, {"detail": "缺少 port 参数"})
        if port not in WS_PROXY_PORTS:
            return self._send_json(403, {"detail": "端口不在允许列表: %s" % sorted(WS_PROXY_PORTS)})
        if (self.headers.get("Upgrade") or "").lower() != "websocket":
            return self._send_json(400, {"detail": "需要 WebSocket Upgrade 请求"})

        try:
            upstream = socket.create_connection(("127.0.0.1", port), timeout=10)
        except OSError as exc:
            return self._send_json(502, {"detail": "后端 %d 不可达: %s" % (port, exc)})
        upstream.settimeout(None)

        head = ["GET %s HTTP/1.1" % self.path]
        for key, val in self.headers.items():
            if key.lower() in ("host", "connection", "upgrade"):
                continue
            head.append("%s: %s" % (key, val))
        head += ["Host: 127.0.0.1:%d" % port, "Connection: Upgrade", "Upgrade: websocket"]
        try:
            upstream.sendall(("\r\n".join(head) + "\r\n\r\n").encode("latin-1"))
        except OSError:
            upstream.close()
            return self._send_json(502, {"detail": "握手转发失败"})

        resp = b""
        try:
            while b"\r\n\r\n" not in resp:
                chunk = upstream.recv(4096)
                if not chunk:
                    break
                resp += chunk
        except OSError:
            pass
        if not resp:
            upstream.close()
            return self._send_json(502, {"detail": "后端无响应"})
        self.wfile.write(resp)
        self.wfile.flush()
        if not resp.startswith(b"HTTP/1.1 101"):
            self.log_message("WS 转发被后端拒绝 port=%d: %s", port, resp.split(b"\r\n")[0])
            upstream.close()
            return

        self.close_connection = True
        self.connection.settimeout(None)
        tail = resp.split(b"\r\n\r\n", 1)[1]
        if tail:
            self.connection.sendall(tail)
        # 保活: 每15s向浏览器发 WS ping(浏览器自动回 pong), 防 NAT 空闲断流,
        # 并让服务端发现半开死连接; 120s 无客户端数据则清理该隧道释放名额。
        shared = {"last_client": time.time(), "stop": False}

        def keepalive():
            while not shared["stop"]:
                time.sleep(15)
                if shared["stop"]:
                    break
                if time.time() - shared["last_client"] > 120:
                    try:
                        self.connection.close()
                    except OSError:
                        pass
                    break
                try:
                    self.connection.sendall(b"\x89\x00")  # WS ping, 空载荷
                except OSError:
                    break

        threading.Thread(target=self._client_to_upstream, args=(upstream, shared), daemon=True).start()
        threading.Thread(target=keepalive, daemon=True).start()
        try:
            while True:
                data = upstream.recv(65536)
                if not data:
                    break
                self.connection.sendall(data)
        except OSError:
            pass
        finally:
            shared["stop"] = True
            try:
                upstream.close()
            except OSError:
                pass

    def _client_to_upstream(self, upstream, shared):
        try:
            while True:
                data = self.rfile.read1(65536)
                if not data:
                    break
                shared["last_client"] = time.time()
                upstream.sendall(data)
        except (OSError, ValueError):
            pass
        finally:
            try:
                upstream.shutdown(socket.SHUT_WR)
            except OSError:
                pass

    def _handle_sign(self, parsed):
        if not (APP_ID and SECRET_ID and SECRET_KEY):
            return self._send_json(500, {"detail": "服务端未配置 asr_config.json"})
        q = urllib.parse.parse_qs(parsed.query)
        pick = lambda k, d: (q.get(k) or [d])[0]

        now = int(time.time())
        params = {
            "secretid": SECRET_ID,
            "timestamp": str(now),
            "expired": str(now + SIGN_TTL),
            "nonce": str(secrets.randbelow(10 ** 8) + 1),
            "engine_model_type": pick("engine_model_type", "16k_zh"),
            "voice_id": str(uuid.uuid4()),
            "voice_format": str(clamp(pick("voice_format", 1), 1, 1, 16)),
            "needvad": str(clamp(pick("needvad", 1), 1, 0, 1)),
            "vad_silence_time": str(clamp(pick("vad_silence_time", 1000), 1000, 500, 2000)),
            "max_speak_time": str(clamp(pick("max_speak_time", 60000), 60000, 5000, 90000)),
            "filter_punc": str(clamp(pick("filter_punc", 0), 0, 0, 1)),
            "convert_num_mode": str(clamp(pick("convert_num_mode", 1), 1, 0, 3)),
        }
        hotword = pick("hotword_list", "")
        if hotword:
            params["hotword_list"] = hotword

        self._send_json(200, {
            "appid": APP_ID,
            "voice_id": params["voice_id"],
            "engine_model_type": params["engine_model_type"],
            "expired": now + SIGN_TTL,
            "ws_url": build_signed_url(params),
        })


def serve_http():
    """80 与 443 各自独立提供同一份站点：任一端故障，另一端仍能打开页面。

    80 是明文入口，页面上的语音功能会因非安全上下文不可用（页面自身有提示）。
    """
    try:
        srv = ThreadingHTTPServer(("0.0.0.0", 80), Handler)
    except OSError as exc:
        print("80 端口未启用（被占用或无权限）: %s" % exc, flush=True)
        return
    print("HTTP 80 备用入口已启动（与 443 同一站点，开麦仍需 https）", flush=True)
    srv.serve_forever()


def main():
    threading.Thread(target=serve_http, daemon=True).start()
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.load_cert_chain(certfile=CERT_FILE, keyfile=KEY_FILE)
    httpd = ThreadedTLSServer(("0.0.0.0", 443), Handler, ctx, IDLE_TIMEOUT)
    print("HTTPS 服务已启动: https://0.0.0.0:443  root=%s" % WEB_ROOT, flush=True)
    resume_pending()
    httpd.serve_forever()


if __name__ == "__main__":
    main()
