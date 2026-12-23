import unittest
from unittest.mock import patch
import numpy as np
from scripts.plan_a_gap_replay import sample
from scripts.plan_a_window_cache import Window
from scripts.plan_a_gap_score import compare
from scripts.plan_a_spot import spots


class GapTests(unittest.TestCase):
    def test_source_trace(self):
        rows=[dict(seq=i,board_id="x",diagnostics=dict(source_skipped_frames=s))
              for i,s in ((10,0),(12,1),(13,0))]
        self.assertEqual(sample(rows,10,3),[0,2])
        rows[-1]["board_id"]="y"
        with self.assertRaises(ValueError):
            sample(rows,10,3)

    def test_no_phantom_spot(self):
        self.assertEqual(spots(np.zeros((50,50,3),np.uint8)),[])

    @patch("scripts.plan_a_window_cache.residual_candidates")
    def test_buffer(self,probe):
        probe.return_value=([[8,10,22,20,25]],"ok")
        state=Window()
        gray=np.zeros((40,40),np.uint8)
        for i in range(4):
            self.assertIsNone(state.push(i,gray,False))
        self.assertEqual(state.calls,0)
        self.assertEqual(state.push(4,gray,True),[5,7,25,23])
        self.assertEqual(state.calls,2)
        state.push(5,gray,True)
        self.assertEqual(state.calls,3)
        self.assertIsNone(state.push(7,gray,True))
        self.assertEqual(len(state.frames),1)
        self.assertIsNone(state.push(8,gray[:30],True))
        self.assertEqual(len(state.frames),1)

    @patch("scripts.plan_a_window_cache.residual_candidates")
    def test_weak_peak_stops_early(self,probe):
        probe.return_value=([],"registration")
        state=Window()
        for i in range(5):
            self.assertIsNone(state.push(i,np.zeros((20,20),np.uint8),True))
        self.assertEqual(state.calls,1)

    def test_elapsed_not_sampled(self):
        rows=[dict(t=t,index=t,profiles={"search":{"hint":None}} if t%8==0 else {},
                   gt=[[2,3,13,12]],spots=[],ids=[1]) for t in range(36)]
        score,_=compare(rows,"search","motion")
        self.assertEqual(score["longest_ticks"],36)
        self.assertEqual(score["visible"],5)
        self.assertEqual(score["targets"],36)
        rows[10]["t"]=12
        with self.assertRaises(ValueError):
            compare(rows,"search","motion")
