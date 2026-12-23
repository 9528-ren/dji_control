import io
import json
import struct
import unittest
from types import SimpleNamespace
from unittest.mock import Mock, patch

import cv2
import numpy as np

from deployment.rc_plus2.board.guarded_uav import GuardedUav
from deployment.rc_plus2.board.field_server import Session, UavAcquisition, Tracking, Detectors, encode_preview, process_frames


CONFIG = dict(primary_threshold=.085,weak_limit=.17,rescue_threshold=.06,
              cross_head_rescue=True,recover_border_pair=True)


class Head:
    def __init__(self, replies):
        self.replies=list(replies)
        self.shapes=[]

    def predict_classes(self, image):
        return []

    def predict_batch(self, images):
        self.shapes.extend(im.shape[:2] for im in images)
        return [self.replies.pop(0) if self.replies else [] for _ in images]


class EngineeringTest(unittest.TestCase):
    def test_uav_lock_reduces_only_the_transmitted_preview(self):
        image=np.random.default_rng(22).integers(0,256,(960,1280,3),dtype=np.uint8)
        unselected, search_size, search_quality=encode_preview(image,960,77,False)
        selected, lock_size, lock_quality=encode_preview(image,960,77,True)
        self.assertEqual((search_size,search_quality),([960,720],77))
        self.assertEqual((lock_size,lock_quality),([480,360],62))
        self.assertEqual(cv2.imdecode(np.frombuffer(selected,np.uint8),cv2.IMREAD_COLOR).shape,(360,480,3))
        self.assertLess(len(selected),len(unselected))
        self.assertEqual(image.shape,(960,1280,3))

    def guard(self, primary, secondary=()):
        guard=GuardedUav.__new__(GuardedUav)
        guard.config=CONFIG
        guard.profile={"verifier":{"threshold":.25}}
        guard.heads=[Head(primary),Head(secondary)]
        guard.verifier=None
        return guard

    def test_partial_edge_needs_two_heads_and_never_becomes_a_detection(self):
        frame=np.zeros((960,1280,3),np.uint8)
        partial=[[542,605,628,644,.4]]
        for second in (partial, []):
            guard=self.guard([partial,[],[]],[second,[]])
            boxes,tr=guard.detect_selected(frame,[0,0,1280,960],[350,855,250,105])
            self.assertFalse(boxes)
            self.assertEqual(tr["mode"]=="partial_review",bool(second))
            self.assertEqual("partial_hint" in tr,bool(second))

    def test_selected_roi_maps_to_source_and_keeps_fast_strong_path(self):
        g=self.guard([[[140,150,180,170,.9]]])
        image=np.zeros((960,1280,3),np.uint8)
        boxes,trace=g.detect_selected(image,[0,0,1280,960],[600,460,40,20])
        self.assertEqual(boxes,[[600,460,640,480,.9]])
        self.assertEqual(trace["views"],1)
        self.assertEqual(g.heads[0].shapes,[(320,320)])
        self.assertFalse(g.heads[1].shapes)

    def test_large_target_context_maps_axes_independently_and_requires_support(self):
        # 1280/3 rounds to 427 while 960/3 is exactly 320.
        g=self.guard([[[500,420,620,470,.3]]])
        boxes,trace=g.detect_selected(np.zeros((960,1280,3),np.uint8),
                                     [0,0,1280,960],[200,250,500,200])
        self.assertEqual(trace['mode'],'selected_context')
        self.assertAlmostEqual(boxes[0][0],(500-426)*1280/427)
        self.assertAlmostEqual(boxes[0][1],300)
        self.assertEqual(trace['views'],1)
        self.assertFalse(g.heads[1].shapes)

    def test_context_padding_and_weak_unconfirmed_candidates_rejected(self):
        g=self.guard([[[0,0,100,100,.9],[500,420,620,470,.06]]],[[]])
        boxes,trace=g._context_view(np.zeros((960,1280,3),np.uint8))
        self.assertEqual(boxes,[])
        self.assertEqual(trace['views'],2)

    def test_partial_acquisition_is_rebased_before_review_not_after_selection(self):
        g=self.guard([[[490,438,644,500,.3]]])
        with patch('deployment.rc_plus2.board.guarded_uav.guarded_inference',
                   return_value=([[474,416,637,526,.079]],7,False)):
            boxes,trace=g.detect(np.zeros((960,1280,3),np.uint8),[0,0,1280,960])
        self.assertEqual(len(boxes),1)
        self.assertLess(boxes[0][0],200)
        self.assertEqual(boxes[0][4],.3)
        self.assertEqual(trace['raw_active_area']['context_replaced_partial'],1)

    def test_selected_uav_skips_unrelated_coco_without_removing_current_verification(self):
        frame,tracking=self.tiny_tracker()
        frame=np.zeros((960,1280,3),np.uint8)
        session=Mock();session.consume.return_value=None
        source=Mock();source.get.side_effect=[(0,0,frame,10.),None]
        models=Mock();models.boxes=Detectors.boxes
        models.guard.detect_selected.return_value=([[100,100,120,110,.8]],{'views':1})
        options=SimpleNamespace(live_command=None,uav_guard=True,max_fps=12,preview_width=640,preview_quality=65)
        with patch('deployment.rc_plus2.board.field_server.sleep'), patch(
                'deployment.rc_plus2.board.field_server.monotonic',return_value=10.2):
            process_frames(options,session,models,tracking,source,lambda:True,0)
        models.detect.assert_not_called()
        models.guard.detect_selected.assert_called_once()

    def test_lost_uav_gets_rate_limited_full_frame_candidates(self):
        _, tracking=self.tiny_tracker()
        frame=np.zeros((960,1280,3),np.uint8)
        session=Mock()
        session.consume.return_value=None
        source=Mock()
        clock=[0.]

        def read_frame(previous, _active):
            index=previous+1
            if index==4:
                return None
            clock[0]=[12.,12.2,12.5,13.0][index]
            return index,0,frame,clock[0]

        source.get.side_effect=read_frame
        models=Mock()
        models.boxes=Detectors.boxes
        models.guard.detect.return_value=([[1100,100,1150,126,.8]],{"views":1})
        models.guard.detect_selected.return_value=([],{"views":1})
        options=SimpleNamespace(live_command=None,uav_guard=True,max_fps=12,
                                preview_width=640,preview_quality=65)
        with patch('deployment.rc_plus2.board.field_server.sleep'), patch(
                'deployment.rc_plus2.board.field_server.monotonic',side_effect=lambda:clock[0]):
            process_frames(options,session,models,tracking,source,lambda:True,0)
        self.assertEqual(models.guard.detect.call_count,2)
        packets=[call.kwargs for call in session.publish.call_args_list]
        self.assertEqual([p["control_profile"] for p in packets],
                         ["uav_recovery_sweep_v1","uav_roi_v1","uav_roi_v1","uav_recovery_sweep_v1"])
        self.assertEqual(packets[0]["proposals"][0][0],"uav")
        self.assertEqual(tracking.state,"unconfirmed")

    def test_missing_roi_expands_before_giving_up(self):
        g=self.guard([[],[],[[300,300,340,320,.9]]],[[],[]])
        _,trace=g.detect_selected(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],[600,460,40,20])
        self.assertEqual(trace["views"],5)
        self.assertEqual(g.heads[0].shapes,[(320,320),(480,480),(640,640)])

    def test_internal_crop_edge_rejected_but_source_edge_retained(self):
        im=np.zeros((960,1280,3),np.uint8)
        g=self.guard([[[0,150,20,170,.9]]],[[]])
        self.assertEqual(g.detect_selected(im,[0,0,1280,960],[600,460,40,20],window=320)[0],[])
        g=self.guard([[[0,150,20,170,.9]]])
        self.assertTrue(g.detect_selected(im,[0,0,1280,960],[0,460,40,20],window=320)[0])

    def test_large_box_does_not_repeat_the_same_crop(self):
        g=self.guard([[]],[[]])
        _,trace=g.detect_selected(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],[200,200,400,400])
        self.assertEqual(len(trace["attempts"]),1)

    def test_large_verifier_retry_uses_distinct_scale_and_active_offset(self):
        g=self.guard([])
        g.verifier=Head([[[100,150,300,250,.8]]])
        image=np.zeros((960,1280,3),np.uint8)
        raw=[[540,430,740,530,.76]]
        kept,trace=g.verify_candidates(image,[0,120,1280,840],raw)
        self.assertEqual(kept,raw)
        self.assertEqual(g.verifier.shapes,[(400,400)])
        self.assertEqual(trace["checks"][0]["evidence"][0]["roi"],[440,280,840,680])

    def test_only_top_proposal_gets_closeup(self):
        g=self.guard([])
        g.verifier=Head([])
        raw=[[500,460,520,480,.1],[600,460,620,480,.7]]
        kept,trace=g.verify_candidates(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],raw)
        self.assertFalse(kept)
        self.assertEqual([len(r["evidence"]) for r in trace["checks"]],[2,3])
        self.assertEqual(g.verifier.shapes[-1],(96,96))

    def test_conflicting_full_frame_aircraft_prevents_crop_acceptance(self):
        g=self.guard([])
        g.verifier=Head([[[108,118,148,138,.7]],[[108,118,148,138,.7]]])
        g.verifier.predict_classes=Mock(return_value=[[600,460,640,480,.8,2]])
        raw=[[600,460,640,480,.7],[800,460,840,480,.6]]
        kept,tr=g.verify_candidates(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],raw)
        self.assertEqual(kept,[raw[1]])
        self.assertEqual(tr["checks"][0]["scene_conflict"][-1],2)
        g.verifier.predict_classes.assert_called_once()

    def test_verifier_deduplicates_saturated_views(self):
        g=self.guard([])
        g.verifier=Head([[],[]])
        g.verify_candidates(np.zeros((300,400,3),np.uint8),[0,0,400,300],
                            [[10,20,250,120,.9]])
        self.assertEqual(g.verifier.shapes,[(300,300)])

    def test_edge_requires_fresh_unique_letrack_agreement(self):
        obj=("uav",[100,100,20,10],.45)
        for reason in ("valid","gap","lost","mismatch","duplicate"):
            frame,t=self.tiny_tracker()
            if reason=="lost":
                t.suspend()
            if reason=="mismatch":
                t.tracker.track.return_value={"target_bbox":[40,40,20,10]}
            result=t.update(frame,[obj]*(2 if reason=="duplicate" else 1),
                            10.5 if reason=="gap" else 10.15,edge_confirmation=True)
            self.assertEqual(result is not None,reason=="valid")
            if not result:
                self.assertEqual(t.target.confirmed,10.)

    def test_edge_view_clips_only_minor_padding(self):
        g=self.guard([[[570,570,625,605,.4],[500,592,560,630,.8]]])
        self.assertEqual(g._edge_view(np.zeros((960,1280,3),np.uint8)),
                         [[360.,840.,580.,960.,.4]])

    def test_independent_verifier_keeps_low_r3_score_without_inflating_it(self):
        g=self.guard([])
        g.verifier=Head([[[108,118,148,138,.7]]])
        raw=[[600,460,640,480,.06]]
        kept,trace=g.verify_candidates(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],raw)
        self.assertEqual(kept,raw)
        self.assertTrue(trace["checks"][0]["auto_confirmed"])

    def test_no_verifier_support_is_unconfirmed_not_silently_relabelled_background(self):
        g=self.guard([])
        g.verifier=Head([[],[]])
        raw=[[600,460,640,480,.9]]
        kept,trace=g.verify_candidates(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],raw)
        self.assertEqual(kept,[])
        self.assertEqual(trace["checks"][0]["box"],raw[0])
        self.assertFalse(trace["checks"][0]["auto_confirmed"])

    def test_discovery_does_not_require_motion_or_raise_low_detector_scores(self):
        gate=UavAcquisition()
        item=("uav",[20,20,30,15],.06)
        self.assertEqual(gate.update([item],[],1),[item])
        self.assertEqual(gate.update([item],[],2),[item])
        self.assertEqual(gate.update([item],[("fire hydrant",item[1],.9)],3),[])

    def test_full_resolution_review_is_marked_review_and_bounded(self):
        s=Session(io.StringIO(),"live")
        image=np.zeros((960,1280,3),np.uint8)
        tracker=SimpleNamespace(state="idle",target=None,association_reason=None)
        with patch("deployment.rc_plus2.board.field_server.monotonic",return_value=20.):
            s.publish(42,image,b"live",[],tracker,None,100,[0,0,1280,960],19.9,
                      proposals=[("uav",[20,30,40,50],.1)])
            packet=s.get(-44)
        size=struct.unpack(">I",packet[:4])[0]
        meta=json.loads(packet[4:4+size])
        decoded=cv2.imdecode(np.frombuffer(packet[4+size:],np.uint8),cv2.IMREAD_COLOR)
        self.assertEqual(decoded.shape,image.shape)
        self.assertEqual(meta["mode"],"review")
        self.assertTrue(meta["review_only"])
        self.assertEqual(meta["seq"],42)
        # Reading the full source pins this reference through live ring turnover.
        s.proposal_history.clear()
        with patch("deployment.rc_plus2.board.field_server.monotonic",return_value=25.):
            self.assertTrue(s.command("select",42,-1))
        s.consume()
        with patch("deployment.rc_plus2.board.field_server.monotonic",return_value=28.01):
            self.assertIsNone(s.get(-44))
            self.assertFalse(s.command("select",42,-1))

    def test_selected_reply_waits_for_new_publication_instead_of_queued_result(self):
        s=Session(io.StringIO(),'live')
        tracker=SimpleNamespace(state='idle',target=None,association_reason=None)
        with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.):
            s.publish(42,np.zeros((96,128,3),np.uint8),b'jpeg',[],tracker,None,50,
                      [0,0,128,96],19.95,control_profile='uav_roi_v1')
        checks=[]
        def wait(predicate,timeout):
            checks.append(bool(predicate()))
            packet=list(s.packet);packet[1]=20.5;s.packet=tuple(packet)
            checks.append(bool(predicate()))
            return checks[-1]
        with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.5),patch.object(s.condition,'wait_for',side_effect=wait):
            packet=s.get(41,metadata_only=True)
        self.assertEqual(checks,[False,True])
        self.assertTrue(json.loads(packet)['fresh_result_requested'])

    def test_manual_confirmation_uses_original_proposal_and_expires(self):
        s=Session(io.StringIO(),"live")
        image=np.zeros((100,100,3),np.uint8)
        proposal=("uav",[10,10,20,20],.1)
        s.proposal_history.append((9,10.,image,[proposal]))
        with patch("deployment.rc_plus2.board.field_server.monotonic",return_value=15.):
            self.assertTrue(s.command("select",9,-1))
        self.assertEqual(s.consume()[2],proposal)
        with patch("deployment.rc_plus2.board.field_server.monotonic",return_value=18.01):
            self.assertFalse(s.command("select",9,-1))
        s.reset()
        with patch("deployment.rc_plus2.board.field_server.monotonic",return_value=15.):
            self.assertFalse(s.command("select",9,-1))

    def tiny_tracker(self):
        runtime=Mock()
        runtime.track.return_value={"target_bbox":[100,100,20,10]}
        tracking=Tracking(runtime,.75)
        frame=np.zeros((360,640,3),np.uint8)
        tracking.start(frame,"uav",[100,100,20,10],10.,selection_qualified=True)
        return frame,tracking

    def test_fresh_qualified_pair_keeps_age_and_sequence(self):
        s=Session(io.StringIO(),'live')
        frame,t=self.tiny_tracker()
        for capture,now,qual,ok in [(19.92,20.019,True,True),(19.92,20.021,True,False),
                                    (19.90,20.019,True,False),(19.92,20.019,False,False)]:
            t.target.selection_qualified=qual
            with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.):
                s.publish(42,frame,b'jpeg',[],t,("uav",t.target.box),50,
                          [0,0,640,360],capture,control_profile='uav_roi_v1')
            with patch.object(s.condition,'wait_for',side_effect=lambda check,timeout:check()), \
                    patch('deployment.rc_plus2.board.field_server.monotonic',return_value=now):
                packet=s.get(41)
                self.assertEqual(packet is not None,ok)
                self.assertIsNone(s.get(42))
                if ok:
                    size=struct.unpack(">I",packet[:4])[0]
                    self.assertEqual(packet[4+size:],b'jpeg')
                    self.assertAlmostEqual(json.loads(packet[4:4+size])['source_age_ms'],99.)

    def test_visual_hints_use_real_observations_and_expire(self):
        from deployment.rc_plus2.board.field_server import ReviewTrail
        trail=ReviewTrail()
        box=lambda x:("uav",[x,40,120,72],.8)
        proof={"accepted_candidates":1}
        self.assertIsNone(trail.hint('a',.5,[box(90)],None))
        self.assertEqual(trail.hint('a',1.,[box(90)],proof),0)
        self.assertEqual(trail.hint('a',1.15,[box(100)],None),0)
        self.assertEqual(trail.hint('a',1.3,[box(110)],None),0)
        self.assertIsNone(trail.hint('a',1.45,[box(120)],None))
        for stamp,key,proposals in [(2.1,'b',[box(90)]),(2.2,'a',[]),(2.2,'a',[box(90),box(110)]),
                                    (2.4,'a',[box(90)]),(2.15,'a',[box(490)])]:
            trail.reset()
            self.assertEqual(trail.hint('a',2.,[box(90)],proof),0)
            self.assertIsNone(trail.hint(key,stamp,proposals,None))

    def test_newly_published_metadata_can_skip_wait_but_not_repeat(self):
        s=Session(io.StringIO(),'live')
        t=SimpleNamespace(state='idle',target=None,association_reason=None)
        with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.):
            s.publish(42,np.zeros((96,128,3),np.uint8),b'jpeg',[],t,None,50,
                      [0,0,128,96],19.95,control_profile='uav_roi_v1')
        with patch.object(s.condition,'wait_for',side_effect=lambda check,timeout:check()):
            with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.01):
                self.assertIsNotNone(s.get(41,metadata_only=True))
                self.assertIsNone(s.get(42,metadata_only=True))
                self.assertIsNone(s.get(41,metadata_only=False))
            with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.04):
                self.assertIsNone(s.get(41,metadata_only=True))

    def test_qualified_metadata_publication_window_preserves_capture_deadline(self):
        s=Session(io.StringIO(),'live')
        frame,t=self.tiny_tracker()
        t.target.selection_qualified=True
        for capture,now,ok in [(19.95,20.039,True),(19.95,20.041,False),(19.88,20.039,False)]:
            with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.):
                s.publish(42,frame,b'jpeg',[],t,("uav",t.target.box),50,
                          [0,0,640,360],capture,control_profile='uav_roi_v1')
            with patch.object(s.condition,'wait_for',side_effect=lambda check,timeout:check()), \
                    patch('deployment.rc_plus2.board.field_server.monotonic',return_value=now):
                self.assertEqual(s.get(41,metadata_only=True) is not None,ok)
                self.assertIsNone(s.get(42,metadata_only=True))
                self.assertIsNone(s.get(41,metadata_only=False))

    def test_reentry_is_only_a_review_proposal_until_reselected(self):
        s=Session(io.StringIO(),'live')
        frame,t=self.tiny_tracker()
        t.target.review_required=True
        t.target.detector_score=.9
        with patch('deployment.rc_plus2.board.field_server.monotonic',return_value=20.):
            s.publish(42,frame,b'jpeg',[("uav",t.target.box,.9)],t,
                      ("uav",t.target.box),50,[0,0,640,360],19.95,control_profile='uav_roi_v1')
            data=s.packet[3]
            self.assertNotIn("locked",data)
            self.assertEqual(data["objects"],[])
            self.assertEqual(data["state"],"unconfirmed")
            self.assertEqual(len(data["uav_proposals"]),1)
            self.assertFalse(s.command("select",42,0))
            self.assertTrue(s.command("select",42,-1))

    def test_recent_only_needs_three_fresh_hits_and_loses_qualification(self):
        frame,t=self.tiny_tracker()
        box=[40,50,120,80]
        t.start(frame,"uav",box,0.,True)
        t.target.short_views=[(0.,t.target.signature,None),(.4,t.target.signature,None)]
        t.target.signature=np.roll(t.target.signature,1)
        obj=("uav",box,.9)
        with patch("deployment.rc_plus2.board.field_server.texture_evidence",
                   return_value={"accepted":True,"inliers":18}):
            for now in (1.,1.2,2.,2.2):
                self.assertIsNone(t.update(frame,[obj],now))
            self.assertIsNotNone(t.update(frame,[obj],2.4))
            self.assertTrue(t.target.review_required)
            self.assertFalse(t.target.selection_qualified)
            t.start(frame,"uav",box,2.6,True)
            self.assertFalse(t.target.review_required)

    def test_recent_votes_reject_competing_candidates_and_stale_memory(self):
        frame,t=self.tiny_tracker()
        box=[40,50,120,80]
        t.start(frame,"uav",box,0.,True)
        t.target.short_views=[(0.,t.target.signature,None),(.4,t.target.signature,None)]
        obj=("uav",box,.9)
        ok={"accepted":True,"inliers":18}
        with patch("deployment.rc_plus2.board.field_server.texture_evidence",return_value=ok):
            t.target.features=None
            # Make the original histogram distinct; only short-term views match.
            t.target.signature=np.roll(t.target.signature,1)
            for now in (1.,1.2,1.4):
                self.assertIsNone(t.update(frame,[obj,("uav",[340,50,120,80],.85)],now))
            for now in (10.,10.2,10.4):
                self.assertIsNone(t.update(frame,[obj],now))
            self.assertFalse(t.target.review_required)

    def test_patch_score_cannot_bypass_aircraft_conflict(self):
        g=self.guard([])
        g.patch_verifier=Mock(threshold=.7)
        g.patch_verifier.scores.return_value={0:.99}
        g.verifier=Head([])
        g.verifier.predict_classes=Mock(return_value=[[600,460,640,480,.8,2]])
        kept,tr=g.verify_candidates(np.zeros((960,1280,3),np.uint8),[0,0,1280,960],[[600,460,640,480,.9]])
        self.assertEqual(kept,[])
        self.assertEqual(tr["checks"][0]["patch_score"],.99)

    def test_tiny_color_change_requires_current_unique_image_agreement(self):
        frame,t=self.tiny_tracker()
        with patch("deployment.rc_plus2.board.field_server.cv2.compareHist",return_value=.65):
            self.assertIsNotNone(t.update(frame,[("uav",[100,100,20,10],.08)],10.17))
        self.assertEqual(t.association_reason,"tiny_uav_continuity_verified")
        self.assertAlmostEqual(t.target.detector_score,.08)

    def test_two_candidates_or_loss_cannot_bypass_color_identity(self):
        frame,t=self.tiny_tracker()
        with patch("deployment.rc_plus2.board.field_server.cv2.compareHist",return_value=.65):
            self.assertIsNone(t.update(frame,[("uav",[100,100,20,10],.8),
                                              ("uav",[102,100,20,10],.8)],10.17))
            self.assertIsNone(t.update(frame,[("uav",[100,100,20,10],.8)],10.3))

    def test_detector_dropout_does_not_publish_tracker_only_control(self):
        frame,t=self.tiny_tracker()
        self.assertIsNone(t.update(frame,[],10.17))
        self.assertEqual(t.state,"unconfirmed")
        self.assertFalse(t.target.searching)
        with patch("deployment.rc_plus2.board.field_server.cv2.compareHist",return_value=.65):
            self.assertIsNotNone(t.update(frame,[("uav",[100,100,20,10],.8)],10.34))
        frame,t=self.tiny_tracker()
        with patch("deployment.rc_plus2.board.field_server.cv2.compareHist",return_value=.9):
            self.assertIsNone(t.update(frame,[("uav",[100,100,20,10],.8)],10.46))

    def test_live_pipeline_switches_to_roi_on_selection_without_discovery_verifier(self):
        frame,tracking=self.tiny_tracker()
        frame=np.zeros((960,1280,3),np.uint8)
        tracking.clear()
        session=Mock()
        item=("uav",[100,100,20,10],.8)
        session.consume.side_effect=[("select",frame,item),None]
        source=Mock()
        source.get.side_effect=[(0,0,frame,10.),(1,0,frame,10.1),None]
        models=Mock()
        models.detect.return_value=[]
        models.boxes=Detectors.boxes
        models.guard.detect_selected.return_value=([[100,100,120,110,.8]],{"views":1})
        options=SimpleNamespace(live_command=None,uav_guard=True,max_fps=12,
                                preview_width=960,preview_quality=65)
        with patch("deployment.rc_plus2.board.field_server.sleep"):
            process_frames(options,session,models,tracking,source,lambda:True,0)
        self.assertEqual(models.guard.detect_selected.call_count,2)
        models.guard.detect.assert_not_called()
        models.guard.verify_candidates.assert_not_called()
        self.assertTrue(all(c.kwargs["control_profile"]=="uav_roi_v1"
                            for c in session.publish.call_args_list))
        self.assertTrue(tracking.target.selection_qualified)
        for call in session.publish.call_args_list:
            self.assertIs(call.args[1],frame,"detector/review pixels must stay at source resolution")
            preview=cv2.imdecode(np.frombuffer(call.args[2],np.uint8),cv2.IMREAD_COLOR)
            self.assertEqual(preview.shape[:2],(360,480))
            self.assertEqual(call.kwargs["diagnostics"]["jpeg_quality"],62)


if __name__=="__main__":
    unittest.main()
