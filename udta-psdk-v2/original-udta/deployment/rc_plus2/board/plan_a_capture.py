"""Optional archival tap for the live MOP decoder. No control interfaces."""
from hashlib import sha256
import json
import os
from pathlib import Path
from queue import Full, Queue
import shutil
import socket
from threading import Event, Thread
from time import monotonic_ns
from uuid import uuid4


class BoardCapture:
    """One private directory per decoder process. Missing completion means unusable."""
    reserve = 512 * 1024**2

    def __init__(self, root, board_id, base, capacity=8):
        parent = Path(root)
        if not parent.is_absolute() or not parent.is_dir():
            raise ValueError("Set an absolute, existing recording directory")
        self.path = parent / ("a20-" + uuid4().hex)
        self.path.mkdir(mode=0o700)
        self.check_space()
        self.board_id = board_id
        self.base = base
        self.jobs = Queue(maxsize=capacity)
        self.error = None
        self.stopping = Event()
        self.feeder = None
        self.worker = Thread(target=self.write, daemon=True)
        self.worker.start()

    def check_space(self):
        if shutil.disk_usage(self.path).free < self.reserve:
            raise OSError("Capture disk reserve reached")

    def fail(self, reason):
        if self.error is None:
            self.error = str(reason)

    def submit(self, kind, data, **meta):
        if self.error or self.stopping.is_set():
            return
        try:
            self.jobs.put_nowait((kind, data, meta))
        except Full:
            self.fail("Archive queue overflow")

    def feed(self, socket_path, pipe):
        def pump():
            try:
                with pipe, socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as sock:
                    sock.connect(os.fspath(socket_path))
                    sock.settimeout(.25)
                    while not self.stopping.is_set():
                        try:
                            data = sock.recv(65536)
                        except socket.timeout:
                            continue
                        if not data:
                            break
                        self.submit("chunk", data, arrival_ns=monotonic_ns())
                        pipe.write(data)
            except (OSError, ValueError) as exc:
                if not self.stopping.is_set():
                    self.fail(exc)
        self.feeder = Thread(target=pump, daemon=True)
        self.feeder.start()

    def consumed(self, index, image, box, when):
        # read_live buffers are immutable, padding correction creates its own buffer.
        self.submit("work", image, index=index, seq=self.base + index,
                    decoded_at_monotonic_ns=round(when*1e9), content_box=box)

    def write(self):
        digest = sha256()
        offset = count = 0
        try:
            with (self.path/"source.h264").open("xb") as raw, (self.path/"index.jsonl").open("x") as log:
                while True:
                    item = self.jobs.get()
                    if item is None:
                        break
                    kind, data, meta = item
                    self.check_space()
                    if kind == "chunk":
                        raw.write(data)
                        digest.update(data)
                        meta.update(offset=offset, size=len(data))
                        offset += len(data)
                    else:
                        meta["sha256"] = sha256(memoryview(data)).hexdigest()
                        count += 1
                    log.write(json.dumps(dict(event=kind, **meta))+"\n")
            if not count or not offset:
                self.fail("No processed frames or source bytes")
            result = dict(version=1, board_id=self.board_id, base=self.base,
                          source_bytes=offset, source_sha256=digest.hexdigest(),
                          work_frames=count, error=self.error)
            (self.path/"closed.json").write_text(json.dumps(result)+"\n")
        except Exception as exc:
            self.fail(exc)

    def close(self):
        self.stopping.set()
        if self.feeder:
            self.feeder.join(1)
            if self.feeder.is_alive():
                self.fail("Input thread not stopped")
        if self.worker.is_alive():
            try:
                self.jobs.put(None, timeout=1)
            except Full:
                self.fail("Archive drain timeout")
            self.worker.join(3)
            if self.worker.is_alive():
                self.fail("Archive writer timeout")
        return self.error
