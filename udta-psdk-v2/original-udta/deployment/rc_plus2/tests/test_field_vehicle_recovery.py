"""Vehicle identity and metadata deadline regression tests."""
from io import StringIO
from threading import Thread
from time import monotonic
from types import SimpleNamespace
import unittest

import cv2
import numpy as np
from deployment.rc_plus2.board import field_priority as field


class BoxTracker:
    """Controlled prediction for isolating the association rules."""
    def initialize(self, image, info):
        self.box = info["init_bbox"]

    def track(self, image):
        return {"target_bbox": self.box}


class VehicleRecoveryTest(unittest.TestCase):
    def setUp(self):
        self.box = [24, 44, 96, 58]
        self.image = np.zeros((160, 300, 3), np.uint8)
        cv2.rectangle(self.image, (24, 44), (119, 101), (24, 130, 18), -1)
        self.tracker = field.Tracking(BoxTracker(), .75)
        self.tracker.start(self.image, "car", self.box, 1)
        self.target = self.tracker.target.track_id

    def update(self, when, detections, image=None):
        locked = self.tracker.update(self.image if image is None else image, detections, when)
        self.assertEqual(self.tracker.target.track_id, self.target)
        return locked

    def test_category_change_stays_same_identity(self):
        self.assertEqual(self.update(1.1, [("bus", self.box, .85)])[0], "car")
        self.assertEqual(self.update(1.2, [("truck", self.box, .85)])[0], "car")

    def test_nearly_identical_cross_class_detections_are_one_vehicle(self):
        items = [("car", self.box, .60), ("truck", [25,44,96,57], .85)]
        self.assertEqual(self.update(1.1, items)[0], "car")

    def test_occlusion_no_output_then_three_confirmations(self):
        car = ("car", self.box, .9)
        occluder = ("person", [46, 35, 49, 82], .91)
        for step in range(1, 8):
            self.assertIsNone(self.update(1+step*.1, [occluder]))
        self.assertIsNone(self.update(1.8, [car, occluder]))
        self.assertIsNone(self.update(1.9, [car]))
        self.assertIsNone(self.update(2.0, [car]))
        self.assertEqual(self.update(2.1, [car])[0], "car")
        self.assertEqual(self.tracker.association_reason, "vehicle_original_reacquired")

    def test_near_competitor_blocks_confirmation(self):
        for step in range(1, 8):
            self.assertIsNone(self.update(1+step*.1, []))
        for step in range(8, 14):
            self.assertIsNone(self.update(1+step*.1, [
                ("car", self.box, .9), ("car", [41,44,96,58], .89)]))

    def test_continuity_cannot_jump_to_sudden_similar_box(self):
        self.assertIsNone(self.update(1.1, []))
        far = [174,44,96,58]
        self.tracker.tracker.box = far
        similar = np.roll(self.image, 150, axis=1)
        for step in range(2, 10):
            self.assertIsNone(self.update(1+step*.1, [("car", far, .92)], similar))

    def test_missing_frames_invalidate_continuity(self):
        for step in range(1, 8):
            self.assertIsNone(self.update(1+step*.1, []))
        for when in (2.05, 2.15, 2.25, 2.35):
            self.assertIsNone(self.update(when, [("car", self.box, .90)]))


class MetadataDeadlineTest(unittest.TestCase):
    def setUp(self):
        self.session = field.Session(StringIO(), "replay")
        self.ticket = 2000000000
        self.image = np.zeros((72, 128, 3), np.uint8)
        self.track = SimpleNamespace(state="idle", target=None, association_reason=None)

    def publish(self, index=0, captured=None):
        self.session.publish(index, self.image, b"", [], self.track, None, 0,
                             [0,0,128,72], monotonic() if captured is None else captured,
                             diagnostics={"ground_priority": True})

    def test_no_image_returns_within_deadline(self):
        start = monotonic()
        self.assertIsNone(self.session.get(self.ticket, metadata_only=True))
        self.assertLess(monotonic()-start, .36)

    def test_old_selection_epoch_never_served(self):
        self.publish()
        self.assertTrue(self.session.command("clear"))
        self.assertIsNone(self.session.get(self.ticket, metadata_only=True))

    def test_new_frame_during_wait_is_served(self):
        from time import sleep
        def later():
            sleep(.06)
            self.publish()
        thread = Thread(target=later)
        thread.start()
        try:
            self.assertIsNotNone(self.session.get(self.ticket, metadata_only=True))
        finally:
            thread.join()


if __name__ == "__main__":
    unittest.main()
