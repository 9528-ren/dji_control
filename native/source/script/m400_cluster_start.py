#!/usr/bin/env python3
"""Wait for the DJI USB backend and report real PSDK startup readiness."""
import os
import signal
import subprocess
import sys
import time
from pathlib import Path

BACKEND_TIMEOUT = 120
INIT_TIMEOUT = 90
POLL_INTERVAL = 1
stopping = False
child = None


def notify(status, ready=False):
    print('cluster startup: ' + status, flush=True)
    if os.environ.get('NOTIFY_SOCKET'):
        args = ['/usr/bin/systemd-notify', '--status=' + status]
        if ready:
            args.append('--ready')
        subprocess.run(args, check=True, timeout=4)


def on_stop(signum, _frame):
    global stopping
    stopping = True
    if child is not None and child.poll() is None:
        child.send_signal(signum)


def backend_ready():
    try:
        active = subprocess.run(
            ['systemctl', 'is-active', '--quiet', 'dji_sdk_agent.service'],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=3).returncode == 0
        endpoints = all(os.access('/dev/usb-ffs/bulk2/' + name, os.R_OK | os.W_OK)
                        for name in ('ep0', 'ep1', 'ep2'))
        return active and endpoints and Path('/tmp/psdk_app_mgr.sock').is_socket()
    except (OSError, subprocess.TimeoutExpired):
        return False


def wait_backend():
    notify('Waiting for DJI SDK agent and USB endpoints')
    deadline = time.monotonic() + BACKEND_TIMEOUT
    stable_since = None
    while not stopping and time.monotonic() < deadline:
        if backend_ready():
            if stable_since is None:
                stable_since = time.monotonic()
            if time.monotonic() - stable_since >= 3:
                return True
        else:
            stable_since = None
        time.sleep(POLL_INTERVAL)
    return False


class NewLog:
    def __init__(self, path):
        self.path = path
        self.inode = None
        self.offset = 0
        self.data = b''
        if path.exists():
            stat = path.stat()
            self.inode, self.offset = stat.st_ino, stat.st_size

    def read(self):
        try:
            with self.path.open('rb') as stream:
                stat = os.fstat(stream.fileno())
                if self.inode != stat.st_ino or stat.st_size < self.offset:
                    self.offset = 0
                self.inode = stat.st_ino
                stream.seek(self.offset)
                self.data = (self.data + stream.read())[-262144:]
                self.offset = stream.tell()
        except FileNotFoundError:
            pass
        return self.data


def stop_child():
    if child is None or child.poll() is not None:
        return
    child.terminate()
    try:
        child.wait(timeout=8)
    except subprocess.TimeoutExpired:
        child.kill()
        child.wait(timeout=2)


def supervise(base):
    global child
    if not wait_backend():
        if not stopping:
            notify('DJI backend did not become ready; retrying through systemd')
        return 0 if stopping else 1
    if stopping:
        return 0
    cursor = NewLog(base / 'log/m3_widget_gimbal.log')
    notify('Initializing PSDK and MOP channel 8888')
    child = subprocess.Popen([str(base / 'm3_widget_gimbal'),
                              'cfg/m3_gimbal.cfg', 'log/m3_widget_gimbal.log'], cwd=str(base))
    deadline = time.monotonic() + INIT_TIMEOUT
    try:
        while not stopping and time.monotonic() < deadline:
            if child.poll() is not None:
                notify('PSDK exited before initialization completed')
                return child.returncode if child.returncode > 0 else 1
            data = cursor.read()
            if b'pipeline init ok' in data and b'mop cmd server started channel=8888' in data:
                notify('PSDK initialized; MOP channel 8888 ready', ready=True)
                # The timeout applies only to startup, never to an active flight.
                code = child.wait()
                return 0 if stopping else (code if code >= 0 else 128 - code)
            time.sleep(POLL_INTERVAL)
        if not stopping:
            notify('PSDK initialization timed out; retrying through systemd')
        return 0 if stopping else 1
    finally:
        stop_child()


if __name__ == '__main__':
    signal.signal(signal.SIGTERM, on_stop)
    signal.signal(signal.SIGINT, on_stop)
    sys.exit(supervise(Path(__file__).resolve().parent))
