import unittest
from scripts.plan_a_presence import audit
from deployment.rc_plus2.board.r3_crop_trial import CropTrial

AREA=[0,0,1280,960]
SEED=dict(frame=0,time_s=0,content=AREA)
BOX=[10,20,30,40]


def row(i,t,boxes,truth=None):
    return dict(frame=i,t=t,pred=BOX,boxes=boxes,truth=truth,area=AREA)


class TestPresence(unittest.TestCase):
    def test_loss_is_sticky(self):
        rows=[row(1,.1,[],[]),row(2,.2,[],[]),row(3,.31,[BOX],[BOX]),row(4,.4,[BOX],[BOX])]
        result,events=audit(rows,SEED)
        self.assertEqual(result['first_loss'],3)
        self.assertEqual(result['counts']['independent']['hit'],2)
        self.assertEqual(result['counts']['locked']['hit'],0)
        self.assertEqual(result['counts']['hint']['hit'],1)
        self.assertEqual(result['counts']['tracker']['false'],2)
        self.assertFalse(any(e['locked'] for e in events))

    def test_ambiguity_expiration_and_time(self):
        _,events=audit([row(1,.1,[BOX,BOX])],SEED)
        self.assertEqual(events[0]['reason'],'ambiguous')
        _,events=audit([row(1,.1,[BOX])],SEED,151)
        self.assertFalse(events[0]['support'])
        with self.assertRaises(ValueError):
            audit([row(1,.2,[]),row(2,.1,[])],SEED)

    def test_no_retry_on_ambiguity(self):
        result,events=audit([dict(row(1,.1,[BOX,BOX]),retry=[BOX])],SEED,retry=True)
        self.assertEqual(result['retries'],0)
        self.assertFalse(events[0]['locked'])

    def test_policy(self):
        c=CropTrial()
        self.assertEqual(c.choose(0,BOX),480)
        c.record(.1,480,[])
        self.assertEqual(c.choose(.2,BOX),320)
        c.record(.2,320,[])
        self.assertEqual(c.choose(.3,BOX),480)
        c.record(.3,480,[BOX,BOX])
        self.assertEqual(c.choose(.4,BOX),480)
        c.record(.4,480,[])
        self.assertEqual(c.choose(.5,[0,0,90,30]),480)
        self.assertEqual(c.choose(.8,BOX),480)


class TestAnchoredHints(unittest.TestCase):
    def test_manual_only(self):
        from deployment.rc_plus2.board.r3_review_hint import AnchoredHint
        h=AnchoredHint()
        def candidate(box):
            return dict(state='reselect',reason='manual_review',review=box)
        self.assertIsNone(h.update(.01,candidate(BOX)))
        self.assertIsNone(h.update(.1,dict(state='supported',reason='detector_overlap',box=BOX)))
        for stamp in [.5,.6]:
            self.assertIsNone(h.update(stamp,candidate([0,0,5,5])))
        self.assertIsNone(h.update(.7,candidate(BOX)))
        self.assertEqual(h.update(.8,candidate(BOX)),BOX)
        self.assertEqual(h.shape,(20,20))
