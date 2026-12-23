"""Run the installed R3 implementation over a private binary stdin/stdout channel."""
import argparse
import contextlib
import os
from pathlib import Path
import struct
import sys
import time

REQUEST = struct.Struct("<Q5i4f")
HEADER = struct.Struct("<4sII")
BOX = struct.Struct("<5fI")
WIDTH, HEIGHT = 1280, 960
MAGIC = b"UDR4"
MAX_BOXES = 128
# Preserve time for the IPC response and the caller's frame-age check.
RESPONSE_RESERVE_MS = 16
VERIFY_VIEW_MS = 55
REVIEW_CROP_MS = 52


def read_exact(stream, size):
    chunks = bytearray(size)
    view = memoryview(chunks)
    while view:
        n = stream.readinto(view)
        if not n:
            raise EOFError("R3 input ended")
        view = view[n:]
    return chunks


def make_detector(manifest, acceleration_directory):
    import cv2
    import numpy as np
    from deployment.rc_plus2.board.guarded_uav import GuardedUav
    guard = GuardedUav(manifest, acceleration_directory is not None)
    if acceleration_directory is None:
        return guard, guard.detect
    # Each GPU view performs a few small resize/pad operations. Avoid building
    # a separate OpenCV thread team for every view while COCO runs concurrently.
    cv2.setNumThreads(1)
    sys.path.insert(0, str(acceleration_directory))
    from idle_fast import init_fast, idle_scan
    init_fast(guard)
    blank = np.zeros((640, 640, 3), dtype=np.uint8)
    for head in [*guard.heads, guard.verifier]:
        head.predict_batch([blank])
    original = guard.idle_heads[0].original
    original.predict_batch([blank])
    original.saved.clear()
    return guard, lambda image, content: idle_scan(guard, image, content)


def fits(deadline_ms, cost_ms):
    return deadline_ms is None or time.monotonic_ns() // 1_000_000 + cost_ms + RESPONSE_RESERVE_MS <= deadline_ms


def small_review_proposal(detector, image, content, trace, deadline_ms):
    """Magnify one spatially corroborated weak or clipped proposal."""
    from deployment.rc_plus2.board.guarded_uav import box_iou, suppress
    if not fits(deadline_ms, REVIEW_CROP_MS):
        return []
    active = trace.get("raw_active_area", {})
    def small_boxes(head):
        candidates = [
            box for view in active.get(head, ()) for field in ("accepted", "rejected")
            for box in view[field] if 4 <= min(box[2]-box[0], box[3]-box[1])
            and max(box[2]-box[0], box[3]-box[1]) <= 64
        ]
        # Bound the pair comparison even if a cluttered scene fills the raw heads.
        return suppress(sorted(candidates,key=lambda box: box[4],reverse=True)[:64],.45)

    primary, auxiliary = small_boxes("primary_views"), small_boxes("auxiliary_views")
    if not primary or not auxiliary or not fits(deadline_ms, REVIEW_CROP_MS):
        return []
    overlap = box_iou([p[:4] for p in primary], [p[:4] for p in auxiliary])
    pair = max(((p[4]*a[4]*float(overlap[i,j]), p, a)
                for i,p in enumerate(primary) for j,a in enumerate(auxiliary)
                if overlap[i,j] >= .4), default=None)
    if pair is None:
        return []
    _, p, a = pair
    left, top, right, bottom = content
    seed = [(p[k]+a[k])/2 + (left if k % 2 == 0 else top) for k in range(4)]
    x1,y1,x2,y2 = seed
    side = min(320, right-left, bottom-top)
    x = max(left, min(right-side, round((x1+x2-side)/2)))
    y = max(top, min(bottom-side, round((y1+y2-side)/2)))
    crop = image[y:y+side, x:x+side]
    accelerated = getattr(detector, "idle_heads", None)
    head = accelerated[0].fast if accelerated else detector.heads[0]
    try:
        detected = head.predict_batch([crop])[0]
    finally:
        if accelerated:
            head.saved.clear()
    candidates = [[a+x,b+y,c+x,d+y,s] for a,b,c,d,s in detected if s >= .30
                  and min(a,b,side-c,side-d) >= 2]
    compatible = [b for b in candidates if box_iou([seed], [b[:4]])[0,0] >= .4]
    best = max(compatible, key=lambda b: b[4], default=None)
    return [(best,False)] if best is not None else []


