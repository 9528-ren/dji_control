from io import BytesIO
from types import SimpleNamespace
from unittest import TestCase
from unittest.mock import patch
import numpy as np
from deployment.rc_plus2.board.field_server import LatestInput
from scripts.plan_a_contrast_score import adjust
from scripts.plan_a_faint import minimum


class Contrast(TestCase):
    def source(self,n,enabled):
        payload=b"".join(bytes([j])*(1280*960*3) for j in range(n))
        src=LatestInput(None,SimpleNamespace(stdout=BytesIO(payload)),cache_decoded=enabled)
        with src.condition:
            self.assertTrue(src.condition.wait_for(lambda:src.closed,timeout=5))
        self.assertIsNone(src.failure)
        return src

    def test_history(self):
        src=self.source(7,True)
        self.assertEqual(src.decoded_snapshot(5),())
        snap=src.decoded_snapshot(6)
        self.assertEqual([i for i,_,_ in snap],list(range(2,7)))
        for i,im,_ in snap:
            self.assertEqual(im[0,0,0],i)
            with self.assertRaises(ValueError):
                im[0,0,0]=3
        snap[-1][1].shape=(-1,)
        self.assertEqual(src.get(-1,lambda:True)[2].shape,(960,1280,3))

    def test_default_and_warmup(self):
        self.assertEqual(self.source(4,True).decoded_snapshot(3),())
        self.assertEqual(self.source(6,False).decoded_snapshot(5),())

    def test_flat(self):
        self.assertIsNone(minimum(np.zeros((80,80,3),np.uint8)))
        self.assertEqual(adjust(np.zeros((33,33)),[1,2,3,4],5),(None,"clutter"))

    def test_size_only(self):
        p=np.full((33,33),150,np.uint8)
        p[15:18,15:18]=10
        self.assertEqual(adjust(p,[3,5,17,15],8),([6,6,14,14],"resize"))
        self.assertEqual(adjust(p,[3,5,17,15],30),([3,5,17,15],"unchanged"))
        with self.assertRaises(ValueError):
            adjust(p[:-1],[3,5,17,15],8)
