"""Offline proposal-seeded replay. No board, flight API or training."""
import argparse
import hashlib
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
from deployment.rc_plus2.board.field_server import Tracking
from deployment.rc_plus2.board.guarded_uav import GuardedUav, box_iou
from deployment.rc_plus2.board.letrack_runtime import ExportedLETrack


def xywh(box):
    x, y, r, b = box[:4]
    return [x, y, r-x, b-y]


def background_shift(before, after, rect, box):
    """Offline hypothesis: use widely distributed background features to move the crop."""
    x, y, w, h = box
    l, t, r, b = rect
    mask = np.zeros(before.shape[:2], np.uint8)
    mask[t:b, l:r] = 255
    cv2.rectangle(mask, (int(x-w), int(y-h)), (int(x+2*w), int(y+2*h)), 0, -1)
    orb = cv2.ORB_create(nfeatures=1000)
    p, dp = orb.detectAndCompute(before, mask)
    q, dq = orb.detectAndCompute(after, mask)
    if dp is None or dq is None or len(dq) < 2:
        return None
    pairs = cv2.BFMatcher(cv2.NORM_HAMMING).knnMatch(dp, dq, k=2)
    matches = [a for a, alt in pairs if a.distance < .75*alt.distance]
    if len(matches) < 20:
        return None
    src = np.float32([p[m.queryIdx].pt for m in matches])
    dst = np.float32([q[m.trainIdx].pt for m in matches])
    affine, ok = cv2.estimateAffinePartial2D(src, dst)
    if affine is None or ok.sum() < 20 or ok.mean() < .55:
        return None
    spread = np.ptp(src[ok.ravel() > 0], axis=0)
    if spread[0] < .30*(r-l) or spread[1] < .25*(b-t):
        return None
    center = np.array([x+w/2, y+h/2])
    dx, dy = affine @ np.r_[center, 1.] - center
    if not (5 <= np.hypot(dx, dy) <= (r-l)*.25 and
            l <= x+dx <= r-w and t <= y+dy <= b-h):
        return None
    return dict(dx=float(dx), dy=float(dy), inliers=int(ok.sum()), matches=len(matches))


def infer(rows, folder, guard, runtime, delay, shadow=False, motion=False):
    track = Tracking(runtime, .75)
    seed = None
    previous = None
    last_sweep = float("-inf")
    for row in rows:
        t = row["time_s"]
        image = cv2.imread(str(folder / row["file"]))
        if image is None:
            raise ValueError(row["file"])
        begin = perf_counter()
        result = dict(frame=row["frame"], time_s=t, box=None)
        if seed is None:
            proposals, _ = guard.detect(image, row["content"])
            accepted, _ = guard.verify_candidates(image, row["content"], proposals)
            result.update(stage="search", candidates=proposals, verified=accepted)
            if len(proposals) == 1:
                # Proxy for approving the sole candidate. No access to labels.
                seed = (t, image, xywh(proposals[0]))
                result["stage"] = "proposal"
        elif t - seed[0] < delay and not shadow:
            result["stage"] = "pending"
        else:
            if track.target is None:
                track.start(seed[1], "uav", seed[2], t, selection_qualified=not shadow)
                if not shadow:
                    result["applied_delay_s"] = t - seed[0]
            target = track.target
            if motion and previous is not None and track.state == "tracking":
                shift = background_shift(previous, image, row["content"], target.box)
                if shift:
                    result["shift"] = shift
                    def moved(box):
                        return [box[0]+shift["dx"], box[1]+shift["dy"], *box[2:]]
                    target.box = moved(target.box)
                    runtime.box = moved(runtime.box)
            if (track.state == "unconfirmed" and t-target.confirmed > max(.55, track.verify_timeout)
                    and t-last_sweep >= .9):
                last_sweep = t
                boxes, trace = guard.detect(image, row["content"])
                stage = "sweep"
            else:
                prior = target.recovery_box if target.recovery_box is not None else target.box
                boxes, trace = guard.detect_selected(image, row["content"], prior)
                stage = "local"
            objects = [("uav", xywh(b), b[4]) for b in boxes]
            hit = track.update(image, objects, t, edge_confirmation=trace.get("mode") == "edge_confirmation")
            result.update(stage=stage, reason=track.association_reason, candidates=boxes,
                          state=track.state, mode=trace.get("mode"))
            if hit:
                x, y, w, h = hit[1]
                result["box"] = [x, y, x+w, y+h]
        if result["stage"] != "pending":
            previous = image
        result["cpu_wall_ms"] = round((perf_counter()-begin)*1000, 2)
        yield result