class VerificationBudget(Exception):
    pass


def verify_with_budget(detector, image, content, boxes, deadline_ms):
    if not boxes or detector.verifier is None or not fits(deadline_ms, 2*VERIFY_VIEW_MS):
        return [(box, False) for box in boxes]
    verifier = detector.verifier
    original = verifier.predict_batch
    def bounded(images):
        if not fits(deadline_ms,len(images)*VERIFY_VIEW_MS):
            raise VerificationBudget()
        return original(images)

    verifier.predict_batch = bounded
    try:
        _, audit = detector.verify_candidates(image, content, boxes)
        return [(box, check["auto_confirmed"]) for box,check in zip(boxes,audit["checks"])]
    except VerificationBudget:
        return [(box, False) for box in boxes]
    finally:
        verifier.predict_batch = original


def search(detector, scan, image, mode, content, tracked, deadline_ms=None):
    if mode == 1:
        boxes, _ = detector.detect_selected(image, content, tracked)
        return [(box, False) for box in boxes]
    # The recovery sweep uses the same guarded full-frame detector as discovery.
    # Reuse its accelerated proposal scan before the C++ identity check.
    boxes, trace = scan(image, content)
    if mode == 2:
        return [(box, False) for box in boxes]
    if not boxes:
        return small_review_proposal(detector, image, content, trace, deadline_ms)
    return verify_with_budget(detector,image,content,boxes,deadline_ms)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--acceleration-directory", type=Path)
    parser.add_argument("--tracking-model-directory", type=Path)
    args = parser.parse_args()
    source = sys.stdin.buffer
    sink = os.fdopen(os.dup(sys.stdout.fileno()), "wb")
    # Keep diagnostics emitted by native CUDA/TensorRT libraries out of IPC.
    os.dup2(sys.stderr.fileno(), sys.stdout.fileno())
    with contextlib.redirect_stdout(sys.stderr):
        import numpy as np
        detector, scan = make_detector(args.manifest, args.acceleration_directory)
        tracker = None
        if args.tracking_model_directory:
            if not args.acceleration_directory:
                raise ValueError("Tracking CUDA requires an acceleration directory")
            from deployment.rc_plus2.board.letrack_runtime import ExportedLETrack
            models = args.tracking_model_directory
            tracker = ExportedLETrack(models/"letrack_cold.onnx", models/"letrack_warm.onnx", use_cuda=True)
            tracker.warmup()
    sink.write(HEADER.pack(MAGIC, 0, 0))
    sink.flush()
    while True:
        try:
            request = REQUEST.unpack(read_exact(source, REQUEST.size))
        except EOFError:
            return
        deadline_ms, mode, left, top, right, bottom, *tracked = request
        if mode not in (0, 1, 2, 3, 4) or not (0 <= left < right <= WIDTH and 0 <= top < bottom <= HEIGHT):
            raise ValueError("Invalid R3 request")
        if mode >= 3 and tracker is None:
            raise ValueError("CUDA LETrack is disabled")
        pixels = read_exact(source, WIDTH*HEIGHT*3)
        image = np.frombuffer(pixels, dtype=np.uint8).reshape(HEIGHT, WIDTH, 3)
        start = time.monotonic_ns()
        with contextlib.redirect_stdout(sys.stderr):
            if mode == 3:
                tracker.initialize(image, {"init_bbox": tracked})
                boxes = []
            elif mode == 4:
                prediction = tracker.track(image)["target_bbox"]
                x,y,w,h = prediction
                boxes = [([x,y,x+w,y+h,0],False)]
            else:
                boxes = search(detector, scan, image, mode, (left, top, right, bottom), tracked, deadline_ms)
        elapsed = (time.monotonic_ns()-start)//1_000_000
        boxes = boxes[:MAX_BOXES]
        sink.write(HEADER.pack(MAGIC, len(boxes), elapsed))
        sink.write(b"".join(BOX.pack(*coords, verified) for coords, verified in boxes))
        sink.flush()


if __name__ == "__main__":
    main()
