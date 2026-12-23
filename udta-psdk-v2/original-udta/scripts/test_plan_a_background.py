import unittest
import numpy as np
from deployment.rc_plus2.board.r3_background import AlignedHistory, BackgroundReplay
from deployment.rc_plus2.board.r3_review import Review,overlap
from types import SimpleNamespace


class TestHistory(unittest.TestCase):
    def setUp(self):
        self.image=np.random.default_rng(1).integers(0,200,(480,512,3),np.uint8)
        self.area=(0,0,512,480)
        self.box=[240,225,20,15]
        self.cache=AlignedHistory()

    def add(self,i,im=None,shift=(0,0,1)):
        self.cache.push(self.image if im is None else im,i/12,self.area,shift,self.box)

    def test_static_and_buffer_reuse(self):
        for i in range(40):
            self.add(i)
        self.assertEqual(len(self.cache.frames),31)
        self.image.fill(0)
        res,x,y=self.cache.residual()
        self.assertEqual(res.shape,(320,320,3))
        self.assertTrue(np.all(res==128))

    def test_translation_and_present_pixels(self):
        for i in range(8):
            self.add(i)
        sample=np.roll(self.image,8,axis=1)
        sample[225:233,245:251]=255
        self.add(8,sample,(8,0,.9))
        im,x,y=self.cache.residual()
        self.assertTrue(np.all(im[230-y,248-x]>128))
        self.assertTrue(np.all(im[0:40]==128))

    def test_missing_and_scene_cut(self):
        for i in range(12):
            self.add(i)
        with self.assertRaises(ValueError):
            self.add(11)
        self.add(12,shift=(0,0,0))
        self.assertIsNone(self.cache.residual())
        self.add(30)
        self.assertEqual(len(self.cache.frames),1)
        for i in range(31,41):
            self.add(i)
        self.add(41,255-self.image)
        self.assertIsNone(self.cache.residual())

    def test_review_no_rearm(self):
        runtime=SimpleNamespace(initialize=lambda *args:None,box=self.box,track=lambda _:dict(target_bbox=self.box))
        shift=SimpleNamespace(update=lambda *args:(0,0,1))
        calls=[]
        def detect(*args):
            calls.append(args[0].shape)
            return [[240,225,260,240,.8]],dict(views=1)
        runner=SimpleNamespace(review=Review(),runtime=runtime,shift=shift,area=self.area,
            detector=SimpleNamespace(detect_selected=detect),overlap=overlap,clear=lambda:None)
        runner.initialize=lambda im,box,seq,t:runner.review.select(seq,t)
        replay=BackgroundReplay(runner)
        replay.initialize(self.image,self.box,0,0.)
        row=replay.observe(self.image,.4,lambda:.1)
        result=runner.review.evaluate(4,.4,.45,row['prediction'],row['boxes'],self.area)
        self.assertEqual(result['state'],'reselect')
        self.assertIsNone(result['box'])
        self.assertEqual(len(calls),1)
        self.assertEqual(runner.review.last_support,0.)

    def test_short_history_preserves_initial_crop(self):
        calls=[]
        runtime=SimpleNamespace(box=self.box,track=lambda _:dict(target_bbox=self.box))
        def detector(image,area,box,side):
            calls.append(box)
            return [],{'views':2}
        runner=SimpleNamespace(runtime=runtime,review=Review(),shift=SimpleNamespace(update=lambda *args:(8.,4.,.85)),
            area=self.area,detector=SimpleNamespace(detect_selected=detector),overlap=overlap,clear=lambda:None)
        replay=BackgroundReplay(runner)
        result=replay.observe(self.image,.1,lambda:.12)
        self.assertEqual(calls[0],self.box)
        self.assertEqual(result['route'],['original','shifted'])
        self.assertEqual(len(calls),2)

    def test_do_not_use_ambiguous_support(self):
        review=Review()
        review.select(0,0.)
        pred=[210,225,230,245]
        boxes=[[209,225,229,245,.8],[214,226,234,246,.6]]
        result=review.evaluate(1,.083,.13,pred,boxes,self.area)
        self.assertEqual(result['reason'],'ambiguous')
        self.assertIsNone(result['box'])
        self.assertEqual(review.last_support,0.)

    def test_history_cleared_on_new_selection(self):
        runner=SimpleNamespace(review=Review(),area=self.area,initialize=lambda *args:None)
        replay=BackgroundReplay(runner)
        replay.initialize(self.image,self.box,0,0.)
        for i in range(1,12):
            replay.history.push(self.image,i/12,self.area,(0,0,.95),self.box)
        self.assertIsNotNone(replay.history.residual())
        replay.initialize(self.image,self.box,14,1.2)
        self.assertIsNone(replay.history.residual())
        self.assertEqual(len(replay.history.frames),1)

    def test_failed_residual_returns_to_original_even_during_motion(self):
        self.image.fill(75)
        runtime=SimpleNamespace(box=list(self.box),track=lambda _:dict(target_bbox=self.box))
        runner=SimpleNamespace(runtime=runtime,review=Review(),shift=SimpleNamespace(update=lambda *args:(3.,0.,.9)),
            area=self.area,detector=SimpleNamespace(detect_selected=lambda *args:([],{'views':1})),
            overlap=overlap,clear=lambda:None)
        replay=BackgroundReplay(runner)
        for i in range(10):
            replay.history.push(self.image,i/12,self.area,(0,0,1),self.box)
        replay.weak=True
        result=replay.observe(self.image,10/12,lambda:0.)
        self.assertEqual(result['route'],['residual'])
        result=replay.observe(self.image,11/12,lambda:.1)
        self.assertEqual(result['route'],['original','shifted'])
        self.assertFalse(replay.return_to_raw)

    def test_prime_uses_only_earlier_images_and_retains_selection(self):
        self.image.fill(75)
        runner=SimpleNamespace(review=Review(),area=self.area,
            runtime=SimpleNamespace(box=self.box),initialize=lambda *args:None)
        replay=BackgroundReplay(runner)
        replay.initialize(self.image,self.box,12,1.)
        shift=SimpleNamespace(update=lambda *args:(0,0,1))
        with self.assertRaises(ValueError):
            replay.prime([(self.image,1.)],self.image,1.,shift)
        with self.assertRaises(ValueError):
            replay.prime([(self.image,.5),(self.image,.4)],self.image,1.,shift)
        frames=[(self.image.copy(),i/12) for i in range(12)]
        before=[im.copy() for im,t in frames]
        replay.prime(frames,self.image,1.,shift)
        residual,x,y=replay.history.residual()
        self.assertTrue(np.all(residual==128))
        self.assertEqual(runner.runtime.box,self.box)
        self.assertEqual(len(replay.history.frames),13)
        for a,(b,t) in zip(before,frames):np.testing.assert_array_equal(a,b)


