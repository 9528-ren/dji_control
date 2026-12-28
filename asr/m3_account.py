"""Shared operator login for HTTPS and fleet WebSocket connections."""
import base64, hashlib, hmac, json, secrets, time
from pathlib import Path
from http.cookies import SimpleCookie

CONFIG = json.loads(Path(__file__).with_name('m3_account_secret.json').read_text())
COOKIE = '__Host-m3_session'
TTL = 8 * 3600

def password_ok(username, password):
    digest = hashlib.pbkdf2_hmac('sha256', password.encode(), bytes.fromhex(CONFIG['salt']), CONFIG['iterations']).hex()
    return hmac.compare_digest(username, CONFIG['username']) and hmac.compare_digest(digest, CONFIG['password_hash'])

def issue():
    value = base64.urlsafe_b64encode(json.dumps([CONFIG['username'], int(time.time())+TTL, secrets.token_hex(16)]).encode()).decode().rstrip('=')
    return value+'.'+hmac.new(bytes.fromhex(CONFIG['session_key']),value.encode(),'sha256').hexdigest()

def expires(headers):
    try:
        cookie=SimpleCookie();cookie.load(headers.get('Cookie', headers.get('cookie','')))
        raw=cookie[COOKIE].value
        if len(raw)>1024:return 0
        value, signature=raw.split('.')
        wanted=hmac.new(bytes.fromhex(CONFIG['session_key']),value.encode(),'sha256').hexdigest()
        if not hmac.compare_digest(signature,wanted):return 0
        username, expiry, nonce=json.loads(base64.urlsafe_b64decode(value+'='*(-len(value)%4)))
        if username!=CONFIG['username'] or not time.time()<expiry<=time.time()+TTL:return 0
        origin=headers.get('Origin',headers.get('origin',''))
        if origin and origin not in ('https://122.51.8.93','https://122.51.8.93:443'):return 0
        return expiry
    except (KeyError,ValueError,TypeError):return 0

def cookie(value, logout=False):
    return COOKIE+'='+value+'; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age='+str(0 if logout else TTL)

LOGIN = '''<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>无人机控制平台登录</title><style>body{background:#111827;color:#eee;font:18px system-ui;display:grid;place-items:center;min-height:95vh}form{width:min(82vw,360px);padding:25px;border:1px solid #334155;border-radius:16px}input,button{box-sizing:border-box;width:100%;padding:14px;margin:9px 0;border-radius:8px;border:1px solid #475569;font:inherit}button{background:#38bdf8;color:#082f49;cursor:pointer}.error{color:#fca5a5}</style><form action="/login" method="post"><h2>无人机控制平台</h2><label>账号<input name="username" autocomplete="username" required maxlength="80"></label><label>密码<input name="password" type="password" autocomplete="current-password" required maxlength="256"></label><button>登录</button><p class="error">ERROR_TEXT</p></form></html>'''
