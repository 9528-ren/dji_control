import io
import json
import time
import unittest
import zipfile
from concurrent.futures import ThreadPoolExecutor
from threading import Event
from types import SimpleNamespace
from unittest.mock import patch

import cv2
import numpy as np

from deployment.rc_plus2.board.field_server import Session
from scripts.plan_a_candidates import measure
from scripts.check_plan_a_capture import check


class ReviewTest(unittest.TestCase):
    def test_capture_only_does_not_trust_marker_alone(self):
        for flags in ([], [True], [True,True], [False], [1], [None]):
            buf = io.BytesIO()
            rows = [dict(event="session_open",detail=dict(capture_only=v)) for v in flags]
            rows.append(dict(event="visual_follow_authorized"))
            with zipfile.ZipFile(buf,"w") as z:
                z.writestr("session.jsonl","\n".join(map(json.dumps,rows)))
            issues = check(buf, [], False, True)["issues"]
            self.assertIn("flight_events_in_passive_session", issues)
            self.assertEqual("capture_only_build_unverified" in issues, not (len(flags)==1 and flags[0] is True))
            self.assertNotIn("capture_only_build_unverified",check(buf,[],True)["issues"])

    def setUp(self):
        self.session = Session(io.StringIO(), "live")
        self.image = np.zeros((240,320,3), np.uint8)
        self.objects = [("uav",[5+i*60,15,16,9],.1) for i in range(4)]
        self.publish(10)

    def publish(self, seq):
        tracker = SimpleNamespace(state="idle", target=None, association_reason=None)
        self.session.publish(seq, self.image if seq == 10 else self.image.copy(), b"live",
                             [],tracker,None,20,[0,0,320,240],time.monotonic(),proposals=self.objects)

    def test_original_selection_while_publishing(self):
        ready, release = Event(), Event()
        encode = cv2.imencode

        def slow(*args):
            ready.set()
            release.wait(3)
            return encode(*args)

        with ThreadPoolExecutor(2) as pool, patch.object(cv2, "imencode", side_effect=slow):
            request = pool.submit(self.session.get, -12, True)
            try:
                self.assertTrue(ready.wait(1))
                pool.submit(self.publish, 11).result(timeout=1)
                self.assertEqual(self.session.packet[0], 11)
            finally:
                release.set()
            packet = json.loads(request.result(timeout=1))
        self.assertEqual(packet["seq"], 10)
        self.assertTrue(packet["review_only"])
        self.assertEqual([p["id"] for p in packet["uav_proposals"]], [0,1,2,3])
        self.assertFalse(self.session.command("select",10,-5))
        self.assertTrue(self.session.command("select",10,-4))
        _, image, choice = self.session.consume()
        self.assertIs(image, self.image)
        self.assertEqual(choice, self.objects[3])

    def test_reset_during_encode(self):
        encode = cv2.imencode

        def reset(*args):
            self.session.reset()
            return encode(*args)

        with patch.object(cv2, "imencode", side_effect=reset):
            self.assertIsNone(self.session.get(-12))
        self.assertFalse(self.session.command("select",10,-1))

    def test_one_to_one(self):
        box = [10, 20, 26, 29, .8]
        stats = measure([box,box], [box[:4]])
        self.assertEqual((stats["hits"],stats["unmatched"]), (1,1))
        self.assertEqual(measure([box],[])["negative_shown"],1)
        self.assertEqual(measure([],[])["negative_shown"],0)
