import io
import json
import struct
import unittest
from concurrent.futures import ThreadPoolExecutor
from threading import Event
from time import monotonic
from types import SimpleNamespace

import numpy as np

from deployment.rc_plus2.board.field_server import Session


class DeferredPreviewTest(unittest.TestCase):
    def setUp(self):
        self.session = Session(io.StringIO(), "live")
        self.started, self.release = Event(), Event()

    def slow(self):
        self.started.set()
        if not self.release.wait(3):
            raise TimeoutError("blocked publisher")
        return b"first", [32, 32], 60

    def publish(self, seq, jpeg):
        tracking = SimpleNamespace(target=None, state="idle", association_reason=None)
        self.session.publish(seq, np.zeros((32,32,3), np.uint8), jpeg, [], tracking, None,
                             1, [0,0,32,32], monotonic())

    def test_nonblocking_and_paired(self):
        self.publish(1, self.slow)
        first = json.loads(self.session.get(0, True))
        self.assertFalse(self.started.is_set())
        with ThreadPoolExecutor(2) as pool:
            pending = pool.submit(self.session.get, 0)
            try:
                self.assertTrue(self.started.wait(1))
                pool.submit(self.publish, 2, b"second").result(1)
                self.assertEqual(json.loads(self.session.get(1, True))["seq"], 2)
            finally:
                self.release.set()
            packet = pending.result(1)
        end = 4+struct.unpack(">I", packet[:4])[0]
        meta = json.loads(packet[4:end])
        self.assertEqual(packet[end:], b"first")
        self.assertEqual(meta["jpeg_bytes"], 5)
        self.assertEqual(meta["seq"], 1)
        self.assertEqual(meta["decoded_at_monotonic_ns"], first["decoded_at_monotonic_ns"])
        self.assertGreaterEqual(meta["source_age_ms"], meta["jpeg_encode_ms"])

    def test_clear_or_reset_discards_inflight_jpeg(self):
        for cancel in (self.session.reset, lambda: self.session.command("clear")):
            self.started.clear()
            self.release.clear()
            self.publish(1, self.slow)
            with ThreadPoolExecutor(1) as pool:
                pending = pool.submit(self.session.get, 0)
                self.assertTrue(self.started.wait(1))
                cancel()
                self.release.set()
                self.assertIsNone(pending.result(1))
