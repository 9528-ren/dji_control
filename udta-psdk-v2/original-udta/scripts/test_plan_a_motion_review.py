"""Tests for the isolated R3 motion replay."""
from unittest import TestCase
from types import SimpleNamespace
import numpy as np
import cv2
from deployment.rc_plus2.board.r3_motion_review import BackgroundShift,MotionReplay
from deployment.rc_plus2.board.r3_review import Review,overlap


class MotionTest(TestCase):
    def setUp(self):
        self.area=(0,120,1280,840)
        self.bg=BackgroundShift()
        self.image=np.random.default_rng(17).integers(0,256,(960,1280,3),dtype=np.uint8)
        self.bg.update(self.image,self.area,0.)

    def test_sign_scale_and_padding(self):
        moved=cv2.warpAffine(self.image,np.float32([[1,0,-140],[0,1,12]]),(1280,960))
        moved[:120]=255
        moved[840:]=255
        x,y,conf=self.bg.update(moved,self.area,.083)
        self.assertAlmostEqual(x,-140,delta=2.)
        self.assertAlmostEqual(y,12,delta=2.)
        self.assertGreater(conf,.35)

    def test_gaps(self):
        self.assertEqual(self.bg.update(self.image,self.area,.4),(0,0,0))
        with self.assertRaises(ValueError):
            self.bg.update(self.image,self.area,.39)
        self.assertEqual(self.bg.update(self.image,(0,0,1280,960),.5),(0,0,0))
        self.assertEqual(self.bg.update(np.zeros_like(self.image),self.area,.6),(0,0,0))

    def test_bounded_retry(self):
        calls=[]
        def detect(image,area,box,side):
            calls.append(box)
            return [],dict(views=2)
        seed=[600,421,20,13]
        runtime=SimpleNamespace(box=seed,track=lambda _:dict(target_bbox=seed))
        runner=MotionReplay(runtime,SimpleNamespace(detect_selected=detect),Review(),overlap,
                            lambda:None,self.area,'retry')
        row=runner.observe(self.image,.1,lambda:.05)
        self.assertFalse(row['retried'])
        self.assertEqual(len(calls),1)
        row=runner.observe(self.image,.2,lambda:.11)
        self.assertTrue(row['retried'])
        self.assertEqual(len(calls),3)
        self.assertEqual(row['views'],4)
        self.assertEqual(seed,[600,421,20,13])

    def test_robust_large_pan(self):
        from unittest.mock import patch
        robust=BackgroundShift(robust=True)
        robust.update(self.image,self.area,0.)
        moved=cv2.warpAffine(self.image,np.float32([[1,0,-216],[0,1,0]]),(1280,960))
        with patch('cv2.phaseCorrelate',return_value=((17.,6.),.01)):
            dx,dy,quality=robust.update(moved,self.area,.166)
        self.assertAlmostEqual(dx,-216,delta=3)
        self.assertAlmostEqual(dy,0,delta=3)
        self.assertGreaterEqual(quality,.6)

    def test_unrelated_scene(self):
        robust=BackgroundShift(robust=True)
        robust.update(self.image,self.area,0.)
        cut=np.random.default_rng(42).integers(0,256,self.image.shape,dtype=np.uint8)
        self.assertEqual(robust.update(cut,self.area,.083),(0.,0.,0.))
