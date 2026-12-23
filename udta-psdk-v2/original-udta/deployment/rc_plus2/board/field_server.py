"""Publish paired preview and detection metadata from a single perception pass."""

import argparse
from functools import partial
from collections import deque
from dataclasses import dataclass, field
import hmac
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from math import hypot, log
import os
from pathlib import Path
import signal
import struct
import subprocess
from threading import Condition, Thread
from time import monotonic, sleep, time_ns
from urllib.parse import parse_qs, urlsplit
from uuid import uuid4

import cv2
import numpy as np

from deployment.manifold3.replay import clip_box
from deployment.rc_plus2.board.labels import COCO_LABELS


UAV_PROPOSAL_SCORE = .18
UAV_DISPLAY_SCORE = .25
UAV_ACQUISITION_SCORE = .32
UAV_SEARCH_SECONDS = .85
UAV_SCAN_INTERVAL = 4


def overlap(a, b):
    w = max(0.0, min(a[0] + a[2], b[0] + b[2]) - max(a[0], b[0]))
    h = max(0.0, min(a[1] + a[3], b[1] + b[3]) - max(a[1], b[1]))
    intersection = w * h
    return intersection / max(1e-9, a[2] * a[3] + b[2] * b[3] - intersection)


def appearance(image, box, kind=None):
    x, y, w, h = box
    # The person's torso is less sensitive to swinging limbs and background inside the box.
    inset, top_fraction, bottom_fraction = (.24, .19, .58) if kind == "person" else (.12, .10, .88)
    left, top = int(x + w * inset), int(y + h * top_fraction)
    crop = image[top:max(top + 1, round(y + h * bottom_fraction)),
                 left:max(left + 1, round(x + w * (1 - inset)))]
    hsv = cv2.cvtColor(crop, cv2.COLOR_BGR2HSV)
    histogram = cv2.calcHist([hsv], [0, 1, 2], None, [12, 8, 8], [0, 180, 0, 256, 0, 256])
    return cv2.normalize(histogram, histogram, alpha=1, norm_type=cv2.NORM_L1)


def target_features(image, box, detector, kind=None):
    x, y, w, h = map(int, box)
    if min(w, h) < 24:
        return (), None
    patch = cv2.resize(image[y:y+h, x:x+w], (96, 128))
    mask = None
    if kind == "uav":
        # Avoid proving identity from the scenery at the edges of a box.
        mask = np.zeros(patch.shape[:2], dtype=np.uint8)
        cv2.ellipse(mask, (48, 64), (36, 44), 0, 0, 360, 255, -1)
    return detector.detectAndCompute(cv2.cvtColor(patch, cv2.COLOR_BGR2GRAY), mask)


def texture_evidence(reference, candidate):
    first, descriptors = reference
    second, other = candidate
    evidence = dict(accepted=False, reference_points=0 if descriptors is None else len(descriptors),
                    candidate_points=0 if other is None else len(other), matches=0, inliers=0)
    if descriptors is None or other is None or min(len(descriptors), len(other)) < 8:
        return evidence
    pairs = cv2.BFMatcher(cv2.NORM_HAMMING).knnMatch(descriptors, other, k=2)
    good = [pair[0] for pair in pairs if len(pair) == 2 and pair[0].distance < .72 * pair[1].distance]
    evidence["matches"] = len({match.trainIdx for match in good})
    if evidence["matches"] < 8:
        return evidence
    source = np.float32([first[match.queryIdx].pt for match in good])
    target = np.float32([second[match.trainIdx].pt for match in good])
    _, inliers = cv2.estimateAffinePartial2D(source, target, ransacReprojThreshold=3)
    evidence["inliers"] = 0 if inliers is None else int(inliers.sum())
    evidence["accepted"] = evidence["inliers"] >= max(8, .7 * len(good))
    return evidence


def same_texture(reference, candidate):
    return texture_evidence(reference, candidate)["accepted"]


class FollowTrace:
    """Opt-in, bounded source-frame capture for repeatable association diagnosis."""
    def __init__(self, directory):
        self.directory = Path(directory)
        self.count = 0
        self.last_at = float("-inf")
        self.failed = False

    def record(self, frame, objects, target, now, state, reason, evidence=None, force=False, prediction=None):
        if self.failed or self.count >= 450 or not target or target.kind != "person":
            return
        try:
            directory = self.directory / target.track_id
            directory.mkdir(parents=True, exist_ok=True)
            name = f"{self.count:04d}.png"
            if not cv2.imwrite(str(directory / name), frame, [cv2.IMWRITE_PNG_COMPRESSION, 1]):
                raise OSError("Could not save follow diagnostic frame")
            row = dict(image=name, time=now, state=state, reason=reason, objects=objects,
                       track_id=target.track_id, target_box=target.box, recovery=evidence,
                       selection=force, prediction=prediction,
                       reference_count=1 + len(target.recovery_views))
            with (directory / "frames.jsonl").open("a", encoding="utf-8") as output:
                output.write(json.dumps(row, allow_nan=False) + "\n")
            self.count += 1
            self.last_at = now
        except (OSError, cv2.error, ValueError, TypeError):
            # Diagnostics must never interrupt the camera/control pipeline.
            self.failed = True


@dataclass
class Target:
    kind: str
    box: list
    signature: np.ndarray
    confirmed: float
    recent_signature: np.ndarray
    features: tuple
    track_id: str
    selection_qualified: bool = False
    detector_score: float = 0.0
    velocity: tuple = (0.0, 0.0)
    searching: bool = False
    crowd_at: float = float("-inf")
    recovery_box: list = None
    recovery_hits: int = 0
    verified_appearance_at: float = float("-inf")
    verified_appearance_count: int = 0
    recovery_views: list = field(default_factory=list)
    short_views: list = field(default_factory=list)
    continuous_hits: int = 0
    last_recovery_at: float = float("-inf")
    recent_only: bool = False
    review_required: bool = False
    last_view_at: float = float("-inf")


