import unittest
from unittest.mock import Mock
from deployment.rc_plus2.board.temporal_review import review_candidates

class TemporalReviewTest(unittest.TestCase):
    b=[40,60,60,70,.4]
    def run_case(self, old, current=None, times=(.9,.8), confirmed=None, conflicts=None):
        detector=Mock()
        detector.detect_selected.return_value=(old,{})
        return review_candidates(detector,[(t,None) for t in times],1.,(0,20,100,80),
                                 [current or self.b],confirmed or [],conflicts or [])[0]

    def test_two_distinct_past_observations(self):
        self.assertEqual(self.run_case([self.b]),[self.b])
        for times in ((1.,.9),(.9,.9),(.8,.9),(.9,.2)):
            self.assertFalse(self.run_case([self.b],times=times))

    def test_no_conflicts_duplicates_or_ambiguous_paths(self):
        self.assertFalse(self.run_case([self.b],confirmed=[self.b]))
        self.assertFalse(self.run_case([self.b],conflicts=[self.b]))
        self.assertFalse(self.run_case([self.b,self.b]))
        self.assertFalse(self.run_case([]))

    def test_never_add_clipped_or_only_weak_evidence(self):
        edge=[40,70,60,80,.7]
        weak=self.b[:4]+[.1]
        self.assertFalse(self.run_case([edge],edge))
        self.assertFalse(self.run_case([weak],weak))

    def test_static_background_is_not_independent_motion(self):
        from deployment.rc_plus2.board.temporal_review import independent_displacement
        import numpy as np
        im=np.random.default_rng(7).integers(0,255,(240,320,3),dtype=np.uint8)
        box=[150,115,170,125,.6]
        self.assertFalse(independent_displacement(im,im,(0,0,320,240),[box]*3)['relative_motion'])
        shifted=[160,115,180,125,.6]
        self.assertTrue(independent_displacement(im,im,(0,0,320,240),[box,box,shifted])['relative_motion'])
        self.assertIsNone(independent_displacement(im,im[:80],(0,0,320,240),[box]*3))

    def test_suggestions_never_promoted(self):
        from deployment.rc_plus2.board.temporal_review import offline_search
        import numpy as np
        detector=Mock()
        detector.detect.return_value=([self.b],{})
        detector.verify_candidates.return_value=([],{'checks':[]})
        detector.detect_selected.return_value=([self.b],{})
        im=np.zeros((100,100,3),dtype=np.uint8)
        result=offline_search(detector,im,[(.9,im),(.8,im)],1.,(0,0,100,100))
        self.assertFalse(result['confirmed'])
        self.assertTrue(result['suggestions'][0]['review_only'])
        self.assertIsNone(result['suggestions'][0]['background'])
