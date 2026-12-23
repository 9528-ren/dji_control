import unittest
from deployment.rc_plus2.board.r3_budget import RetryBudget


class TestRetryBudget(unittest.TestCase):
    def test_gap_is_in_decoded_samples(self):
        budget = RetryBudget()
        budget.record(10, True)
        budget.record(11, False)
        self.assertEqual(budget.remaining(14, 0., .001, .066), 0.)
        self.assertAlmostEqual(budget.remaining(15, 0., .001, .066), .064)

    def test_queue_and_deadline(self):
        budget = RetryBudget()
        self.assertEqual(budget.remaining(1, 0., .009, .06), 0.)
        self.assertEqual(budget.remaining(2, 0., 0., .085), 0.)
        self.assertLess(budget.remaining(3, 0., .005, .081), .050)
        self.assertGreater(budget.remaining(4, 0., .005, .075), .052)

    def test_invalid_clock(self):
        for args in [(2.,1.,3.), (0.,.005,.002), (0.,0.,float('nan'))]:
            self.assertEqual(RetryBudget().remaining(2,*args),0.)

    def test_new_selection_has_independent_budget(self):
        first = RetryBudget()
        first.record(8, True)
        self.assertEqual(first.remaining(9,0.,0.,.070),0.)
        self.assertGreater(RetryBudget().remaining(9,0.,0.,.070),.05)