class Tracking:
    def __init__(self, tracker, verify_timeout, trace=None):
        self.tracker = tracker
        self.verify_timeout = verify_timeout
        self.target = None
        self.state = "idle"
        self.association_reason = None
        self.recovery_diagnostics = None
        self.trace = trace
        self.prediction = None
        self.feature_detector = cv2.ORB_create(nfeatures=180, edgeThreshold=8, patchSize=15, fastThreshold=12)

    def start(self, frame, kind, box, now, selection_qualified=False):
        signature = appearance(frame, box, kind)
        self.target = Target(kind, box, signature, now, signature,
                             target_features(frame, box, self.feature_detector, kind), uuid4().hex,
                             selection_qualified=selection_qualified)
        self.tracker.initialize(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB), {"init_bbox": box})
        self.state = "tracking"
        self.association_reason = "selection"
        self.target.last_view_at = now
        if self.trace:
            self.trace.record(frame, [(kind, box, 1.)], self.target, now, self.state,
                              self.association_reason, force=True)

    def clear(self, state="idle"):
        self.target = None
        self.state = state
        self.association_reason = None
        self.recovery_diagnostics = None

    def suspend(self):
        """Keep the selected identity while awaiting fresh camera observations."""
        if self.target is None:
            return
        self.target.short_views.clear()
        self.target.continuous_hits = 0
        self.target.searching = True
        self.target.recovery_box = None
        self.target.recovery_hits = 0
        self.state = "unconfirmed"
        self.association_reason = "camera_observation_interrupted"

    def update(self, frame, objects, now, *, edge_confirmation=False):
        self.recovery_diagnostics = None
        self.prediction = None
        selected = self.target
        if selected is None:
            return None
        selected.detector_score = 0.0
        expiry = now - selected.confirmed
        timeout = max(self.verify_timeout, 1.4) if selected.kind == "person" else self.verify_timeout
        if edge_confirmation and (selected.kind != "uav" or selected.searching
                                  or self.state != "tracking" or not 0 < expiry <= .45):
            objects = []
        if expiry > timeout:
            selected.searching = True
            return self.recover_selected(frame, objects, now)
        rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
        prediction = None if selected.searching else clip_box(
            self.tracker.track(rgb)["target_bbox"], frame.shape)
        self.prediction = prediction
        if edge_confirmation and (prediction is None or len(objects)!=1
                                  or overlap(objects[0][1],prediction)<.50):
            objects = []
        x, y, w, h = selected.box
        horizon = min(.45, expiry)
        dx, dy = selected.velocity
        prior = (x + dx * horizon, y + dy * horizon, w, h)
        radius_x = max(26.0, w * .85)
        radius_y = max(26.0, h * .55)
        ranked = []
        fast_matches = []
        same_kind_count = 0
        crowd_candidates = []
        appearance_rejected = False
        uav_continuity_indices = set()
        person_count = sum(kind == "person" for kind, _, _ in objects)
        for index, (kind, box, score) in enumerate(objects):
            if kind != selected.kind:
                continue
            same_kind_count += 1
            bx, by, bw, bh = box
            distance = hypot((bx + bw / 2 - prior[0] - w / 2) / radius_x,
                             (by + bh / 2 - prior[1] - h / 2) / radius_y)
            if kind == "person" and distance <= 1.35:
                crowd_candidates.append(box)
            outside_prior = distance > 1.35
            agreement = overlap(box, prediction) if prediction is not None else 0.0
            image_center_agreement = (prediction is not None and agreement >= .30
                and hypot(bx+bw/2-prediction[0]-prediction[2]/2,
                          by+bh/2-prediction[1]-prediction[3]/2) <= .25*max(bw,bh))
            if outside_prior and not (kind == "uav" and max(w, h, bw, bh) <= 64
                    and expiry <= .45 and distance <= 2.0 and agreement >= .50 and score >= .45):
                continue
            width_change, height_change = log(bw / w), log(bh / h)
            aspect_change = abs(width_change - height_change)
            if aspect_change > .54 or abs(width_change + height_change) > 1.2:
                continue
            signature = appearance(frame, box, kind)
            anchor = cv2.compareHist(selected.signature, signature, cv2.HISTCMP_BHATTACHARYYA)
            recent = cv2.compareHist(selected.recent_signature, signature, cv2.HISTCMP_BHATTACHARYYA)
            visual = min(anchor, recent)
            if anchor > .70 or visual > (.49 if selected.searching else .56):
                continuity = (kind == "person" and person_count == 1 and not selected.searching
                              and selected.verified_appearance_count >= 3
                              and now - selected.verified_appearance_at <= .36
                              and visual <= .79 and agreement >= .65 and score >= .65
                              and overlap(box, selected.box) >= .75)
                # Tiny UAV color histograms mostly describe changing background.
                # Override only during uninterrupted, unique detector/LETrack
                # agreement. This cannot reacquire an identity after a loss.
                uav_continuity = (kind == "uav" and not selected.searching and 0 <= expiry <= .45
                    and anchor <= .70 and visual <= .70
                    and max(w,h,bw,bh) <= 80 and min(w,h,bw,bh) >= 4
                    and distance <= 2.0 and image_center_agreement
                    and (overlap(box,selected.box) >= .40 or score >= .45)
                    and score >= .06 and aspect_change <= .32
                    and abs(width_change+height_change) <= .70
                    and sum(k == "uav" and overlap(other,prediction) >= .30
                            for k,other,_ in objects) == 1)
                if uav_continuity:
                    continuity = True
                    uav_continuity_indices.add(index)
                if not continuity:
                    appearance_rejected = True
                    continue
            if outside_prior:
                # A small target can cross its normal gate between frames. Both image
                # models and both appearance references must agree before extending it.
                if ((anchor <= .38 and recent <= .38) or index in uav_continuity_indices) and aspect_change <= .32:
                    fast_matches.append((index, box, signature, visual, distance, agreement))
                continue
            cost = (.44 * distance + .43 * visual + .18 * (1 - overlap(box, prior))
                    + .08 * aspect_change - .044 * agreement - .015 * score)
            ranked.append((cost, index, box, signature, visual, distance, agreement, anchor))
        if any(overlap(a, b) >= .12 for i, a in enumerate(crowd_candidates)
                for b in crowd_candidates[i+1:]):
            selected.crowd_at = now
        crowded = now - selected.crowd_at <= .42
        ranked.sort(key=lambda match: (match[0], match[1]))
        conflicting_motion = bool(ranked and fast_matches)
        fast_verified = not ranked and len(fast_matches) == 1
        if fast_verified:
            ranked.append((0.0, *fast_matches[0], 0.0))
        ambiguous_crowd = False
        if crowded and ranked:
            anchor = ranked[0][-1]
            ambiguous_crowd = (anchor > .48
                or any(other[-1] - anchor < .13 for other in ranked[1:])
                or (selected.searching and overlap(ranked[0][2], prior) < .35))
        if (ranked and not conflicting_motion and not ambiguous_crowd
                and (len(ranked) == 1 or ranked[1][0] - ranked[0][0] >= .105)):
            _, match_index, verified, signature, visual, distance, agreement, anchor = ranked[0]
            recovering = selected.searching
            if prediction is None or agreement < .30:
                self.tracker.initialize(rgb, {"init_bbox": verified})
            bx, by, bw, bh = verified
            if expiry >= .04:
                vx = (bx + bw / 2 - x - w / 2) / expiry
                vy = (by + bh / 2 - y - h / 2) / expiry
                selected.velocity = (.55 * dx + .45 * vx, .55 * dy + .45 * vy)
            if anchor <= .70 and visual <= .56:
                selected.verified_appearance_at = now
                selected.verified_appearance_count += 1
            if not recovering and not crowded and anchor <= .70 and visual < .35 and distance < .70:
                selected.recent_signature = .88 * selected.recent_signature + .12 * signature
            if (selected.kind == "person" and person_count == 1 and not recovering and not crowded
                    and selected.verified_appearance_count >= 3 and expiry <= .35
                    and anchor <= .45 and visual < .30 and agreement >= .65 and distance < .70
                    and overlap(verified, selected.box) >= .65 and objects[match_index][2] >= .65
                    and now - selected.last_view_at >= .6):
                features = target_features(frame, verified, self.feature_detector)
                # Every stored pose must still geometrically match the immutable
                # original. Never learn from a lost, ambiguous, or recovered candidate.
                if same_texture(selected.features, features):
                    selected.recovery_views.append((signature.copy(), features))
                    selected.recovery_views = selected.recovery_views[-4:]
                selected.last_view_at = now
            if (selected.kind == "uav" and not recovering and not fast_verified
                    and not uav_continuity_indices and same_kind_count == 1 and expiry <= .35
                    and selected.verified_appearance_count >= 3 and agreement >= .55
                    and distance < .75 and objects[match_index][2] >= .60
                    and now - selected.last_view_at >= .8):
                features = target_features(frame, verified, self.feature_detector, "uav")
                if same_texture(selected.features, features):
                    selected.recovery_views.append((signature.copy(), features))
                    selected.recovery_views = selected.recovery_views[-4:]
                selected.last_view_at = now
            # Short-lived references are not added to trusted long-term views.
            # Require sustained, unique, independent image and detector agreement.
            if selected.kind == "uav":
                stable = (not recovering and not fast_verified and not uav_continuity_indices
                          and same_kind_count == 1 and 0 < expiry <= .35
                          and agreement >= .65 and distance < .75 and visual <= .50
                          and min(bw,bh) >= 48 and objects[match_index][2] >= .70)
                selected.continuous_hits = selected.continuous_hits + 1 if stable else 0
                if selected.continuous_hits >= 3 and (not selected.short_views
                        or now - selected.short_views[-1][0] >= .30):
                    features = target_features(frame, verified, self.feature_detector, "uav")
                    if features[1] is not None:
                        selected.short_views.append((now, signature.copy(), features))
                        selected.short_views = selected.short_views[-10:]
            selected.box = verified
            selected.detector_score = float(objects[match_index][2])
            selected.confirmed = now
            selected.searching = False
            self.state = "tracking"
            if fast_verified:
                self.association_reason = "fast_uav_verified"
            elif match_index in uav_continuity_indices:
                self.association_reason = "tiny_uav_continuity_verified"
            else:
                self.association_reason = "identity_reconfirmed" if recovering else "identity_verified"
            return selected.kind, verified
        selected.searching = True
        self.state = "unconfirmed"
        selected.continuous_hits = 0
        if ambiguous_crowd:
            self.association_reason = "person_crowd_ambiguous"
        elif ranked or fast_matches:
            self.association_reason = "ambiguous_candidates"
        elif appearance_rejected:
            self.association_reason = "appearance_rejected"
        elif same_kind_count:
            self.association_reason = "no_verified_candidate"
        else:
            self.association_reason = "no_detection"
            # Advance image tracking through a brief detector-only dropout, but
            # publish no lock/control observation until a detection agrees again.
            if selected.kind == "uav" and expiry <= .45 and prediction is not None:
                selected.searching = False
        return None

    def recover_selected(self, frame, objects, now):
        selected = self.target
        self.state = "unconfirmed"
        self.association_reason = "searching_original"
        candidates = []
        references = [(selected.signature, selected.features), *selected.recovery_views]
        diagnostics = []
        selected.continuous_hits = 0
        short_match = False
        unique = sum(k=="uav" and s>=.35 for k,_,s in objects)==1
        for kind, box, score in objects:
            if kind != selected.kind or score < .35:
                continue
            signature = appearance(frame, box, kind)
            features = None
            views = []
            matched = False
            for index, (reference_signature, reference_features) in enumerate(references):
                color = float(cv2.compareHist(reference_signature, signature, cv2.HISTCMP_BHATTACHARYYA))
                detail = dict(view=index, color_distance=round(color, 4), accepted=False)
                if color <= (.50 if kind == "uav" else .30):
                    if features is None:
                        features = target_features(frame, box, self.feature_detector, kind)
                    detail.update(texture_evidence(reference_features, features))
                    if kind == "uav" and color > .30:
                        detail["accepted"] = detail["accepted"] and detail["inliers"] >= 12
                views.append(detail)
                matched = matched or detail["accepted"]
            # Recent views can restore visual continuity only. Never grant
            # flight eligibility from this weaker, short-term evidence.
            votes = 0
            if (not matched and kind=="uav" and unique and score>=.60
                    and min(box[2:])>=48 and 0 < now-selected.confirmed <= 6.):
                for stamp, ref_hist, ref_feat in selected.short_views:
                    if not 0 < now-stamp <= 8.:
                        continue
                    color = cv2.compareHist(ref_hist, signature, cv2.HISTCMP_BHATTACHARYYA)
                    if color > .35:
                        continue
                    if features is None:
                        features=target_features(frame,box,self.feature_detector,kind)
                    proof=texture_evidence(ref_feat,features)
                    if proof["accepted"] and proof["inliers"]>=12:
                        votes+=1
                if votes>=2:
                    short_match=matched=True
            diagnostics.append(dict(box=box, score=float(score), views=views, recent_votes=votes))
            if matched:
                candidates.append(box)
        self.recovery_diagnostics = dict(reference_count=len(references), candidates=diagnostics,
                                         accepted_candidates=len(candidates))
        if len(candidates) != 1:
            selected.recovery_box = None
            selected.recovery_hits = 0
            if candidates:
                self.association_reason = "ambiguous_recovery"
            return None
        box = candidates[0]
        consecutive = (selected.recovery_box is not None and overlap(selected.recovery_box, box) >= .25
                       and (selected.kind!="uav" or 0 < now-selected.last_recovery_at <= .45))
        selected.recovery_hits = selected.recovery_hits + 1 if consecutive else 1
        selected.recent_only = short_match or (consecutive and selected.recent_only)
        selected.last_recovery_at = now
        selected.recovery_box = box
        if selected.recovery_hits < 3:
            return None
        self.tracker.initialize(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB), {"init_bbox": box})
        selected.box, selected.confirmed, selected.velocity = box, now, (0., 0.)
        selected.detector_score = max(score for kind,b,score in objects
                                      if kind == selected.kind and overlap(b,box) >= .99)
        selected.searching, selected.recovery_hits, selected.recovery_box = False, 0, None
        self.state, self.association_reason = "tracking", "original_reacquired"
        if selected.recent_only:
            selected.selection_qualified = False
            selected.review_required = True
            self.association_reason = "visual_reentry_needs_confirmation"
        selected.short_views.clear()
        return selected.kind, box


