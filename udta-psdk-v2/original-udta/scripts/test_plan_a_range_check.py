import unittest
from scripts.plan_a_range_check import evaluate, sensitivity


class RangeTest(unittest.TestCase):
    def row(self, t, truth="20", estimate="21", leader="M4E"):
        return dict(tick_ms=t, truth_horizontal_m=truth, estimate_horizontal_m=estimate,
                    leader=leader,run_id=leader+"-01")

    def test_grid(self):
        a,b = evaluate([self.row(0),self.row(100,estimate=""),self.row(200,truth=""),
                        self.row(0,"30","33","M400")])
        self.assertAlmostEqual(a["relative"]["p95"], .05)
        self.assertEqual(a["near20_m"]["p95"],1)
        self.assertEqual(a["missing_truth"],1)
        self.assertEqual(a["missing_estimate"],1)
        self.assertAlmostEqual(a["coverage"],1/3)
        self.assertIsNone(b["near20_m"]["p95"])

    def test_invalid(self):
        for bad in [[],[self.row(0),self.row(200)],[self.row(0),self.row(0)],
                    [self.row(0,"NaN")],[self.row(0,"10","-1")]]:
            with self.assertRaises(ValueError):
                evaluate(bad)

    def test_inverse_width(self):
        result = sensitivity([dict(frame=1,box=[0,0,10,6],iou=.8)],
                             [dict(frame=1,truth=[[0,0,12,6]]),dict(frame=2,truth=[[0,0,10,6]])])
        self.assertAlmostEqual(result["tiny"]["p95"],.2)
        self.assertEqual(result["missing_or_unmatched"],1)
