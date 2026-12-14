#!/usr/bin/env python3
"""Report the local payload service running to the cloud without a command channel."""

import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import socket
import ssl
import struct
import subprocess
import time
from urllib.parse import urlencode, urlsplit


INTERVAL = 5
GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"


def service_running(name):
    info = subprocess.run(
        ["systemctl", "--user", "show", name, "--no-pager",
         "--property=ActiveState", "--property=SubState", "--property=MainPID"],
        capture_output=True, text=True, timeout=5, check=True,
    )
    values = dict(line.split("=", 1) for line in info.stdout.splitlines() if "=" in line)
    return (
        values.get("ActiveState") == "active"
        and values.get("SubState") == "running"
        and int(values.get("MainPID", "0")) > 0
    )


def read_exact(stream, length):
    data = stream.read(length)
    if len(data) != length:
        raise ConnectionError("incomplete response")
    return data


def report(origin, context, drone, key):
    path = "/ws?" + urlencode({"port": "8770", "role": "payload", "drone": drone})
    nonce = base64.b64encode(os.urandom(16)).decode("ascii")
    expected = base64.b64encode(hashlib.sha1((nonce + GUID).encode("ascii")).digest()).decode("ascii")
    request = (
        f"GET {path} HTTP/1.1\r\nHost: {origin.netloc}\r\n"
        "Connection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Version: 13\r\n"
        f"Sec-WebSocket-Key: {nonce}\r\nX-M3-Payload-Key: {key}\r\n\r\n"
    ).encode("ascii")
    with socket.create_connection((origin.hostname, origin.port or 443), timeout=6) as tcp:
        with context.wrap_socket(tcp, server_hostname=origin.hostname) as connected:
            connected.sendall(request)
            with connected.makefile("rb") as stream:
                status = stream.readline(512)
                if not status.startswith(b"HTTP/1.1 101 "):
                    raise ConnectionError("relay rejected presence connection")
                headers = {}
                for _ in range(32):
                    line = stream.readline(1024)
                    if line == b"\r\n":
                        break
                    name, sep, value = line.partition(b":")
                    if not sep:
                        raise ConnectionError("invalid upgrade response")
                    headers[name.lower()] = value.strip()
                else:
                    raise ConnectionError("upgrade response too large")
                if headers.get(b"sec-websocket-accept", b"").decode("ascii") != expected:
                    raise ConnectionError("invalid WebSocket upgrade")
                payload = b"HB\n"
                mask = os.urandom(4)
                data = bytes(value ^ mask[index % 4] for index, value in enumerate(payload))
                connected.sendall(struct.pack("!BB", 0x81, 0x80 | len(payload)) + mask + data)
                opcode, length = read_exact(stream, 2)
                if opcode != 0x81 or length > 64 or read_exact(stream, length) != b"SYS,PAYLOAD_ACK\n":
                    raise ConnectionError("presence not acknowledged")


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--config", required=True, type=Path)
    config = json.loads(args.parse_args().config.read_text(encoding="utf-8"))
    origin = urlsplit(config["origin"])
    drone = str(config["drone"])
    key = config["key"]
    service = config.get("service", "m3-mop-r1.service")
    if origin.scheme != "https" or not origin.hostname or origin.username or origin.password \
            or origin.query or origin.fragment or origin.path not in ("", "/"):
        raise ValueError("configure an HTTPS control-console origin")
    if drone not in ("1", "2", "3", "4") or not re.fullmatch(r"[a-f0-9]{64}", key):
        raise ValueError("invalid aircraft identity or presence credential")
    if not re.fullmatch(r"[A-Za-z0-9_.@-]+\.service", service):
        raise ValueError("invalid local payload service name")
    context = ssl.create_default_context(cafile=config["ca"])
    last = None
    while True:
        try:
            if service_running(service):
                report(origin, context, drone, key)
                state = "payload service online and reported"
            else:
                state = "waiting for the local payload service"
        except (OSError, ValueError, subprocess.SubprocessError):
            state = "payload presence check failed; will retry"
        if state != last:
            print(state, flush=True)
            last = state
        time.sleep(INTERVAL)


if __name__ == "__main__":
    main()