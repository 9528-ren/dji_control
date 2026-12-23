"""Verify frame age at the JPEG/metadata transport boundary, without a camera."""
import io
import json
import struct
import unittest
from types import SimpleNamespace
from unittest.mock import patch

import numpy as np

from deployment.rc_plus2.board.field_server import Session


class PreviewFreshnessTest(unittest.TestCase):
    def test_manual_selection_reference_has_its_own_bounded_age(self):
        audit = io.StringIO()
        session = Session(audit, "live")
        image = np.zeros((360, 640, 3), dtype=np.uint8)
        objects = [("person", (40, 60, 80, 160), .95)]
        session.history.append((42, 20., image, objects))
        # Measured failed request: 935.152416 ms after publication, beyond old 800 ms.
        with patch("deployment.rc_plus2.board.field_server.monotonic", return_value=20.935152416):
            self.assertTrue(session.command("select", 42, 0))
        action, seed, item = session.consume()
        self.assertEqual(action, "select")
        self.assertIs(seed, image)
        self.assertEqual(item, objects[0])
        with patch("deployment.rc_plus2.board.field_server.monotonic", return_value=22.001):
            self.assertFalse(session.command("select", 42, 0))
        with patch("deployment.rc_plus2.board.field_server.monotonic", return_value=19.9):
            self.assertFalse(session.command("select", 42, 0))
        with patch("deployment.rc_plus2.board.field_server.monotonic", return_value=20.5):
            self.assertFalse(session.command("select", 42, 1))
            self.assertFalse(session.command("select", 99, 0))
        self.assertIsNone(session.consume(), "rejected references must not enqueue a selection")
        events = [json.loads(line) for line in audit.getvalue().splitlines()]
        self.assertAlmostEqual(events[0]["reference_published_age_ms"], 935.15)
        self.assertEqual(events[-1]["reason"], "reference_not_in_history")

    def test_cached_jpeg_ages_and_remains_paired_with_original_boxes(self):
        session = Session(io.StringIO(), "live")
        image = np.zeros((360, 640, 3), dtype=np.uint8)
        jpeg = b"\xff\xd8paired-original-image\xff\xd9"
        tracking = SimpleNamespace(state="tracking", target=SimpleNamespace(track_id="original",kind="person"),
                                   association_reason=None)
        with patch("deployment.rc_plus2.board.field_server.monotonic", return_value=20.):
            session.publish(7, image, jpeg, [("person", (40, 60, 80, 160), .95)], tracking,
                            ("person", (40, 60, 80, 160)), 80, [0, 0, 640, 360], 19.7)
            packet = session.get(6)
        length = struct.unpack(">I", packet[:4])[0]
        first = json.loads(packet[4:4 + length])
        self.assertEqual(first["source_age_ms"], 300.)
        self.assertEqual(packet[4 + length:], jpeg)
        with patch("deployment.rc_plus2.board.field_server.monotonic", return_value=20.2):
            packet = session.get(6)
            metadata = json.loads(session.get(6, metadata_only=True))
        length = struct.unpack(">I", packet[:4])[0]
        second = json.loads(packet[4:4 + length])
        self.assertEqual(second["source_age_ms"], 500.)
        self.assertEqual(second, metadata)
        self.assertEqual(packet[4 + length:], jpeg)
        for key in ("seq", "locked", "objects", "track_id", "decoded_at_unix_ns", "source_size"):
            self.assertEqual(first[key], second[key])
        self.assertEqual(first["board_wait_ms"], 0.)
        self.assertNotIn("source_age_ms", session.packet[3], "cached source data stays unchanged")


if __name__ == "__main__":
    unittest.main()