class Detectors:
    def __init__(self, options):
        self.options = options
        self.guard = None
        if getattr(options, "uav_guard", None):
            from deployment.rc_plus2.board.guarded_uav import GuardedUav
            self.guard = GuardedUav(options.uav_guard, options.onnx_cuda)
        if options.uav_model:
            from deployment.manifold3.tensorrt_detect import Engine, OnnxCpu
            if options.uav_model.suffix == ".onnx":
                self.uav = OnnxCpu(options.uav_model, use_cuda=options.onnx_cuda)
                self.person = OnnxCpu(options.person_model, use_cuda=options.onnx_cuda)
            else:
                self.uav = Engine(options.uav_model)
                self.person = Engine(options.person_model, 85)
        else:
            from ultralytics import YOLO
            self.uav = YOLO(str(options.uav_weights))
            self.person = YOLO(str(options.person_weights))
            if self.uav.names != {0: "UAV"} or self.person.names != dict(enumerate(COCO_LABELS)):
                raise ValueError("Expected single-class UAV and COCO weights")

    def detect(self, frame, primary_kind=None, uav_roi=None):
        results = []
        for network, kind in ((self.uav, "uav"), (self.person, "person")):
            if primary_kind is not None and (kind == "uav") != (primary_kind == "uav"):
                continue
            sample = frame
            if kind == "uav" and uav_roi is not None:
                left, top, right, bottom = uav_roi
                sample = frame[top:bottom, left:right]
            if self.options.uav_model:
                detections = self.detect_exported(sample, network, kind)
            else:
                threshold = UAV_PROPOSAL_SCORE if kind == "uav" else .25
                boxes = network.predict(sample, device=self.options.device, imgsz=640, rect=kind != "uav",
                                        conf=threshold, verbose=False)[0].boxes
                detections = self.boxes(boxes.data.cpu().tolist(), sample, kind)
            if sample is not frame:
                detections = [(label, [x + left, y + top, w, h], score)
                              for label, (x, y, w, h), score in detections
                              if x >= 2 and y >= 2 and x + w <= sample.shape[1] - 2
                              and y + h <= sample.shape[0] - 2]
            results.extend(detections)
        return results

    def detect_exported(self, frame, network, kind):
        from deployment.manifold3.tensorrt_detect import decode, prepare, yolov5_nms

        image, ratio, left, top = prepare(frame, network.height, network.width)
        boxes = network.infer(image)
        if kind == "person":
            boxes = yolov5_nms(boxes, .30, .45)
        threshold = UAV_PROPOSAL_SCORE if kind == "uav" else .25
        return self.boxes(decode(boxes, threshold, ratio, left, top, frame.shape), frame, kind)

    @staticmethod
    def boxes(rows, frame, kind):
        objects = []
        labels = ("uav",) if kind == "uav" else COCO_LABELS
        for x1, y1, x2, y2, score, label in rows:
            index = int(label)
            if not 0 <= index < len(labels):
                continue
            box = clip_box((x1, y1, x2 - x1, y2 - y1), frame.shape)
            if box is not None:
                objects.append((labels[index], box, float(score)))
        return objects