def after_confirmation(shadow_rows, delay):
    """Only reveal a continuous, current shadow observation after confirmation.
    Broken identity during review requires a new selection. Never backfill results.
    """
    start = None
    approved = broken = False
    for record in shadow_rows:
        p = record.copy()
        if p["stage"] == "proposal":
            start = p["time_s"]
        elif start is not None and not approved:
            elapsed = p["time_s"] - start
            if not p["box"] or p.get("state") != "tracking":
                broken = True
            if broken or elapsed < delay:
                p.update(box=None, stage="reselect" if broken else "pending")
            else:
                approved = True
                p["applied_delay_s"] = elapsed
        yield p


def score(pred, labels):
    hits = total = small = small_hits = gap = longest = locked = 0
    unresolved = []
    for p in pred:
        if p["stage"] == "proposal":
            continue
        if p["box"] is None:
            gap += 1
            longest = max(longest, gap)
        else:
            gap = 0
            locked += 1
        truth = labels[p["frame"]]
        if not truth:
            continue  # unannotated, NOT a negative
        if len(truth) != 1:
            raise ValueError("Requires single-target labels")
        x, y, r, b = truth[0]
        tiny = min(r-x, b-y) < 16
        iou = float(box_iou([p["box"]], truth).max()) if p["box"] else 0.
        p["iou"] = iou
        ok = iou >= .5
        hits += ok
        total += 1
        small += tiny
        small_hits += tiny and ok
        if not ok:
            unresolved.append(p["frame"])
    return dict(hits=hits, annotated=total, small_hits=small_hits, small=small,
                locked_samples=locked, longest_missing_samples=longest, misses=unresolved,
                applied_delay_s=next((p["applied_delay_s"] for p in pred if "applied_delay_s" in p), None))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("index", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--manifest", type=Path, default=Path("output/vision_0247/manifest.json"))
    parser.add_argument("--models", type=Path, default=Path("output/deployment/field_vision_models"))
    parser.add_argument("--shadow", action="store_true", help="Offline review only. No control eligibility.")
    parser.add_argument("--stride", type=int, default=1, choices=(1, 2, 3))
    parser.add_argument("--motion", action="store_true", help="Offline background shift experiment")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    cv2.setNumThreads(1)
    guard = GuardedUav(args.manifest, False)
    cold, warm = [args.models / ("letrack_"+s+".onnx") for s in ("cold", "warm")]
    index = json.loads(args.index.read_text())[::args.stride]
    inputs = [{k: row[k] for k in ("time_s", "file", "frame", "content")} for row in index]
    stats = dict(sha256={p.name: hashlib.sha256(p.read_bytes()).hexdigest()
                         for p in (args.index, args.manifest, cold, warm)}, runs={})
    if args.shadow:
        runtime = ExportedLETrack(cold, warm, False)
        shadow = list(infer(inputs, args.index.parent, guard, runtime, 0, shadow=True, motion=args.motion))
    for ms in (0, 300, 600, 1000):
        if args.shadow:
            pred = list(after_confirmation(shadow, ms/1000))
        else:
            runtime = ExportedLETrack(cold, warm, False)
            pred = list(infer(inputs, args.index.parent, guard, runtime, ms/1000, motion=args.motion))
        result = score(pred, {r["frame"]: r["truth"] for r in index})
        stats["runs"][ms] = result
        print(ms, result, flush=True)
        prefix = (f"stride{args.stride}_" if args.stride != 1 else "") + ("shadow_" if args.shadow else "")
        if args.motion:
            prefix = "motion_" + prefix
        (args.output / f"{prefix}delay_{ms}.jsonl").write_text("".join(json.dumps(r)+"\n" for r in pred))
    (args.output / (prefix+"summary.json")).write_text(json.dumps(stats, indent=2)+"\n")


if __name__ == "__main__":
    main()
