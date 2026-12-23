"""Detection-association-SOT closed-loop experiment on the geometric RGB simulator.

The detector is a calibrated statistical replay of measurements obtained on the
DUT Anti-UAV RGB test split.  The SOT networks themselves process every rendered
RGB frame.  Hidden source labels are used only to score association, never by the
selector or controller.
"""
import argparse
import csv
import json
import math
import platform
import time
from pathlib import Path

import cv2
import numpy as np

from simulate import DT, FOCAL, H, ROOT, W, iou, leader, normcap, project, render
from pair_motion import DEFAULT_SPEEDS, PHASES, SPEED_LIMITS, motion


DETECTOR_PROFILES = {
    # Updated from the reproducible DUT test evaluation in this workspace.
    "yolo11n": {"recall": .812, "precision": .924, "latency_ms": 1.4},
    "yolo26n_p2": {"recall": .839, "precision": .934, "latency_ms": 2.3},
    "rfdetr_nano": {"recall": .9176, "precision": .9559, "latency_ms": 13.26},
}


def cosine(a, b):
    return float(np.dot(a, b) / max(1e-9, np.linalg.norm(a) * np.linalg.norm(b)))


def jitter_box(box, rng, severe=False):
    b = np.asarray(box, dtype=float).copy()
    sigma = .10 if severe else .055
    b[:2] += rng.normal(0, sigma, 2) * b[2:]
    b[2:] *= np.exp(rng.normal(0, sigma * .6, 2))
    return b.tolist()


def detector_replay(gt, visible, distractor, rng, profile, scenario, t, embeddings):
    """Generate detector candidates; `source` is retained only for evaluation."""
    candidates = []
    recall = profile["recall"]
    if scenario == "occlusion" and 4.8 <= t < 6.8:
        recall *= .08
    if visible and gt is not None and rng.random() < recall:
        candidates.append({"bbox": jitter_box(gt, rng), "score": float(rng.uniform(.72, .97)),
                           "feature": embeddings["leader"] + rng.normal(0, .12, 16), "source": "leader"})
    if distractor is not None and rng.random() < .91:
        candidates.append({"bbox": jitter_box(distractor, rng, True), "score": float(rng.uniform(.62, .94)),
                           "feature": embeddings["distractor"] + rng.normal(0, .14, 16), "source": "distractor"})
    # Precision-calibrated false alarms are intentionally sparse but non-zero.
    fp_rate = max(.01, (1.0 - profile["precision"]) * 1.6)
    if rng.random() < fp_rate:
        w = float(rng.uniform(9, 28)); h = w * float(rng.uniform(.32, .55))
        candidates.append({"bbox": [float(rng.uniform(0, W-w)), float(rng.uniform(20, H-h-30)), w, h],
                           "score": float(rng.uniform(.28, .72)),
                           "feature": rng.normal(0, 1, 16), "source": "false_alarm"})
    return candidates


def associate(candidates, prior_uv, last_box, prototype):
    """Multi-cue leader binding: state projection + motion/scale + appearance."""
    if not candidates:
        return None
    best, best_score = None, -1e9
    for c in candidates:
        b = np.asarray(c["bbox"], float)
        center = b[:2] + b[2:] / 2
        geo = math.exp(-float(np.linalg.norm(center-prior_uv)) / 95.) if prior_uv is not None else .45
        scale = 1.
        motion = .5
        if last_box is not None:
            lb = np.asarray(last_box, float)
            lc = lb[:2] + lb[2:] / 2
            motion = math.exp(-float(np.linalg.norm(center-lc)) / 80.)
            scale = math.exp(-abs(math.log(max(1e-6, np.prod(b[2:]) / max(1e-6, np.prod(lb[2:]))))))
        appearance = .5 if prototype is None else (cosine(c["feature"], prototype)+1.)/2
        score = .38*geo + .22*motion + .28*appearance + .07*scale + .05*c["score"]
        if score > best_score:
            best, best_score = c, score
    return best if best_score >= .47 else None