class UavAcquisition:
    """Conservative discovery; low-score raw proposals stay available in diagnostics.

    A stationary/hovering UAV can pass: motion is never required. Qualification
    is not a guarantee of identity and does not bypass the tracker or flight checks.
    """
    def __init__(self, threshold=.05, confirmations=1):
        self.threshold = threshold
        self.confirmations = confirmations
        self.previous = []

    def update(self, candidates, other_objects, now):
        fixed = [box for kind, box, score in other_objects
                 if score >= .6 and kind in {"fire hydrant", "stop sign", "parking meter", "traffic light", "bench"}]
        states, accepted = [], []
        for kind, box, score in candidates:
            if kind != "uav" or score < self.threshold or min(box[2:]) < 3:
                continue
            if any(overlap(box, other) >= .42 for other in fixed):
                continue
            matches = [(overlap(box, old), hits) for old, stamp, hits in self.previous
                       if 0 < now-stamp <= 2.0 and overlap(box, old) >= .25]
            hits = 1 + max(matches, default=(0.,0))[1]
            states.append((box, now, hits))
            if hits >= self.confirmations:
                accepted.append((kind, box, score))
        self.previous = states
        return accepted


class UavSearch:
    """Confirm new UAVs using the current image and a recent, distinct view."""

    def __init__(self):
        self.recent = deque()
        self.confirmed = []

    def candidates(self, full, now, crop=(), roi=None, locked_box=None):
        fixed = [box for kind, box, score in full
                 if score >= .50 and kind in {"fire hydrant", "stop sign", "parking meter",
                                              "traffic light", "bench"}]

        def uavs(objects):
            return [item for item in objects if item[0] == "uav"
                    and not any(overlap(item[1], box) >= .42 for box in fixed)]

        full_uavs, crop_uavs = uavs(full), uavs(crop)
        while self.recent and now - self.recent[0][0] > UAV_SEARCH_SECONDS:
            self.recent.popleft()
        self.recent.append((now, None, full_uavs))
        if roi is not None:
            self.recent.append((now, roi, crop_uavs))

        previous = [(stamp, box) for stamp, box in self.confirmed if now - stamp <= UAV_SEARCH_SECONDS]
        self.confirmed = list(previous)
        accepted = []
        for label, box, score in merge_uav_views(full_uavs, crop_uavs):
            if score < UAV_DISPLAY_SCORE:
                continue
            views = {}
            for _, region, items in self.recent:
                strongest = max((value for _, other, value in items if overlap(box, other) >= .35),
                                default=0.)
                if strongest > views.get(region, 0.):
                    views[region] = strongest
            if locked_box is not None and overlap(box, locked_box) >= .40:
                accepted.append((label, box, score))
            elif len(views) >= 2 and max(views.values()) >= UAV_ACQUISITION_SCORE:
                accepted.append((label, box, score))
                self.confirmed = [(stamp, other) for stamp, other in self.confirmed
                                  if overlap(box, other) < .35]
                self.confirmed.append((now, box))
            elif any(overlap(box, other) >= .40 for _, other in previous):
                accepted.append((label, box, score))
        distinct = []
        for item in sorted(accepted, key=lambda detection: detection[2], reverse=True):
            if not any(overlap(item[1], kept[1]) >= .60 for kept in distinct):
                distinct.append(item)
        return [item for item in full if item[0] != "uav"] + distinct


