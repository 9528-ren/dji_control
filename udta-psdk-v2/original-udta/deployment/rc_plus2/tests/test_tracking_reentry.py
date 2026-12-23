import unittest
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace
from unittest.mock import Mock, patch

import cv2
import numpy as np

from deployment.rc_plus2.board.field_server import (
    Detectors, Tracking, UavSearch, center_roi, merge_uav_views, process_frames, uav_search_roi,
    FollowTrace, same_texture, target_features,
)
from deployment.rc_plus2.board.labels import COCO_LABELS


class Proposal:
    def __init__(self):
        self.box = None
        self.override = None

    def initialize(self, _image, info):
        self.box = info["init_bbox"]

    def track(self, _image):
        return {"target_bbox": self.override or self.box}


def scene(*objects, kind="person"):
    frame = np.zeros((360, 640, 3), dtype=np.uint8)
    candidates = []
    for box, color in objects:
        x, y, w, h = box
        frame[y:y+h, x:x+w] = color
        candidates.append((kind, box, .92))
    return frame, candidates


class TrackingReentryTest(unittest.TestCase):
    original = [110, 90, 55, 210]
    target_color = (230, 70, 35)
    entrant_color = (30, 220, 40)

    def setUp(self):
        self.proposal = Proposal()
        self.tracking = Tracking(self.proposal, .75)
        frame, _ = scene((self.original, self.target_color))
        self.tracking.start(frame, "person", self.original, 0)

    def test_new_person_cannot_pull_gate_away_from_original(self):
        original = [123, 90, 55, 210]
        entrant = [206, 90, 55, 210]
        frame, candidates = scene((original, self.target_color), (entrant, self.entrant_color))
        self.proposal.override = entrant
        self.assertEqual(self.tracking.update(frame, candidates[::-1], .17), ("person", original))
        self.assertEqual(self.proposal.box, original)

    def test_short_occlusion_keeps_identity_and_rejects_entrant(self):
        entrant = [117, 90, 55, 210]
        frame, candidates = scene((entrant, self.entrant_color))
        self.proposal.override = entrant
        self.assertIsNone(self.tracking.update(frame, candidates, .17))
        self.assertIsNone(self.tracking.update(frame, candidates, 1.05))
        self.assertEqual(self.tracking.state, "unconfirmed")
        original = [115, 90, 55, 210]
        frame, candidates = scene((original, self.target_color))
        self.assertEqual(self.tracking.update(frame, candidates, 1.15), ("person", original))

    def test_two_similar_candidates_wait_instead_of_switching(self):
        left, right = [80, 90, 55, 210], [140, 90, 55, 210]
        frame, candidates = scene((left, self.target_color), (right, self.target_color))
        self.assertIsNone(self.tracking.update(frame, candidates, .17))
        self.assertEqual(self.tracking.state, "unconfirmed")
        self.assertIsNone(self.tracking.update(frame, [], 1.42))
        self.assertEqual(self.tracking.state, "unconfirmed")
        self.assertIsNone(self.tracking.update(frame, [], 9.10))
        self.assertEqual(self.tracking.state, "unconfirmed")
        self.assertIsNotNone(self.tracking.target)

    def test_scan_reidentifies_original_after_large_image_displacement(self):
        rng = np.random.default_rng(12)
        original = rng.integers(0, 255, (128, 96, 3), np.uint8)
        decoy = np.flip(original, axis=0).copy()
        old = [50, 40, 96, 128]
        new = [350, 130, 96, 128]
        other = [140, 170, 96, 128]
        first = np.zeros((360, 640, 3), np.uint8)
        first[40:168, 50:146] = original
        self.tracking.start(first, "person", old, 0)
        track_id = self.tracking.target.track_id
        second = np.zeros_like(first)
        second[130:258, 350:446] = original
        second[170:298, 140:236] = decoy
        candidates = [("person", other, .95), ("person", new, .9)]
        self.assertIsNone(self.tracking.update(second, [candidates[0]], 1.5))
        second[170:298, 140:236] = original
        self.assertIsNone(self.tracking.update(second, candidates, 1.6))
        self.assertEqual(self.tracking.association_reason, "ambiguous_recovery")
        second[170:298, 140:236] = decoy
        for now in (12.7, 12.8):
            self.assertIsNone(self.tracking.update(second, candidates, now))
        self.assertEqual(self.tracking.update(second, candidates, 12.9), ("person", new))
        self.assertEqual(self.tracking.target.track_id, track_id)

    def test_camera_interruption_retains_identity_until_explicit_clear(self):
        selected_id = self.tracking.target.track_id
        self.tracking.target.recovery_hits = 2
        self.tracking.suspend()
        self.assertEqual(self.tracking.target.track_id, selected_id)
        self.assertEqual(self.tracking.state, "unconfirmed")
        self.assertEqual(self.tracking.target.recovery_hits, 0)
        self.assertTrue(self.tracking.target.searching)
        self.tracking.clear()
        self.assertIsNone(self.tracking.target)

    def learned_pose(self):
        rng = np.random.default_rng(17)
        initial = rng.integers(0, 255, (128, 96, 3), np.uint8)
        pose = initial.copy()
        pose[:, 56:] = rng.integers(0, 255, (128, 40, 3), np.uint8)
        returned = pose.copy()
        returned[:, :56] = rng.integers(0, 255, (128, 56, 3), np.uint8)
        box = [50, 40, 96, 128]
        frame = np.zeros((360, 640, 3), np.uint8)
        frame[40:168, 50:146] = initial
        self.tracking.start(frame, "person", box, 0)
        frame[40:168, 50:146] = pose
        for now in (.2, .4, .61):
            self.assertEqual(self.tracking.update(frame, [("person", box, .95)], now), ("person", box))
        self.assertEqual(len(self.tracking.target.recovery_views), 1)
        new = [350, 130, 96, 128]
        next_frame = np.zeros_like(frame)
        next_frame[130:258, 350:446] = returned
        return next_frame, new

    def test_verified_pose_restores_original_when_first_pose_no_longer_matches(self):
        frame, box = self.learned_pose()
        target = self.tracking.target
        features = target_features(frame, box, self.tracking.feature_detector)
        self.assertFalse(same_texture(target.features, features))
        self.assertTrue(same_texture(target.recovery_views[0][1], features))
        for now in (12., 12.2):
            self.assertIsNone(self.tracking.update(frame, [("person", box, .95)], now))
        self.assertEqual(self.tracking.update(frame, [("person", box, .95)], 12.4), ("person", box))
        self.assertIs(self.tracking.target, target)
        self.assertEqual(len(target.recovery_views), 1)

    def test_verified_pose_does_not_choose_between_two_matching_people(self):
        frame, box = self.learned_pose()
        other = [140, 170, 96, 128]
        frame[170:298, 140:236] = frame[130:258, 350:446]
        candidates = [("person", box, .95), ("person", other, .95)]
        for now in (12., 12.2, 12.4):
            self.assertIsNone(self.tracking.update(frame, candidates, now))
        self.assertEqual(self.tracking.association_reason, "ambiguous_recovery")
        self.assertEqual(len(self.tracking.target.recovery_views), 1)

    def test_matching_color_without_matching_texture_is_not_reidentified(self):
        frame, box = self.learned_pose()
        patch_image = frame[130:258, 350:446]
        frame[130:258, 350:446] = np.flip(patch_image, axis=0).copy()
        for now in (12., 12.2, 12.4, 30.):
            self.assertIsNone(self.tracking.update(frame, [("person", box, .95)], now))
        self.assertEqual(self.tracking.recovery_diagnostics["accepted_candidates"], 0)

    def test_color_and_texture_must_match_the_same_verified_view(self):
        frame, box = self.learned_pose()
        # View zero has acceptable colour but wrong texture; view one has
        # matching texture but unacceptable colour. Combining them is unsafe.
        with patch("deployment.rc_plus2.board.field_server.cv2.compareHist", side_effect=[.1, .6]):
            self.assertIsNone(self.tracking.update(frame, [("person", box, .95)], 12.))
        self.assertEqual(self.tracking.recovery_diagnostics["accepted_candidates"], 0)

    def test_pose_memory_is_bounded_and_preserves_the_original_reference(self):
        rng = np.random.default_rng(17)
        box = [50, 40, 96, 128]
        frame = np.zeros((360, 640, 3), np.uint8)
        frame[40:168, 50:146] = rng.integers(0, 255, (128, 96, 3), np.uint8)
        self.tracking.start(frame, "person", box, 0)
        original = self.tracking.target.features
        for index in range(1, 51):
            self.assertEqual(self.tracking.update(frame, [("person", box, .95)], index * .2), ("person", box))
        self.assertEqual(len(self.tracking.target.recovery_views), 4)
        self.assertIs(self.tracking.target.features, original)

    def test_pose_is_not_learned_from_unverified_texture(self):
        rng = np.random.default_rng(17)
        box = [50, 40, 96, 128]
        frame = np.zeros((360, 640, 3), np.uint8)
        frame[40:168, 50:146] = rng.integers(0, 255, (128, 96, 3), np.uint8)
        self.tracking.start(frame, "person", box, 0)
        for now in (.2, .4, .61):
            frame[40:168, 50:146] = rng.integers(0, 255, (128, 96, 3), np.uint8)
            self.assertEqual(self.tracking.update(frame, [("person", box, .95)], now), ("person", box))
        self.assertEqual(self.tracking.target.recovery_views, [])

    def test_diagnostic_selection_preserves_exact_reference_pixels(self):
        frame, candidates = scene((self.original, self.target_color))
        with TemporaryDirectory() as directory:
            trace = FollowTrace(directory)
            self.tracking.trace = trace
            self.tracking.start(frame, "person", self.original, 0)
            path = Path(directory) / self.tracking.target.track_id
            row = json.loads((path / "frames.jsonl").read_text())
            self.assertTrue(row["selection"])
            self.assertEqual(row["target_box"], self.original)
            np.testing.assert_array_equal(cv2.imread(str(path / row["image"])), frame)

    def test_failed_diagnostic_capture_does_not_interrupt_tracking(self):
        frame, _ = scene((self.original, self.target_color))
        trace = FollowTrace("/unused-test-follow-trace")
        with patch.object(Path, "mkdir", side_effect=PermissionError("test disk error")):
            trace.record(frame, [], self.tracking.target, 0, "tracking", "selection", force=True)
        self.assertTrue(trace.failed)

    def test_merged_people_box_is_withheld(self):
        combined = [105, 90, 107, 210]
        frame, candidates = scene((combined, self.target_color))
        self.assertIsNone(self.tracking.update(frame, candidates, .17))
        self.assertEqual(self.tracking.state, "unconfirmed")

    def test_overlap_between_similar_people_pauses_lock_even_with_tracker_bias(self):
        first, second = [107, 90, 55, 210], [138, 90, 55, 210]
        frame, candidates = scene((first, self.target_color), (second, self.target_color))
        self.proposal.override = first
        self.assertIsNone(self.tracking.update(frame, candidates, .12))
        self.assertEqual(self.tracking.association_reason, "person_crowd_ambiguous")

    def test_clear_original_appearance_survives_a_nearby_different_person(self):
        first, second = [109, 90, 55, 210], [151, 90, 55, 210]
        frame, candidates = scene((first, self.target_color), (second, self.entrant_color))
        self.proposal.override = first
        signature = self.tracking.target.recent_signature
        self.assertEqual(self.tracking.update(frame, candidates, .12), ("person", first))
        self.assertIs(self.tracking.target.recent_signature, signature)

    def test_short_appearance_drop_keeps_only_an_already_verified_person(self):
        frame, candidates = scene((self.original, self.target_color))
        for timestamp in (.1, .2, .3):
            self.assertEqual(self.tracking.update(frame, candidates, timestamp), ("person", self.original))
        with patch("deployment.rc_plus2.board.field_server.cv2.compareHist", return_value=.65):
            self.assertEqual(self.tracking.update(frame, candidates, .43), ("person", self.original))
            self.assertIsNone(self.tracking.update(frame, candidates, .70))
            self.assertEqual(self.tracking.association_reason, "appearance_rejected")


