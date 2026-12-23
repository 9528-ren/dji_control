import unittest
from threading import Event, Thread
from types import SimpleNamespace

import numpy as np

from deployment.rc_plus2.board.r3_review import Review
from deployment.rc_plus2.board.r3_serial import SerialReview


class TestSerialReview(unittest.TestCase):
    def setUp(self):
        self.now = 0.
        self.calls = []
        self.image = np.zeros((480, 640, 3), np.uint8)
        self.area = (0, 0, 640, 480)
        self.box = [100, 100, 20, 15]
        self.slow_init = False
        self.inference_fails = False
        self.session = SerialReview(self.search, self.create, lambda: self.now)

    def search(self, image, area):
        self.calls.append('search')
        self.now += .36
        return [[100, 100, 120, 115, .8]]

    def create(self, area):
        self.calls.append('create')
        review = Review()

        def initialize(image, box, seq, stamp):
            review.select(seq, stamp)
            self.calls.append('initialize')
            self.now += .16 if self.slow_init else .002

        def observe(image, stamp, remaining):
            self.calls.append('observe')
            if self.inference_fails:
                raise RuntimeError('inference')
            self.now += .060
            return dict(prediction=[100, 100, 120, 115],
                        boxes=[[100, 100, 120, 115, .8]], retried=False)

        return SimpleNamespace(review=review, initialize=initialize, observe=observe)

    def process(self, seq, stamp=None, selection=False, area=None):
        if stamp is None:
            stamp = self.now
        command = dict(seq=seq, stamp=stamp, box=self.box) if selection else None
        return self.session.process(self.image, seq, stamp, area or self.area, command)

    def test_search_cannot_seed_from_expired_picture(self):
        self.assertTrue(self.process(0)['candidates'])
        self.assertEqual(self.process(0, 0., True)['reason'], 'out_of_order')
        packet = self.process(1, .001, True)
        self.assertEqual(packet['reason'], 'expired_input')
        self.assertEqual(self.calls, ['search'])
        self.assertIsNone(self.session.runner)

    def test_fresh_selection_and_loss_need_another_selection(self):
        self.assertEqual(self.process(0, selection=True)['reason'], 'selected')
        self.now = .083
        self.assertIsNotNone(self.process(1)['box'])
        self.now = .400
        lost = self.process(2)
        self.assertEqual(lost['phase'], 'reselect')
        self.assertIsNone(lost['box'])
        self.now += .1
        self.assertEqual(self.process(3)['reason'], 'search_result')
        self.assertEqual(self.calls.count('observe'), 1)
        self.assertEqual(self.session.generation, 1)
        self.assertEqual(self.process(4, selection=True)['reason'], 'selected')
        self.assertEqual(self.session.generation, 2)

    def test_only_one_gpu_operation_at_a_time(self):
        entered, release = Event(), Event()

        def blocking(*args):
            entered.set()
            self.assertTrue(release.wait(2))
            return []

        self.session.search = blocking
        worker = Thread(target=self.process, args=(0,))
        worker.start()
        try:
            self.assertTrue(entered.wait(2))
            self.assertEqual(self.process(1, selection=True)['reason'], 'busy')
            self.assertEqual(self.calls, [])
        finally:
            release.set()
            worker.join(2)
        self.assertFalse(worker.is_alive())

    def test_geometry_clock_and_selection_reference(self):
        command = dict(seq=1, stamp=0., box=self.box)
        self.assertEqual(self.session.process(self.image, 0, 0., self.area, command)['reason'],
                         'selection_frame_mismatch')
        self.now = .1
        self.process(1, selection=True)
        self.now = .183
        self.assertEqual(self.process(2, area=(0, 1, 640, 480))['reason'], 'area_changed')
        self.now = .05
        self.assertEqual(self.process(3)['reason'], 'invalid_clock')
        self.now = .1
        self.assertEqual(self.process(4)['reason'], 'invalid_clock')
        self.assertIsNone(self.session.runner)

    def test_initialization_timeout_and_exception_clear_state(self):
        self.slow_init = True
        self.assertEqual(self.process(0, selection=True)['reason'], 'selection_expired')
        self.assertIsNone(self.session.runner)
        self.slow_init = False
        self.process(1, selection=True)
        self.now += .083
        self.inference_fails = True
        with self.assertRaisesRegex(RuntimeError, 'inference'):
            self.process(2)
        self.assertEqual(self.session.phase, 'reselect')
        self.assertIsNone(self.session.runner)

    def test_old_input_does_not_preserve_lock_state(self):
        self.process(0, selection=True)
        self.now = .4
        result = self.process(1, .05)
        self.assertEqual(result['reason'], 'expired_input')
        self.assertEqual(result['phase'], 'reselect')
        self.assertIsNone(result['box'])
        self.assertNotIn('observe', self.calls)

    def test_priming_is_within_selection_deadline(self):
        def prime(*args):
            self.now += .151
        self.session.prime_local = prime
        packet = self.process(0, selection=True)
        self.assertEqual(packet['reason'], 'selection_expired')
        self.assertIsNone(self.session.runner)
