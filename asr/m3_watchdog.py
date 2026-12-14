# -*- coding: utf-8 -*-
"""妙算3 平台巡检：每 5 分钟检查 443/8770/7000，不可用就结束并重启对应计划任务。

只做自愈，不改配置；每次动作写 C:\\asr\\watchdog.log（最多保留 400 行）。
"""

import socket
import ssl
import subprocess
import time
import urllib.request

LOG = r"C:\asr\watchdog.log"
MAX_LINES = 400
TASKS = [
    ("m3tls", [443]),
    ("m3relay", [8770]),
    ("frps", [7000]),
]


def log(msg):
    line = "%s %s" % (time.strftime("%Y-%m-%d %H:%M:%S"), msg)
    print(line, flush=True)
    try:
        with open(LOG, "a", encoding="utf-8-sig") as f:
            f.write(line + "\n")
        with open(LOG, "r", encoding="utf-8-sig", errors="replace") as f:
            lines = f.readlines()
        if len(lines) > MAX_LINES:
            with open(LOG, "w", encoding="utf-8-sig") as f:
                f.writelines(lines[-MAX_LINES:])
    except OSError:
        pass


def tcp_ok(port, host="127.0.0.1", timeout=5):
    try:
        sock = socket.create_connection((host, port), timeout)
        sock.close()
        return True
    except OSError:
        return False


def tls_ok(timeout=8):
    try:
        ctx = ssl._create_unverified_context()
        resp = urllib.request.urlopen("https://127.0.0.1/healthz", context=ctx, timeout=timeout)
        return resp.status == 200
    except Exception:
        return False


def run(cmd):
    try:
        subprocess.run(cmd, capture_output=True, timeout=40)
    except Exception as exc:
        log("执行 %s 失败: %r" % (" ".join(cmd), exc))


def main():
    for task, ports in TASKS:
        healthy = all(tcp_ok(p) for p in ports)
        if task == "m3tls":
            healthy = healthy and tls_ok()
        if healthy:
            continue
        log("%s 不可用（端口 %s），结束并重启" % (task, ports))
        run(["schtasks", "/end", "/tn", task])
        time.sleep(2)
        run(["schtasks", "/run", "/tn", task])
        time.sleep(6)
        again = all(tcp_ok(p) for p in ports)
        if task == "m3tls":
            again = again and tls_ok()
        log("%s 重启后%s" % (task, "已恢复" if again else "仍不可用，需人工检查"))


if __name__ == "__main__":
    main()