def visual_quality(frame, box):
    """Observable crop texture check; no truth or visibility flag is used."""
    x, y, w, h = map(int, box)
    pad = 5
    x0, y0 = max(0, x-pad), max(0, y-pad)
    x1, y1 = min(W, x+w+pad), min(H, y+h+pad)
    if x1 <= x0 or y1 <= y0:
        return 0.
    crop = cv2.cvtColor(frame[y0:y1, x0:x1], cv2.COLOR_BGR2GRAY)
    return float(crop.std())


def run(args):
    import torch
    from model_adapter import create_tracker

    rng = np.random.default_rng(args.seed)
    torch.manual_seed(args.seed)
    cv2.setNumThreads(1)
    profile = DETECTOR_PROFILES[args.detector]
    n = args.followers
    pair = args.scenario in PHASES
    if n < 1 or (pair and n != 1):
        raise ValueError("单机机动场景要求 --followers 1")
    speed = args.leader_speed
    if speed is not None:
        if not pair:
            raise ValueError("自定义领航速度只适用于单机工况")
        low, high = SPEED_LIMITS[args.scenario]
        if not low <= speed <= high:
            raise ValueError(f"领航速度必须为 {low}–{high} m/s")
    if pair and speed is None:
        speed = DEFAULT_SPEEDS[args.scenario]
    def sample(t):
        values = motion(t, args.scenario, speed) if pair else leader(t, args.scenario)
        return tuple(np.asarray(value, dtype=float) for value in values)
    def heading(velocity):
        yaw = math.atan2(velocity[1], velocity[0])
        c, s = math.cos(yaw), math.sin(yaw)
        return np.array([[c, s, 0], [-s, c, 0], [0, 0, 1]])
    target, vel = sample(0)
    detector_rng = np.random.default_rng(args.seed + 1000) if pair else rng
    offsets = np.array([[-args.distance, (j-(n-1)/2)*8., 0.] for j in range(n)])
    positions = target + offsets
    velocities = np.tile(vel, (n, 1))
    estimates = np.tile(target, (n, 1)); v_est = np.tile(vel, (n, 1))
    trackers = [create_tracker(args.model) for _ in range(n)]
    states = ["SEARCH"] * n; bad = [0] * n; coast = [0] * n
    last_boxes = [None] * n; prototypes = [None] * n
    emb_rng = np.random.default_rng(20261120)
    embeddings = {"leader": emb_rng.normal(0, 1, 16), "distractor": emb_rng.normal(0, 1, 16)}
    out = ROOT / "results" / "full_chain" / args.run_id
    out.mkdir(parents=True, exist_ok=True)
    rows = []; bias = rng.normal(0, .8, (n, 3))

    for step in range(int(args.seconds/DT)):
        t = step * DT; target, vel = sample(t)
        accelerations = np.zeros_like(velocities)
        for j in range(n):
            estimates[j] += v_est[j] * DT
            if rng.random() > .05:
                past, pv = sample(max(0, t-.2))
                measurement = past + pv*min(t, .2) + bias[j] + rng.normal(0, .35, 3)
                estimates[j] = .55*estimates[j] + .45*measurement
                v_est[j] = .7*v_est[j] + .3*(pv+rng.normal(0, .05, 3))
            rotation = heading(velocities[j]) if pair else np.eye(3)
            frame, gt, visible, other = render(target, positions[j], t, args.scenario, args.seed, rotation if pair else None)
            prior_relative = rotation @ (estimates[j]-positions[j])
            prior = project(prior_relative)
            pred = None; accepted = False; det_called = False; assoc_correct = None
            reacquired = False; latency = 0.; chosen_source = ""

            if states[j] in ("SEARCH", "REACQUIRE"):
                det_called = True
                candidates = detector_replay(gt, visible, other, detector_rng, profile, args.scenario, t, embeddings)
                selected = associate(candidates, prior, last_boxes[j], prototypes[j])
                latency += profile["latency_ms"]
                if selected is not None:
                    pred = selected["bbox"]; chosen_source = selected["source"]
                    assoc_correct = int(chosen_source == "leader")
                    trackers[j].initialize(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB), {"init_bbox": list(pred)})
                    if prototypes[j] is None:
                        prototypes[j] = np.asarray(selected["feature"], float)
                    else:
                        prototypes[j] = .8*prototypes[j] + .2*np.asarray(selected["feature"], float)
                    reacquired = states[j] == "REACQUIRE"
                    states[j] = "TRACK"; bad[j] = 0; coast[j] = 0; last_boxes[j] = pred
            elif states[j] == "TRACK":
                torch.cuda.synchronize(); start = time.perf_counter()
                pred = trackers[j].track(cv2.cvtColor(frame, cv2.COLOR_BGR2RGB))["target_bbox"]
                torch.cuda.synchronize(); latency = (time.perf_counter()-start)*1000
                valid = np.all(np.isfinite(pred)) and min(pred[2:]) > 1
                residual = 1e9
                if valid and prior is not None:
                    center = np.asarray(pred[:2]) + np.asarray(pred[2:])/2
                    residual = float(np.linalg.norm(center-prior))
                # Uniform sky during occlusion has near-zero texture; the rendered
                # UAV crop is high contrast. This is an image-derived monitor.
                accepted = bool(valid and residual < 80 and visual_quality(frame, pred) > 6.)
                bad[j] = 0 if accepted else bad[j] + 1
                if accepted:
                    last_boxes[j] = pred
                if bad[j] >= 3:
                    states[j] = "COAST"; coast[j] = 0
            else:  # COAST
                coast[j] += 1
                pred = last_boxes[j]
                if coast[j] >= 4:
                    states[j] = "REACQUIRE"

            if pred is not None and prior is not None:
                uv = np.asarray(pred[:2]) + np.asarray(pred[2:])/2
                if np.linalg.norm(uv-prior) < 80 and visual_quality(frame, pred) > 6.:
                    depth = max(2., prior_relative[0])
                    lateral = np.array([0., (uv[0]-W/2)*depth/FOCAL, -(uv[1]-H/2)*depth/FOCAL])
                    estimates[j] += .65 * (rotation.T @ np.r_[0., lateral[1:]-prior_relative[1:]])
                    accepted = True
            desired = estimates[j] + (heading(v_est[j]).T @ offsets[j] if pair else offsets[j])
            command = normcap(v_est[j] + .9*(desired-positions[j]), 16. if pair else 8.)
            accelerations[j] = normcap((command-velocities[j])/.45, 4. if pair else 3.)
            truth_slot = target + (heading(vel).T @ offsets[j] if pair else offsets[j])
            err = float(np.linalg.norm(positions[j]-truth_slot))
            switch = int(pred is not None and other is not None and iou(pred, other) > .3 and iou(pred, other) > iou(pred, gt))
            rows.append(dict(t=t, follower=j, state=states[j], visible=int(visible), iou=iou(pred,gt) if visible else None,
                error_m=err, latency_ms=latency, accepted=int(accepted), detector_called=int(det_called),
                association_correct=assoc_correct, chosen_source=chosen_source, reacquired=int(reacquired), target_switch=switch,
                clearance_m=float(min([np.linalg.norm(positions[j]-target)] + [np.linalg.norm(positions[j]-positions[k]) for k in range(n) if k != j])),
                x=float(positions[j,0]), y=float(positions[j,1]), z=float(positions[j,2]),
                leader_x=float(target[0]), leader_y=float(target[1]), leader_z=float(target[2]),
                leader_speed_mps=float(np.linalg.norm(vel)), follower_speed_mps=float(np.linalg.norm(velocities[j])),
                slot_x=float(truth_slot[0]), slot_y=float(truth_slot[1]), slot_z=float(truth_slot[2])))
        velocities += accelerations*DT; positions += velocities*DT

    with (out/"frames.csv").open("w") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0])); w.writeheader(); w.writerows(rows)
    warm = [r for r in rows if r["t"] >= 2]; vis = [r for r in warm if r["visible"] and r["iou"] is not None]
    assoc = [r for r in warm if r["association_correct"] is not None]
    compliant = float(np.mean([r["error_m"] <= 3 for r in warm]))
    clearance = min(r["clearance_m"] for r in warm)
    iou50_rate = float(np.mean([r["iou"] >= .5 for r in vis])) if vis else 0.
    switch_ratio = float(np.mean([r["target_switch"] for r in warm]))
    formation_success = bool(compliant >= .95 and clearance >= 4)
    # A formation can remain geometrically stable from shared telemetry even
    # while vision follows the wrong aircraft.  Full-chain success therefore
    # requires both formation safety and trustworthy leader vision.
    visual_success = bool(iou50_rate >= .80 and switch_ratio <= .05)
    max_gap = 0.
    for j in range(n):
        gap = 0.
        for r in warm:
            if r["follower"] != j:
                continue
            gap = gap + DT if r["state"] != "TRACK" else 0.
            max_gap = max(max_gap, gap)
    positive_latency = [r["latency_ms"] for r in warm if r["latency_ms"] > 0]
    summary = dict(model=args.model, detector=args.detector, association="multi_cue_fusion", scenario=args.scenario,
        seed=args.seed, followers=n, seconds=args.seconds, run_id=args.run_id, leader_speed_setting_mps=speed,
        visible_iou_mean=float(np.mean([r["iou"] for r in vis])) if vis else None,
        visible_success_iou50=iou50_rate if vis else None,
        association_accuracy=float(np.mean([r["association_correct"] for r in assoc])) if assoc else None,
        detector_calls=sum(r["detector_called"] for r in warm), reacquisitions=sum(r["reacquired"] for r in warm),
        identity_switch_frames=sum(r["target_switch"] for r in warm),
        formation_rmse_m=float(np.sqrt(np.mean([r["error_m"]**2 for r in warm]))),
        formation_p95_m=float(np.percentile([r["error_m"] for r in warm], 95)), within3m_ratio=compliant,
        clearance_min_m=clearance, formation_success=formation_success,
        visual_success=visual_success, follow_success=bool(formation_success and visual_success),
        latency_median_ms=float(np.median([r["latency_ms"] for r in warm])),
        latency_p95_ms=float(np.percentile([r["latency_ms"] for r in warm], 95)),
        single_stream_fps=1000/float(np.mean(positive_latency)) if positive_latency else None,
        unavailable_max_s=max_gap, over100ms_ratio=float(np.mean(np.asarray(positive_latency) > 100)) if positive_latency else None,
        switch_frame_ratio=switch_ratio,
        device=torch.cuda.get_device_name() if torch.cuda.is_available() else "CPU", torch=torch.__version__,
        python=platform.python_version(), evidence="DUT-calibrated detector replay + actual SOT RGB inference + point-mass control; NOT DJI/PX4 SITL")
    (out/"summary.json").write_text(json.dumps(summary, indent=2))
    print(json.dumps(summary), flush=True)


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--model", choices=["LETrack", "SGLATrack", "AVTrack"], required=True)
    p.add_argument("--detector", choices=list(DETECTOR_PROFILES), default="yolo11n")
    p.add_argument("--scenario", choices=["turn", "occlusion", "distractor", *PHASES], required=True)
    p.add_argument("--seed", type=int, default=0); p.add_argument("--followers", type=int, default=3)
    p.add_argument("--distance", type=float, default=20); p.add_argument("--seconds", type=float, default=15)
    p.add_argument("--leader-speed", type=float, help="单机工况领航速度 m/s；高速工况为巡航速度")
    p.add_argument("--run-id", required=True)
    run(p.parse_args())