class TestReviewHint(unittest.TestCase):
    def setUp(self):
        from deployment.rc_plus2.board.r3_review_hint import ReviewHint
        self.hint = ReviewHint()
        self.row = dict(state='reselect',reason='manual_review',box=None,review=[5,6,16,14,.7])

    def test_only_display_after_second_observation(self):
        self.assertIsNone(self.hint.update(.1,self.row))
        self.assertIsNone(self.hint.update(.17,dict(reason='missing')))
        shown=self.hint.update(.25,self.row)
        self.assertEqual(shown,self.row['review'])
        self.assertIsNot(shown,self.row['review'])
        self.assertIsNone(self.row['box'])

    def test_expiry_conflict_and_clock(self):
        for reason in ['ambiguous','expired','outside','invalid_clock']:
            self.setUp()
            self.hint.update(.1,self.row)
            self.assertIsNone(self.hint.update(.15,dict(reason=reason)))
            self.assertIsNone(self.hint.update(.2,self.row))
            self.assertIsNone(self.hint.update(.2,self.row))
            self.assertIsNone(self.hint.update(.25,self.row))
            self.assertIsNone(self.hint.update(.5,self.row))

    def test_jump_and_size(self):
        self.hint.update(.1,self.row)
        self.assertIsNone(self.hint.update(.17,dict(self.row,review=[105,6,116,14])))
        self.assertIsNone(self.hint.update(.24,dict(self.row,review=[95,0,126,20])))
