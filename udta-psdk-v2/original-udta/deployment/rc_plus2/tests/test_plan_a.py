import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import threading
import time
import unittest
from types import SimpleNamespace
from unittest.mock import patch, Mock

import numpy as np

from deployment.rc_plus2.board.plan_a_capture import BoardCapture
from deployment.rc_plus2.board.field_server import clear_preview_padding, Tracking, process_frames
from scripts.check_plan_a_board import verify
from scripts.plan_a_replay import after_confirmation, score, background_shift


class PlanA(unittest.TestCase):
    def test_no_texture_no_shift(self):
        blank = np.zeros((200, 240, 3), np.uint8)
        self.assertIsNone(background_shift(blank, blank, [0,0,240,200], [50,60,20,10]))

    def test_archive_fault_does_not_stop_publication(self):
        image = np.zeros((960,1280,3), np.uint8)
        image[:120] = image[-120:] = [255,0,255]
        source, models, session, capture = Mock(), Mock(), Mock(), Mock()
        session.consume.return_value = None
        source.get.side_effect = [(2,0,image,10.), (7,0,image,11.), None]
        capture.error = "test fault"
        capture.path = Path("test")
        models.detect.return_value = []
        options = SimpleNamespace(live_command=True, uav_guard=False, max_fps=12,
                                  preview_width=640, preview_quality=65)
        with patch("deployment.rc_plus2.board.field_server.sleep"):
            end = process_frames(options,session,models,Tracking(Mock(),.75),source,lambda:True,9,capture)
        self.assertEqual(end, 17)
        self.assertEqual([p.args[0] for p in session.publish.call_args_list], [11,16])
        capture.consumed.assert_called_once()
        self.assertEqual(capture.consumed.call_args.args[2], [0,120,1280,840])
        self.assertFalse(capture.consumed.call_args.args[1][0].any())
        session.log.assert_any_call("a20_failed", directory="test", error="test fault")

    def test_delay_and_loss(self):
        proposal = dict(stage="proposal", time_s=0., frame=1, box=None)
        a = dict(stage="local", time_s=.1, frame=2, state="tracking", box=[1,1,8,9])
        b = dict(a, time_s=.3, frame=3)
        records = list(after_confirmation([proposal, a, b], .2))
        self.assertIsNone(records[1]["box"])
        self.assertEqual(records[2]["box"], a["box"])
        self.assertEqual(score(records, {2:[], 3:[a["box"]]})["annotated"], 1)
        failed = list(after_confirmation([proposal, dict(a, box=None), b], .2))
        self.assertEqual(failed[-1]["stage"], "reselect")
        self.assertIsNone(failed[-1]["box"])

    def test_storage(self):
        with tempfile.TemporaryDirectory() as root:
            with patch.object(BoardCapture, "reserve", 2**63):
                with self.assertRaises(OSError):
                    BoardCapture(root, "id", 0)
            c = BoardCapture(root, "id", 0)
            c.submit("chunk", b"abc", arrival_ns=0)
            self.assertTrue(c.close())
            with self.assertRaises(ValueError):
                verify(c.path)

    def test_overflow(self):
        with tempfile.TemporaryDirectory() as root:
            pause = threading.Event()
            c = BoardCapture(root, "id", 0, capacity=1)
            with patch.object(c, "check_space", lambda: pause.wait(1)):
                for i in range(3):
                    c.submit("chunk", b"a", arrival_ns=i)
                pause.set()
                self.assertIn("overflow", c.close())
            with self.assertRaises(ValueError):
                verify(c.path)

    @unittest.skipUnless(os.environ.get("A20_TEST_H264"), "Set A20_TEST_H264 to a local raw recording")
    def test_stream(self):
        src = Path(os.environ["A20_TEST_H264"])
        launcher = Path(__file__).resolve().parents[1]/"board/live_mop_source.sh"
        with tempfile.TemporaryDirectory() as root, socket.socket(socket.AF_UNIX) as sock:
            address = root+"/mop.sock"
            sock.bind(address)
            sock.listen(1)

            def send():
                with sock.accept()[0] as peer, src.open("rb") as raw:
                    while data := raw.read(16384):
                        peer.sendall(data)
                        time.sleep(.005)

            sender = threading.Thread(target=send, daemon=True)
            sender.start()
            log = Path(root)/"test.jsonl"
            c = BoardCapture(root, "test", 17)
            with subprocess.Popen(["bash", str(launcher), "--capture-stdin"],
                                  stdin=subprocess.PIPE, stdout=subprocess.PIPE) as proc, log.open("w") as f:
                c.feed(address, proc.stdin)
                i = 0
                while buf := proc.stdout.read(960*1280*3):
                    if i % 3 != 1:
                        im, box = clear_preview_padding(np.frombuffer(buf, np.uint8).reshape(960,1280,3))
                        now = time.monotonic()
                        c.consumed(i, im, box, now)
                        f.write(json.dumps(dict(event="frame", board_id="test", seq=i+17,
                                                decoded_at_monotonic_ns=round(now*1e9), content_box=box))+"\n")
                    i += 1
                self.assertEqual(proc.wait(), 0)
            sender.join(1)
            self.assertIsNone(c.close())
            result = verify(c.path, log)
            print("Archive verification", result)
            self.assertEqual(result["bytes"], src.stat().st_size)
            self.assertEqual(result["decoded"], i)
            self.assertGreater(result["skipped_through_last"], 0)
            log.write_text("")
            with self.assertRaisesRegex(ValueError, "field match"):
                verify(c.path, log)
            with (c.path/"source.h264").open("ab") as raw:
                raw.write(b"bad")
            with self.assertRaisesRegex(ValueError, "SHA"):
                verify(c.path)


if __name__ == "__main__":
    unittest.main()