def uav_search_roi(content_box, pass_index):
    # Two magnifications at each position let a crop-only candidate be confirmed,
    # even if it is too small to appear in the full-frame pass.
    positions = ((.5, .5), (0., 0.), (1., 0.), (0., 1.), (1., 1.))
    horizontal, vertical = positions[(pass_index // 2) % len(positions)]
    fraction = .50 if pass_index % 2 else .65
    left, top, right, bottom = content_box
    width, height = right - left, bottom - top
    crop_width, crop_height = round(width * fraction), round(height * fraction)
    x = left + round((width - crop_width) * horizontal)
    y = top + round((height - crop_height) * vertical)
    return x, y, x + crop_width, y + crop_height


def center_roi(content_box, fraction=.50):
    left, top, right, bottom = content_box
    x = round((right - left) * (1 - fraction) / 2)
    y = round((bottom - top) * (1 - fraction) / 2)
    return left + x, top + y, right - x, bottom - y


def merge_uav_views(full, crop):
    """Keep the original prediction with the highest score for overlapping UAV boxes."""
    merged = list(full)
    for candidate in sorted(crop, key=lambda item: item[2], reverse=True):
        matches = [i for i, (kind, box, _) in enumerate(merged)
                   if kind == "uav" and overlap(candidate[1], box) >= .35]
        if not matches:
            merged.append(candidate)
        elif len(matches) == 1 and candidate[2] > merged[matches[0]][2]:
            merged[matches[0]] = candidate
    return merged


def normalized(box, image):
    h, w = image.shape[:2]
    x, y, bw, bh = box
    return [round(x / w, 6), round(y / h, 6), round((x + bw) / w, 6), round((y + bh) / h, 6)]


def clear_preview_padding(image):
    """Recover the active image rectangle from FFmpeg's magenta padding."""
    height, width = image.shape[:2]
    def marker(pixels):
        return (pixels[..., 0] > 240) & (pixels[..., 1] < 15) & (pixels[..., 2] > 240)

    rows = marker(image[:, width // 4:width * 3 // 4:width // 16]).all(axis=1)
    cols = marker(image[height // 4:height * 3 // 4:height // 16, :]).all(axis=0)
    def border(mask):
        left, right = np.where(~mask)[0][[0, -1]] if not mask.all() else (0, len(mask) - 1)
        if (left > 0 and len(mask) - right - 1 > 0
                and abs(left - (len(mask) - right - 1)) <= 4):
            return int(left), int(right + 1)
        return 0, len(mask)

    top, bottom = border(rows)
    left, right = border(cols)
    if (left, top, right, bottom) != (0, 0, width, height):
        image = image.copy()
        image[:top] = 0
        image[bottom:] = 0
        image[:, :left] = 0
        image[:, right:] = 0
    return image, [left, top, right, bottom]


SELECTION_REFERENCE_MAX_AGE_S = 2.0


class ReviewTrail:
    """Short visual hints only. No access to lock state or control eligibility."""
    def __init__(self):
        self.reset()

    def reset(self):
        self.key = self.box = self.velocity = None
        self.stamp = self.proof_at = float("-inf")

    def hint(self, key, stamp, proposals, diagnostics):
        # The full list stays available to manual review. Never interpolate
        # a box on a frame lacking a unique, actual detector observation.
        strong = [i for i,(kind,_,score) in enumerate(proposals) if kind=="uav" and score>=.35]
        if len(strong)!=1 or key!=self.key or not 0 < stamp-self.stamp <= .35:
            self.reset()
        if len(strong)!=1:
            return None
        i=strong[0]
        _,box,score=proposals[i]
        x,y,w,h=box
        evidence=diagnostics or {}
        if evidence.get("accepted_candidates")==1:
            self.proof_at=stamp
        elif (not self.box or stamp-self.proof_at>.40 or score<.70 or min(w,h)<48):
            self.reset()
            return None
        velocity=None
        if self.box and stamp>self.stamp:
            a,b,c,d=self.box
            dt=stamp-self.stamp
            dx=x+w/2-a-c/2
            dy=y+h/2-b-d/2
            if stamp!=self.proof_at:
                if (min(c,d)<48 or max(abs(log(w/c)),abs(log(h/d)))>.25
                        or overlap(box,self.box)<.15 or hypot(dx/c,dy/d)>.75):
                    self.reset()
                    return None
                if self.velocity is not None:
                    vx,vy=self.velocity
                    if hypot((dx-vx*dt)/c,(dy-vy*dt)/d)>.40:
                        self.reset()
                        return None
            velocity=(dx/dt,dy/dt)
        self.key,self.stamp,self.box,self.velocity=key,stamp,box,velocity
        return i


class Session:
    def __init__(self, audit, mode):
        self.condition = Condition()
        self.history = deque(maxlen=16)
        self.proposal_history = deque(maxlen=16)
        self.review_history = deque(maxlen=16)
        self.review_pins = deque(maxlen=4)
        self.review_trail = ReviewTrail()
        self.packet = None
        self.preview_epoch = 0
        self.pending = None
        self.audit = audit
        self.mode = mode
        self.viewer = None
        self.session_id = uuid4().hex

    def log(self, event, **values):
        with self.condition:
            line = json.dumps(dict(event=event, time_ns=time_ns(), board_session=self.session_id, **values), allow_nan=False)
            self.audit.write(line + "\n")
            self.audit.flush()

    def publish(self, index, image, jpeg, objects, tracking, locked, compute_ms,
                content_box, captured_at, detector_scope="all", detector_profile=None, diagnostics=None,
                proposals=(), control_profile=None):
        # A recent-view match maintains an internal ROI, never an authorized
        # lock. Use the existing amber review path on all controller versions.
        review = getattr(tracking.target, "review_required", False)
        if review:
            if locked is not None:
                proposals=[("uav",locked[1],tracking.target.detector_score)]
            objects=[item for item in objects if item[0]!="uav"]
            locked=None
            control_profile="uav_visual_review"
        data = dict(seq=index, mode=self.mode, state="unconfirmed" if review else tracking.state, count=len(objects),
                    compute_ms=round(compute_ms, 2),
                    source_size=[image.shape[1], image.shape[0]], jpeg_bytes=0 if callable(jpeg) else len(jpeg),
                    content_box=content_box, detector_scope=detector_scope,
                    objects=[dict(id=i, kind=kind, box=normalized(box, image), score=round(score, 4))
                             for i, (kind, box, score) in enumerate(objects)])
        data["detector_profile"] = detector_profile
        data["control_profile"] = control_profile
        data["protocol"] = 3
        data["uav_proposals"] = [dict(id=i,box=normalized(box, image), score=round(score,4))
                                 for i,(kind,box,score) in enumerate(proposals[:128]) if kind == "uav"]
        if data["state"]=="unconfirmed" and getattr(tracking.target,"kind",None)=="uav":
            if review and locked is None and tracking.state=="tracking":
                # Existing recent-only track remains manual review only.
                hint=0 if len(proposals)==1 else None
                self.review_trail.reset()
            else:
                hint=self.review_trail.hint((tracking.target.track_id,tuple(content_box)),captured_at,
                                            proposals,getattr(tracking,"recovery_diagnostics",None))
            for item in data["uav_proposals"]:
                item["reentry_hint"]=item["id"]==hint
        else:
            self.review_trail.reset()
        if (not locked and data["state"]=="unconfirmed" and diagnostics
                and diagnostics.get("partial_visual_box") is not None):
            data["partial_visual_box"]=diagnostics["partial_visual_box"]
        data["board_id"] = self.session_id
        data["decoded_at_unix_ns"] = time_ns() - round((monotonic() - captured_at) * 1e9)
        data["decoded_at_monotonic_ns"] = round(captured_at * 1e9)
        if locked is not None:
            kind, box = locked
            data["locked"] = dict(kind=kind, box=normalized(box, image))
            if kind == "uav":
                data["locked"].update(flight_qualified=getattr(tracking.target,"selection_qualified",False),
                                      score=getattr(tracking.target,"detector_score",0.))
        if tracking.target is not None:
            data["track_id"] = tracking.target.track_id
            data["selected_kind"] = tracking.target.kind
        if tracking.association_reason:
            data["association_reason"] = tracking.association_reason
        if review:
            data["association_reason"]="visual_reentry_needs_confirmation"
        if callable(jpeg):
            data["jpeg_deferred"] = True
        now = monotonic()
        with self.condition:
            self.history.append((index, now, image, objects))
            self.proposal_history.append((index,now,image,proposals))
            self.review_history.append((index,now,image,data,captured_at))
            self.packet = (index, now, jpeg, data, captured_at)
            self.condition.notify_all()
        self.log("frame", **data, diagnostics=diagnostics)

    def _review_packet(self, seq, requested_at, metadata_only):
        with self.condition:
            self.viewer = monotonic()
            self.condition.notify_all()
            found = next((r for r in reversed(self.review_history) if r[0] == seq), None)
            if found is None:
                return None
            _, stamp, image, original, captured_at = found
            if not 0 <= monotonic() - stamp <= 8.:
                return None
            pin = next((p for p in reversed(self.proposal_history)
                        if p[0] == seq and p[2] is image), None)
            if pin is None:
                return None
            self.review_pins.append(pin)
        # Published image buffers are immutable. Do not block the next live publication.
        ok, jpeg = cv2.imencode(".jpg", image, [cv2.IMWRITE_JPEG_QUALITY, 90])
        with self.condition:
            now = monotonic()
            if not ok or not 0 <= now-stamp <= 8. or not any(p is pin for p in self.review_pins):
                return None
        data = dict(original, mode="review", review_only=True, jpeg_bytes=0 if callable(jpeg) else len(jpeg),
                    source_age_ms=round((now-captured_at)*1000, 2),
                    board_wait_ms=round((now-requested_at)*1000, 2))
        header = json.dumps(data, separators=(",", ":"), allow_nan=False).encode()
        return header if metadata_only else struct.pack(">I", len(header)) + header + jpeg.tobytes()

    def get(self, after, metadata_only=False):
        requested_at = monotonic()
        if after <= -2:
            return self._review_packet(-2-after, requested_at, metadata_only)

        def ready():
            if not (self.packet and self.packet[0] > after and monotonic() - self.packet[1] <= 1.6):
                return False
            # Prefer a newly published observation over a completed result that
            # waited during the previous MOP roundtrip. Waiting is explicitly
            # reported as board_wait_ms; control age limits remain unchanged.
            selected=self.packet[3].get('control_profile')=='uav_roi_v1'
            # A just-finished frame can save an entire detector period. Do not
            # reuse old observations, change capture time or serve duplicates.
            qualified = selected and self.packet[3].get("locked", {}).get("flight_qualified", False)
            publication_limit = .040 if qualified else .025
            fresh_metadata = (metadata_only and 0 <= requested_at-self.packet[1] <= publication_limit
                              and 0 <= requested_at-self.packet[4] <= .150)
            # For paired preview only, avoid waiting a full detector cycle
            # when a qualified result was just published. Preserve its age.
            fresh_pair = (not metadata_only and qualified
                          and 0 <= requested_at-self.packet[1] <= .020
                          and 0 <= requested_at-self.packet[4] <= .115)
            return not selected or self.packet[1]>=requested_at or fresh_metadata or fresh_pair

        with self.condition:
            self.viewer = monotonic()
            self.condition.notify_all()
            if not self.condition.wait_for(ready, timeout=0.8):
                return None
            _, published, jpeg, original, captured = self.packet
            epoch = self.preview_epoch

        # Bind pixels and metadata to the same publication. Compression must
        # never hold the condition needed by the detector or metadata readers.
        data = dict(original)
        if not metadata_only and callable(jpeg):
            started = monotonic()
            jpeg, size, quality = jpeg()
            with self.condition:
                if epoch != self.preview_epoch:
                    return None
            data.update(jpeg_bytes=len(jpeg), jpeg_size=size, jpeg_quality=quality,
                        jpeg_encode_ms=round((monotonic()-started)*1000, 2))
        now = monotonic()
        data.update(source_age_ms=round((now-captured)*1000, 2),
                    publication_age_ms=round((now-published)*1000, 2),
                    fresh_result_requested=original.get("control_profile")=="uav_roi_v1",
                    board_wait_ms=round((now-requested_at)*1000, 2))
        header = json.dumps(data, separators=(",", ":"), allow_nan=False).encode()
        if metadata_only:
            return header
        return struct.pack(">I", len(header)) + header + jpeg

    def wait_for_viewer(self):
        with self.condition:
            self.condition.wait_for(self.viewer_active)

    def viewer_active(self):
        with self.condition:
            return self.viewer is not None and monotonic() - self.viewer <= 4

    def command(self, action, seq=None, item=None):
        with self.condition:
            if action == "clear":
                self.preview_epoch += 1
                self.pending = (action, None, None)
                self.log("clear_request")
                return True
            if item < 0:
                # Negative IDs are explicit human confirmations of an amber proposal,
                # sent only after the app displays the paired image crop in a dialog.
                index=-1-item
                for number,stamp,image,proposals in reversed([*self.proposal_history,*self.review_pins]):
                    if number != seq:
                        continue
                    age=monotonic()-stamp
                    if 0<=age<=8. and 0<=index<len(proposals) and proposals[index][0]=="uav":
                        self.preview_epoch += 1
                        self.pending=(action,image,proposals[index])
                        self.log("manual_uav_confirmation",seq=seq,proposal=index,
                                 reference_published_age_ms=round(age*1000,2))
                        return True
                    break
                self.log("stale_selection",seq=seq,item=item,reason="manual_reference_expired_or_missing")
                return False
            for number, stamp, image, objects in reversed(self.history):
                if number != seq:
                    continue
                age = monotonic() - stamp
                if 0 <= age <= SELECTION_REFERENCE_MAX_AGE_S and 0 <= item < len(objects):
                    # This image is an appearance reference for a manual selection.
                    # Movement still requires a freshly verified tracking result.
                    self.preview_epoch += 1
                    self.pending = (action, image, objects[item])
                    self.log("selection_request", seq=seq, item=item, kind=objects[item][0],
                             reference_published_age_ms=round(age * 1000, 2))
                    return True
                self.log("stale_selection", seq=seq, item=item,
                         reason="reference_expired" if not 0 <= age <= SELECTION_REFERENCE_MAX_AGE_S else "invalid_item",
                         reference_published_age_ms=round(age * 1000, 2))
                return False
            self.log("stale_selection", seq=seq, item=item, reason="reference_not_in_history")
            return False

    def consume(self):
        with self.condition:
            pending = self.pending
            self.pending = None
        return pending

    def reset(self):
        with self.condition:
            self.preview_epoch += 1
            self.packet = None
            self.pending = None
            self.history.clear()
            self.proposal_history.clear()
            self.review_history.clear()
            self.review_pins.clear()
            self.review_trail.reset()


class Handler(BaseHTTPRequestHandler):
    def setup(self):
        self.request.settimeout(3)
        super().setup()

    def log_message(self, *_):
        pass

    def reply(self, status, data=b"", content_type="application/octet-stream"):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        if data:
            self.wfile.write(data)

    def authenticated(self):
        value = self.headers.get("Authorization", "").encode()
        if hmac.compare_digest(value, self.server.authorization):
            return True
        self.reply(401)
        return False

    def do_GET(self):
        if not self.authenticated():
            return
        url = urlsplit(self.path)
        if url.path not in ("/frame", "/metadata"):
            self.reply(404)
            return
        try:
            after = int(parse_qs(url.query).get("after", ["-1"])[0])
        except ValueError:
            self.reply(400)
            return
        data = self.server.session.get(after, metadata_only=url.path == "/metadata")
        self.reply(200, data) if data else self.reply(204)

    def do_POST(self):
        if not self.authenticated():
            return
        if self.path not in ("/clear", "/select"):
            self.reply(404)
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 2048:
                raise ValueError
            data = json.loads(self.rfile.read(length))
            if not isinstance(data, dict):
                raise ValueError
            if self.path == "/clear":
                ok = self.server.session.command("clear")
            else:
                seq, item = data["seq"], data["id"]
                if type(seq) is not int or type(item) is not int:
                    raise ValueError
                ok = self.server.session.command("select", seq, item)
        except (ValueError, TypeError, KeyError):
            self.reply(400)
            return
        self.reply(200 if ok else 409)


class LatestInput:
    def __init__(self, options, process=None, *, cache_decoded=False):
        self.options = options
        self.process = process
        self.condition = Condition()
        self.latest = None
        # Optional offline observer. Live pipe frames are backed by immutable bytes.
        self._decoded = deque(maxlen=5) if cache_decoded else None
        self.closed = False
        self.failure = None
        Thread(target=self.read, daemon=True).start()

    def read(self):
        index = 0
        try:
            if self.process is not None:
                self.read_live()
                return
            while True:
                cap = cv2.VideoCapture(self.options.input)
                try:
                    if not cap.isOpened():
                        raise RuntimeError("Could not open input video source")
                    fps = cap.get(cv2.CAP_PROP_FPS)
                    interval = 1 / fps if self.options.replay and fps > 1 else 0
                    deadline = monotonic()
                    start = index
                    while True:
                        ok, frame = cap.read()
                        if not ok:
                            break
                        with self.condition:
                            self.latest = (index, start, frame, monotonic())
                            self.condition.notify()
                        index += 1
                        if interval:
                            deadline += interval
                            sleep(max(0, deadline - monotonic()))
                    if index == start:
                        raise RuntimeError("Video input ended without frames")
                finally:
                    cap.release()
                if not self.options.loop:
                    break
        except Exception as error:
            self.failure = error
        finally:
            with self.condition:
                self.closed = True
                self.condition.notify_all()

    def decoded_snapshot(self, index):
        """Return the exact five-frame window or nothing. Never wait for a newer frame."""
        with self.condition:
            if not self._decoded or len(self._decoded) != 5 or self._decoded[-1][0] != index:
                return ()
            return tuple((i, frame.view(), ts) for i, frame, ts in self._decoded)

    def read_live(self):
        width, height = 1280, 960
        frame_bytes = width * height * 3
        index = 0
        with self.process.stdout as stream:
            while True:
                payload = stream.read(frame_bytes)
                if len(payload) != frame_bytes:
                    break
                frame = np.frombuffer(payload, np.uint8).reshape(height, width, 3)
                with self.condition:
                    self.latest = (index, 0, frame, monotonic())
                    if self._decoded is not None:
                        self._decoded.append((index, frame, self.latest[3]))
                        self.condition.notify_all()
                    else:
                        self.condition.notify()
                index += 1

    def get(self, after, active):
        wait_started = monotonic()
        with self.condition:
            while not self.closed and not (self.latest and self.latest[0] > after):
                if not active():
                    return None
                if self.process is not None and monotonic() - wait_started >= 12:
                    raise TimeoutError("No decoded live frame for 12 seconds")
                self.condition.wait(timeout=0.5)
            if not active():
                return None
            if self.latest and self.latest[0] > after:
                return self.latest
            if self.failure:
                raise self.failure
            return None


def create_pipeline(options):
    models = Detectors(options)
    if options.uav_model:
        from deployment.rc_plus2.board.letrack_runtime import ExportedLETrack
        runtime = ExportedLETrack(options.track_cold, options.track_warm, use_cuda=options.onnx_cuda)
        if options.onnx_cuda:
            models.detect(np.zeros((960, 1280, 3), np.uint8))
            runtime.warmup()
            if models.guard is not None:
                for head in [*models.guard.heads,*([models.guard.verifier] if models.guard.verifier else [])]:
                    head.predict_batch([np.zeros((640,640,3),np.uint8)])
    else:
        from scripts.model_adapter import create_tracker
        runtime = create_tracker("LETrack")
    return models, runtime


def run(options, session):
    try:
        models, runtime = create_pipeline(options)
    except Exception as error:
        if not options.onnx_cuda:
            raise
        session.log("cuda_fallback", error=type(error).__name__, detail=str(error))
        options.onnx_cuda = False
        models, runtime = create_pipeline(options)
    if options.onnx_cuda:
        session.log("cuda_ready")
    trace_dir = os.environ.get("UDTA_FOLLOW_TRACE_DIR")
    tracker = Tracking(runtime, .75, FollowTrace(trace_dir) if trace_dir else None)
    if not options.live_command:
        return process_frames(options, session, models, tracker, LatestInput(options),
                              lambda: True, 0)
    base = 0
    while True:
        session.wait_for_viewer()
        session.log("camera_open")
        command = [str(options.live_command)]
        capture = None
        root = os.environ.get("UDTA_A20_CAPTURE_DIR")
        if root:
            if Path(options.live_command).name != "live_mop_source.sh":
                raise ValueError("A20 capture requires live_mop_source.sh")
            from deployment.rc_plus2.board.plan_a_capture import BoardCapture
            try:
                capture = BoardCapture(root, session.session_id, base)
            except (OSError, ValueError) as exc:
                session.log("a20_failed", error=str(exc))
            else:
                command.append("--capture-stdin")
                session.log("a20_open", directory=capture.path.name, base=base)
        with subprocess.Popen(command, stdin=subprocess.PIPE if capture else None, stdout=subprocess.PIPE,
                              start_new_session=True) as camera:
            try:
                if capture:
                    capture.feed(Path(options.live_command).resolve().with_name("camera-mop.sock"), camera.stdin)
                base = process_frames(options, session, models, tracker,
                                      LatestInput(options, camera), session.viewer_active, base, capture)
            except TimeoutError as error:
                session.log("camera_timeout", detail=str(error))
            finally:
                if capture:
                    capture.stopping.set()
                if camera.poll() is None:
                    camera.terminate()
                    try:
                        camera.wait(timeout=8)
                    except subprocess.TimeoutExpired:
                        os.killpg(camera.pid, signal.SIGKILL)
                        camera.wait()
                if capture:
                    session.log("a20_close", directory=capture.path.name, error=capture.close())
                session.reset()
                tracker.suspend()
                session.log("camera_close", viewer_active=session.viewer_active(),
                            camera_exit=camera.returncode)
        sleep(1.0)


def encode_preview(image, width, quality, uav_selected):
    # Keep the JPEG and detections on the same frame. Original pixels remain
    # available to the detector, tracker and on-demand human review.
    if uav_selected:
        width = min(width, 480)
        quality = min(quality, 62)
    source_height, source_width = image.shape[:2]
    ratio = min(1.0, width / source_width)
    preview = cv2.resize(image, (round(source_width * ratio), round(source_height * ratio)),
                         interpolation=cv2.INTER_AREA) if ratio < 1 else image
    params = [cv2.IMWRITE_JPEG_QUALITY, quality]
    if uav_selected:
        params.extend([cv2.IMWRITE_JPEG_OPTIMIZE, 1])
    ok, encoded = cv2.imencode(".jpg", preview, params)
    if not ok:
        raise RuntimeError("JPEG encoding failed")
    return encoded.tobytes(), [preview.shape[1], preview.shape[0]], quality


def process_frames(options, session, models, tracker, source, active, base, capture=None):
    index = -1
    epoch = None
    processed = 0
    uav_search = UavSearch()
    acquisition = UavAcquisition(getattr(options,"uav_acquire_score",.05),
                                 getattr(options,"uav_acquire_frames",1))
    last_recovery_audit = float("-inf")
    last_uav_sweep = float("-inf")
    while True:
        previous_index = index
        frame_packet = source.get(index, active)
        if frame_packet is None:
            return base + max(0, index + 1)
        index, start, image, captured_at = frame_packet
        if options.live_command:
            image, content_box = clear_preview_padding(image)
            if capture is not None:
                capture.consumed(index, image, content_box, captured_at)
                if capture.error:
                    session.log("a20_failed", directory=capture.path.name, error=capture.error)
                    capture = None
        else:
            content_box = [0, 0, image.shape[1], image.shape[0]]
        if epoch != start:
            session.reset()
            tracker.suspend()
            epoch = start
            processed = 0
            uav_search = UavSearch()
            acquisition = UavAcquisition(getattr(options,"uav_acquire_score",.05),
                                         getattr(options,"uav_acquire_frames",1))
            last_uav_sweep = float("-inf")
        now = monotonic()
        command = session.consume()
        if command:
            last_uav_sweep = float("-inf")
            action, seed, item = command
            if action == "clear":
                tracker.clear()
            else:
                kind, box, _ = item
                tracker.start(seed, kind, box, monotonic(), selection_qualified=kind == "uav")
            session.log("selection_applied", action=action, seq=base + index, state=tracker.state,
                        track_id=tracker.target.track_id if tracker.target else None,
                        kind=tracker.target.kind if tracker.target else None,
                        flight_qualified=tracker.target.selection_qualified if tracker.target else False)
        uav_locked = tracker.target is not None and tracker.target.kind == "uav" and tracker.state == "tracking"
        person_selected = tracker.target is not None and tracker.target.kind == "person"
        person_only = person_selected and processed % getattr(options, "locked_aux_interval", 1) != 0
        guard = models.guard if getattr(options, "uav_guard", None) else None
        uav_selected = tracker.target is not None and tracker.target.kind == "uav"
        proposals = []
        control_profile = None
        diagnostics = {"source_skipped_frames": max(0, index - previous_index - 1)}
        detection_at = monotonic()
        if guard is not None:
            # Keep person association on the existing detector and cadence.
            # A selected UAV only associates with UAV detections. COCO inference
            # does not contribute to its identity checks; discovery/person paths
            # retain their existing detector and cadence.
            people = [] if uav_selected else models.detect(image, "person")
            person_done = monotonic()
            if person_selected:
                boxes, guard_trace = [], {}
            elif uav_selected:
                lost_for=detection_at-tracker.target.confirmed
                if (tracker.state == "unconfirmed" and lost_for > max(.55, tracker.verify_timeout)
                        and detection_at-last_uav_sweep >= .9):
                    last_uav_sweep=detection_at
                    boxes, guard_trace = guard.detect(image, content_box)
                    control_profile = "uav_recovery_sweep_v1"
                else:
                    seed = tracker.target.recovery_box if tracker.target.recovery_box is not None else tracker.target.box
                    boxes, guard_trace = guard.detect_selected(image, content_box, seed)
                    control_profile = "uav_roi_v1"
            else:
                boxes, guard_trace = guard.detect(image, content_box)
            proposals = models.boxes([box + [0] for box in boxes], image, "uav")
            if uav_selected or person_selected:
                qualified=proposals
            else:
                verified,verification=guard.verify_candidates(image,content_box,boxes)
                qualified=acquisition.update(models.boxes([b+[0] for b in verified],image,"uav"),people,monotonic())
                diagnostics["public_verification"]=verification
            objects = people + qualified
            diagnostics.update(guard_trace, uav_xyxy_score=boxes, guard_skipped_for_person=person_selected,
                               person_ms=round((person_done-detection_at)*1000, 2),
                               uav_ms=round((monotonic()-person_done)*1000, 2))
            diagnostics.update(acquisition_score=acquisition.threshold, acquisition_frames=acquisition.confirmations,
                               raw_uav_count=len(proposals), qualified_uav_count=len(qualified))
            scope = "coco+guard_roi" if uav_selected else "coco+guard" if not person_selected else "coco"
            profile = "r3_guard_border"
        else:
            full = models.detect(image, "person" if person_only else None)
            zoom_search = (not uav_locked and processed % UAV_SCAN_INTERVAL == 2
                           and (not person_selected or any(kind == "uav" for kind, _, _ in full)))
            roi = uav_search_roi(content_box, processed // UAV_SCAN_INTERVAL) if zoom_search else None
            crop = models.detect(image, "uav", roi) if roi is not None else ()
            objects = uav_search.candidates(full, monotonic(), crop, roi, tracker.target.box if uav_locked else None)
            diagnostics.update(scan_roi=roi, uav_full=[box for box in full if box[0] == "uav"], uav_crop=crop)
            scope, profile = "all+tiled_uav" if zoom_search else ("coco" if person_only else "all"), "legacy"
        processed += 1
        previous_state = tracker.state
        association_at = monotonic()
        locked = tracker.update(image, objects, association_at,
                                edge_confirmation=diagnostics.get("mode")=="edge_confirmation")
        if (uav_selected and not proposals and locked is None and
                tracker.association_reason=="no_detection" and tracker.prediction is not None
                and 0 < association_at-tracker.target.confirmed <= .45
                and diagnostics.get("mode")=="partial_review"):
            a,b,c,d,score=diagnostics["partial_hint"]
            visible=[a,b,c-a,d-b]
            if overlap(visible,tracker.prediction)>=.5:
                diagnostics["partial_visual_box"]=normalized(visible,image)
        diagnostics.update(detection_ms=round((association_at-detection_at)*1000, 2),
                           association_ms=round((monotonic()-association_at)*1000, 2))
        if tracker.recovery_diagnostics is not None and now - last_recovery_audit >= 1.:
            session.log("recovery_diagnostics", seq=base + index, track_id=tracker.target.track_id,
                        details=tracker.recovery_diagnostics)
            last_recovery_audit = now
        if tracker.trace:
            tracker.trace.record(image, objects, tracker.target, association_at, tracker.state,
                                 tracker.association_reason, tracker.recovery_diagnostics,
                                 prediction=tracker.prediction)
        if guard is not None and uav_selected:
            # All raw ROI candidates are retained above. The user sees the verified
            # selected UAV, instead of being invited to switch to a nearby proposal.
            objects = [o for o in objects if o[0] != "uav"]
            if locked is not None:
                objects.append((locked[0],locked[1],tracker.target.detector_score))
        compute_ms = (monotonic() - now) * 1000
        if tracker.state != previous_state or tracker.association_reason == "fast_uav_verified":
            session.log("association_transition", seq=base + index, previous=previous_state,
                        state=tracker.state, reason=tracker.association_reason)
        jpeg_at = monotonic()
        # Only compress the transport copy of a large confirmed target.
        quality=options.preview_quality
        if (uav_selected and locked and locked[0]=="uav" and min(locked[1][2:])>=96
                and tracker.target.selection_qualified and not tracker.target.review_required):
            quality=min(quality,54)
        if getattr(options, "on_demand_jpeg", False):
            # The same full-resolution frame is already retained in review_history.
            encoded = partial(encode_preview, image, options.preview_width, quality, uav_selected)
            diagnostics["jpeg_deferred"] = True
        else:
            encoded, jpeg_size, jpeg_quality = encode_preview(image, options.preview_width,
                                                              quality, uav_selected)
            diagnostics["jpeg_ms"] = round((monotonic()-jpeg_at)*1000, 2)
            diagnostics["jpeg_size"] = jpeg_size
            diagnostics["jpeg_quality"] = jpeg_quality
        session.publish(base + index, image, encoded, objects, tracker, locked, compute_ms,
                        content_box, captured_at,
                        detector_scope=scope, detector_profile=profile, diagnostics=diagnostics,
                        proposals=proposals, control_profile=control_profile)
        sleep(max(0, 1 / options.max_fps - (monotonic() - now)))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--input", help="Video path")
    source.add_argument("--live-command", type=Path, help="Executable that outputs raw 1280x960 BGR frames")
    parser.add_argument("--on-demand-jpeg", action="store_true",
                        help="Publish metadata immediately and encode paired previews on request")
    parser.add_argument("--replay", action="store_true", help="Pace local samples by the source FPS")
    parser.add_argument("--loop", action="store_true", help="Loop a replay and clear its selection on restart")
    parser.add_argument("--uav-weights", type=Path)
    parser.add_argument("--person-weights", type=Path)
    parser.add_argument("--uav-model", type=Path)
    parser.add_argument("--uav-guard", type=Path, help="Verified R3 dual-head manifest")
    parser.add_argument("--uav-acquire-score", type=float, default=.05,
                        help="Confidence for qualifying a new selectable UAV; raw proposals remain logged")
    parser.add_argument("--uav-acquire-frames", type=int, default=1,
                        help="Consecutive high-confidence frames for a new selectable UAV")
    parser.add_argument("--person-model", type=Path)
    parser.add_argument("--track-cold", type=Path)
    parser.add_argument("--track-warm", type=Path)
    parser.add_argument("--onnx-cuda", action="store_true", help="Use CUDA for all four ONNX models")
    parser.add_argument("--device", default="0")
    parser.add_argument("--bind", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--preview-width", type=int, default=960)
    parser.add_argument("--preview-quality", type=int, default=77)
    parser.add_argument("--max-fps", type=float, default=8)
    parser.add_argument("--locked-aux-interval", type=int, default=1,
                        help="Run UAV detection every N processed frames while a person is selected")
    parser.add_argument("--log", type=Path, required=True)
    args = parser.parse_args()
    exported = [args.uav_model, args.person_model, args.track_cold, args.track_warm]
    weights = [args.uav_weights, args.person_weights]
    if any(exported):
        if not all(exported) or any(weights) or len({model.suffix for model in exported}) != 1:
            parser.error("Specify four .engine or four .onnx models of the same type")
        if exported[0].suffix not in (".engine", ".onnx"):
            parser.error("Expected .engine or .onnx model files")
    elif not all(weights):
        parser.error("Specify both PyTorch weights")
    if args.onnx_cuda and (not args.uav_model or args.uav_model.suffix != ".onnx"):
        parser.error("--onnx-cuda requires a full ONNX model set")
    if (args.max_fps <= 0 or args.locked_aux_interval < 1 or not 256 <= args.preview_width <= 1920
            or not 35 <= args.preview_quality <= 95 or (args.loop and not args.replay)
            or (args.live_command and args.replay)):
        parser.error("Invalid preview settings")
    token = os.environ.get("UDTA_FIELD_CODE", "")
    if len(token) < 8 or not token.isascii():
        parser.error("UDTA_FIELD_CODE must contain at least eight ASCII characters")
    cv2.setNumThreads(2)
    args.log.parent.mkdir(parents=True, exist_ok=True)
    with args.log.open("x", encoding="utf-8") as audit, ThreadingHTTPServer((args.bind, args.port), Handler) as http:
        session = Session(audit, "live" if args.live_command else "replay")
        http.session = session
        http.authorization = ("Bearer " + token).encode()
        worker = Thread(target=http.serve_forever, daemon=True)
        worker.start()
        session.log("service_open", source=Path(args.input or args.live_command).name, replay=args.replay,
                    uav_model=(args.uav_weights or args.uav_model).name,
                    person_model=(args.person_weights or args.person_model).name,
                    uav_guard=str(args.uav_guard) if args.uav_guard else None,
                    max_fps=args.max_fps, detector_labels=["uav", *COCO_LABELS],
                    deployment_revision="0.24.2-board5", protocol=3,
                    source_sha256={p.name:hashlib.sha256(p.read_bytes()).hexdigest()
                                   for p in (Path(__file__),Path(__file__).with_name("guarded_uav.py"))},
                    guard_manifest=json.loads(args.uav_guard.read_text()) if args.uav_guard else None,
                    guard_manifest_sha256=hashlib.sha256(args.uav_guard.read_bytes()).hexdigest() if args.uav_guard else None)
        def stop(_signal, _frame):
            raise KeyboardInterrupt

        signal.signal(signal.SIGTERM, stop)
        try:
            run(args, session)
        except KeyboardInterrupt:
            pass
        except Exception as error:
            session.log("service_error", error=type(error).__name__, detail=str(error))
            raise
        finally:
            http.shutdown()
            worker.join()
            session.log("service_closed")


if __name__ == "__main__":
    main()