class FastUavTest(unittest.TestCase):
    def setUp(self):
        self.proposal = Proposal()
        self.tracking = Tracking(self.proposal, .75)
        self.seed = [120, 100, 24, 16]
        self.target_color = (230, 70, 35)
        self.entrant_color = (30, 220, 40)
        frame, _ = scene((self.seed, self.target_color), kind="uav")
        self.tracking.start(frame, "uav", self.seed, 0)

    def test_fast_small_uav_uses_agreeing_proposal(self):
        moved = [157, 100, 24, 16]
        frame, candidates = scene((moved, self.target_color), kind="uav")
        self.proposal.override = moved
        self.assertEqual(self.tracking.update(frame, candidates, .167), ("uav", moved))
        self.assertEqual(self.tracking.association_reason, "fast_uav_verified")

    def test_fast_proposal_without_consistent_appearance_does_not_switch(self):
        entrant = [157, 100, 24, 16]
        frame, candidates = scene((entrant, self.entrant_color), kind="uav")
        self.proposal.override = entrant
        self.assertIsNone(self.tracking.update(frame, candidates, .167))

    def test_fast_prediction_without_detector_confirmation_does_not_lock(self):
        moved = [157, 100, 24, 16]
        frame, _ = scene((moved, self.target_color), kind="uav")
        self.proposal.override = moved
        self.assertIsNone(self.tracking.update(frame, [], .167))

    def test_fast_candidates_with_ambiguous_identity_are_withheld(self):
        first, second = [157, 100, 24, 16], [160, 100, 24, 16]
        frame, candidates = scene((first, self.target_color), (second, self.target_color), kind="uav")
        self.proposal.override = first
        self.assertIsNone(self.tracking.update(frame, candidates, .167))
        self.assertEqual(self.tracking.association_reason, "ambiguous_candidates")

    def test_old_position_match_and_fast_prediction_do_not_force_an_identity_switch(self):
        moved = [157, 100, 24, 16]
        frame, candidates = scene((self.seed, self.target_color), (moved, self.target_color), kind="uav")
        self.proposal.override = moved
        self.assertIsNone(self.tracking.update(frame, candidates, .167))
        self.assertEqual(self.tracking.association_reason, "ambiguous_candidates")

    def test_detection_schedule_keeps_both_models_during_uav_lock(self):
        frame, candidates = scene((self.seed, self.target_color), kind="uav")
        session = Mock()
        session.consume.side_effect = [None, ("select", frame, candidates[0]), None, None, None, None]
        source = Mock()
        source.get.side_effect = [(i, 0, frame, float(i)) for i in range(6)] + [None]
        detector = Mock()
        detector.detect.side_effect = [candidates, candidates, candidates, [], [], candidates]
        options = SimpleNamespace(live_command=None, locked_aux_interval=2, preview_width=256,
                                  preview_quality=65, max_fps=12)
        with patch("deployment.rc_plus2.board.field_server.sleep"):
            process_frames(options, session, detector, self.tracking, source, lambda: True, 0)
        self.assertEqual([call.args[1] for call in detector.detect.call_args_list],
                         [None, None, None, None, None, None])
        self.assertEqual([call.kwargs["detector_scope"] for call in session.publish.call_args_list],
                         ["all", "all", "all", "all", "all", "all"])

    def test_full_coco_labels_and_fire_hydrant_conflict(self):
        frame = np.zeros((100, 100, 3), np.uint8)
        boxes = Detectors.boxes([[25, 25, 55, 65, .9, i] for i in range(80)], frame, "person")
        self.assertEqual(tuple(item[0] for item in boxes), COCO_LABELS)
        self.assertEqual(len(set(COCO_LABELS)), 80)
        hydrant = boxes[10]
        uav = ("uav", [25, 25, 30, 40], .91)
        search = UavSearch()
        self.assertEqual(search.candidates([hydrant, uav], 1), [hydrant])
        self.assertEqual(search.candidates([uav], 1.1, [uav], (0, 0, 70, 70)), [uav])

    def test_uav_search_alternates_crop_size_at_the_existing_cadence(self):
        frame, candidates = scene((self.seed, self.target_color), kind="uav")
        session, source, detector = Mock(), Mock(), Mock()
        session.consume.return_value = None
        source.get.side_effect = [(i, 0, frame, float(i)) for i in range(7)] + [None]
        detector.detect.return_value = candidates
        options = SimpleNamespace(live_command=None, preview_width=256, preview_quality=65, max_fps=12)
        process_frames(options, session, detector, self.tracking, source, lambda: True, 0)
        self.assertEqual([call.args[1] for call in detector.detect.call_args_list],
                         [None, None, None, "uav", None, None, None, None, "uav"])
        self.assertEqual([call.args[2] for call in detector.detect.call_args_list if call.args[1] == "uav"],
                         [(112, 63, 528, 297), (160, 90, 480, 270)])
        self.assertEqual(session.publish.call_args.kwargs["detector_scope"], "all+tiled_uav")

    def test_static_uav_can_be_confirmed_by_a_second_view(self):
        search = UavSearch()
        uav = ("uav", [111, 44, 23, 12], .36)
        corroboration = ("uav", [111, 44, 24, 11], .21)
        self.assertEqual(search.candidates([uav], 1), [])
        self.assertEqual(search.candidates([uav], 1.18, [corroboration], (0, 0, 200, 120)), [uav])
        self.assertEqual(search.candidates([uav], 1.20), [uav])

    def test_a_repeated_single_view_false_positive_cannot_offer_a_lock(self):
        search = UavSearch()
        clutter = ("uav", [111, 44, 23, 12], .88)
        for now in (1., 1.1, 1.2, 2.2):
            self.assertEqual(search.candidates([clutter], now), [])

    def test_two_crop_sizes_confirm_a_static_uav_beyond_full_frame_range(self):
        search = UavSearch()
        uav = ("uav", [12, 35, 24, 18], .52)
        bounds = (0, 0, 1280, 960)
        first, second = uav_search_roi(bounds, 2), uav_search_roi(bounds, 3)
        self.assertEqual(search.candidates([], 1., [uav], first), [])
        self.assertEqual(search.candidates([], 1.1, [uav], first), [])
        self.assertEqual(search.candidates([], 1.33, [uav], second), [uav])
        self.assertEqual(search.candidates([], 1.34), [])

    def test_uav_search_suppresses_duplicate_boxes_and_keeps_nearby_targets(self):
        search = UavSearch()
        first = ("uav", [70, 45, 23, 15], .65)
        duplicate = ("uav", [71, 45, 22, 15], .45)
        nearby = ("uav", [81, 45, 23, 15], .57)
        crop = (0, 0, 160, 100)
        self.assertEqual(search.candidates([first, duplicate, nearby], 1., [first, nearby], crop),
                         [first, nearby])

    def test_center_crop_detections_map_to_the_original_frame(self):
        det = Detectors.__new__(Detectors)
        det.options = SimpleNamespace(uav_model=True)
        det.uav, det.person = object(), object()
        det.detect_exported = Mock(return_value=[("uav", [12, 16, 20, 16], .7)])
        frame = np.zeros((960, 1280, 3), np.uint8)
        roi = center_roi([0, 120, 1280, 840])
        self.assertEqual(det.detect(frame, "uav", roi), [("uav", [332, 316, 20, 16], .7)])
        self.assertEqual(det.detect_exported.call_args.args[0].shape, (360, 640, 3))

    def test_uav_view_merge_preserves_stronger_raw_prediction_and_coco(self):
        full = ("uav", [50, 50, 20, 20], .31)
        crop = ("uav", [52, 50, 20, 20], .64)
        weaker = ("uav", [53, 52, 20, 20], .29)
        separate = ("uav", [130, 50, 20, 20], .48)
        hydrant = ("fire hydrant", [50, 50, 20, 20], .83)
        self.assertEqual(merge_uav_views([full, hydrant], [weaker, separate, crop]),
                         [crop, hydrant, separate])

    def test_uav_view_merge_does_not_replace_either_of_two_targets_with_one_crop(self):
        left = ("uav", [50, 50, 20, 20], .31)
        right = ("uav", [68, 50, 20, 20], .41)
        overlapping = ("uav", [59, 50, 20, 20], .64)
        self.assertEqual(merge_uav_views([left, right], [overlapping]), [left, right])



if __name__ == "__main__":
    cv2.setNumThreads(1)
    unittest.main()
