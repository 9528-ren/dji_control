"""Small integrity checks for projection, overlap, and controller saturation."""
import unittest
import numpy as np
from simulate import project,iou,normcap,render,W,H

class SimulationIntegrity(unittest.TestCase):
    def test_projection_and_occlusion(self):
        np.testing.assert_allclose(project(np.array([20.,0.,0.])),[W/2,H/2])
        self.assertIsNone(project(np.array([-1.,0.,0.])))
        target=np.array([0.,0.,30.]);ego=np.array([-20.,0.,30.])
        a,box,v,_=render(target,ego,5.5,'turn',0)
        b,box2,v2,_=render(target,ego,5.5,'occlusion',0)
        self.assertTrue(v);self.assertFalse(v2)
        np.testing.assert_allclose(box,box2)
        self.assertGreater(np.abs(a.astype(float)-b.astype(float)).sum(),0)
    def test_iou(self):
        self.assertEqual(iou([0,0,10,10],[0,0,10,10]),1)
        self.assertEqual(iou([0,0,10,10],[20,20,10,10]),0)
        self.assertAlmostEqual(iou([0,0,10,10],[5,0,10,10]),1/3)
    def test_limits(self):
        self.assertAlmostEqual(np.linalg.norm(normcap(np.array([30.,40.,0.]),3)),3)
        np.testing.assert_array_equal(normcap(np.zeros(3),8),np.zeros(3))

if __name__=='__main__':unittest.main()
