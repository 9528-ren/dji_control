from unittest.mock import patch
from scripts.plan_a_passive_review import propose
import unittest
import cv2
import numpy as np
from scripts.plan_a_motion_probe import motion
from scripts.plan_a_region_score import pairs,score
from scripts.plan_a_review_regions import review,local_region


class Regions(unittest.TestCase):
    def setUp(self):
        self.frame=np.full((160,220,3),120,np.uint8)
        self.area=(0,0,220,160)
        self.box=[91,74,109,86,.5]

    def test_flat_or_edge_kept(self):
        self.assertEqual(local_region(self.frame,self.area,self.box),(self.box,"weak"))
        self.assertEqual(local_region(self.frame,(80,60,220,160),self.box),(self.box,"edge"))

    def test_texture_kept(self):
        noise=np.random.default_rng(1).integers(0,256,self.frame.shape,dtype=np.uint8)
        self.assertEqual(local_region(noise,self.area,self.box),(self.box,"texture"))

    def test_compact_dark_region(self):
        self.frame[78:82,96:104]=15
        fitted,status=local_region(self.frame,self.area,self.box)
        self.assertEqual(status,"local")
        self.assertEqual(fitted[4],self.box[4])
        self.assertGreaterEqual(fitted[2]-fitted[0],13.5)
        self.assertLess(fitted[2]-fitted[0],18)
        self.assertEqual(self.box,[91,74,109,86,.5])

    def test_missing_and_featureless_history(self):
        gray=cv2.cvtColor(self.frame,cv2.COLOR_BGR2GRAY)
        for past in ([],[gray],[gray,gray]):
            self.assertEqual(motion(gray,past),([],"registration"))

    def test_distinct_hint_limit(self):
        hints=[[80,50,99,72,200],[150,50,171,72,150]]
        adjusted,hint=review([],hints,self.area)
        self.assertFalse(adjusted)
        self.assertEqual(hint[-1],200)
        self.assertIsNone(review([],[[80,50,99,72,99]],self.area)[1])

    def test_ambiguous_and_matched(self):
        base=[80,50,110,64,.2]
        hint=[79,49,111,65,160]
        adjusted,extra=review([base,base],[hint],self.area)
        self.assertEqual(adjusted,[base,base])
        self.assertIsNone(extra)
        adjusted,extra=review([base],[hint],self.area)
        self.assertIsNone(extra)
        self.assertEqual(adjusted[0][-1],.2)
        self.assertEqual(base,[80,50,110,64,.2])

    def test_unique_match(self):
        self.assertEqual(len(pairs([self.box],[self.box[:4]]*2)),1)
        result=score([dict(before=[],after=[self.box],gt=[self.box[:4]],ms=0)])
        self.assertEqual(result["recovered_no_overlap"],1)
        self.assertEqual(result["unmatched_after"],0)

    def test_bad_geometry_or_missing_lag(self):
        gray=self.frame[:,:,0]
        for history in ({3:gray},{3:gray,6:gray[:-1]}):
            self.assertEqual(propose(gray,history,[self.box],self.area),
                             ([self.box],None,"invalid_history"))

    @patch("scripts.plan_a_passive_review.residual_candidates")
    def test_display_only_hint(self,probe):
        gray=self.frame[:,:,0]
        probe.return_value=([[10,11,24,21,4.],[1,2,3,4,3.]],"ok")
        self.assertEqual(propose(gray,{1:gray,3:gray},[],(5,10,225,170)),
                         ([],dict(rect=[15,21,29,31],energy=4.,review_only=True),"ok"))

    @patch("scripts.plan_a_passive_review.motion")
    def test_no_extra_when_detector_present(self,probe):
        gray=self.frame[:,:,0]
        probe.return_value=([[150,50,171,72,150]],"ok")
        self.assertEqual(propose(gray,{3:gray,6:gray},[self.box],self.area),
                         ([self.box],None,"ok"))
