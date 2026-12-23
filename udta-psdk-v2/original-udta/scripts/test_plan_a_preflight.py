import unittest
import numpy as np
from deployment.rc_plus2.board.r3_shift_trial import ShiftTrial, displacement
from scripts.plan_a_field_check import assess


class Preflight(unittest.TestCase):
    def test_directions(self):
        a=np.random.default_rng(3).normal(0,20,(240,320)).astype('float32')
        b=np.roll(a,(3,-17),(0,1))
        np.testing.assert_allclose(displacement(a,b),[-68,12],atol=1.5)
        b[120:]=np.roll(a[120:],12,axis=1)
        self.assertIsNone(displacement(a,b))

    def test_discontinuity(self):
        m=ShiftTrial()
        a=np.zeros((960,1280,3),np.uint8)
        area=(0,0,1280,960)
        self.assertEqual(m.update(a,area,1)[2],'reset')
        self.assertEqual(m.update(a,area,1.1)[2],'unknown')
        self.assertEqual(m.update(a,area,1.5)[2],'reset')
        self.assertEqual(m.update(a,(0,120,1280,840),1.6)[2],'reset')
        with self.assertRaises(ValueError):
            m.update(a,area,1.6)
        with self.assertRaises(ValueError):
            m.update(a[:500],area,1.7)

    def test_recording(self):
        video=dict(start_ns=0,end_ns=30000000000,frames=901)
        good=dict(decoded=901,error_lines=0,exit_code=0)
        self.assertEqual(assess(video,good,30)['arrival_hz'],30)
        self.assertEqual(assess(video,good,31)['failures'],['short_recording'])
        for bad in (dict(decoded=900),dict(error_lines=1),dict(exit_code=1)):
            self.assertEqual(assess(video,dict(good,**bad),30)['failures'],['rc_decode'])
        with self.assertRaises(ValueError):
            assess(video,good,float('nan'))
