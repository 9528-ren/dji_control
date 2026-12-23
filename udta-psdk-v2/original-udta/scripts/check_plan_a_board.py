"""Validate one A20 archive by actually decoding its recorded H.264 again."""
import argparse
import os
from hashlib import sha256
import json
from pathlib import Path
import subprocess
import sys
import tempfile

import cv2
import numpy as np

from deployment.rc_plus2.board.field_server import clear_preview_padding


def replay_environment():
    env=os.environ.copy()
    if 'UDTA_REPLAY_FFMPEG' not in env:
        try:
            import imageio_ffmpeg
            env['UDTA_REPLAY_FFMPEG']=imageio_ffmpeg.get_ffmpeg_exe()
        except (ImportError,RuntimeError):
            env['UDTA_REPLAY_FFMPEG']='ffmpeg'
    return env


def require(ok, msg):
    if not ok:
        raise ValueError(msg)


def verify(folder, field=None, export=None, export_seqs=None, window=None):
    meta = json.loads((folder/"closed.json").read_text())
    require(meta["version"] == 1 and meta["error"] is None, f"Bad closure: {meta}")
    size = count = 0
    previous = -1
    last_time = last_arrival = -1
    digest = sha256()
    work = {}
    raw_file = folder/"source.h264"
    with raw_file.open("rb") as raw, (folder/"index.jsonl").open() as log:
        for line in log:
            r = json.loads(line)
            if r["event"] == "chunk":
                require(r["offset"] == size and 0 < r["size"] <= 65536, "Chunk boundary error")
                require(r["arrival_ns"] >= last_arrival, "Nonmonotonic arrival")
                last_arrival = r["arrival_ns"]
                data = raw.read(r["size"])
                require(len(data) == r["size"], "Short source")
                size += len(data)
                digest.update(data)
            else:
                require(r["event"] == "work" and r["index"] > previous, "Invalid work index")
                require(r["seq"] == meta["base"] + r["index"], "Wrong sequence")
                require(r["decoded_at_monotonic_ns"] > last_time, "Nonmonotonic work time")
                last_time = r["decoded_at_monotonic_ns"]
                previous = r["index"]
                work[previous] = r
        require(not raw.read(1) and size == meta["source_bytes"] and
                digest.hexdigest() == meta["source_sha256"], "Source length or SHA mismatch")
    require(work and len(work) == meta["work_frames"], "Incomplete index")
    if field:
        keys = set()
        with field.open() as f:
            for line in f:
                r = json.loads(line)
                if r["event"] == "frame" and r["board_id"] == meta["board_id"]:
                    keys.add((r["seq"], r["decoded_at_monotonic_ns"], tuple(r["content_box"])))
        for r in work.values():
            require((r["seq"], r["decoded_at_monotonic_ns"], tuple(r["content_box"])) in keys,
                    f"Missing field match {r['seq']}")
    if window is not None:
        lo, hi = window
        require(export and export_seqs is None and next(iter(work)) + meta["base"] <= lo <= hi <= previous + meta["base"],
                "Window outside verified work span")
    if export_seqs is not None:
        export_seqs = set(export_seqs)
        require(export and export_seqs and export_seqs <= {r['seq'] for r in work.values()},
                "Missing export selection")
    if export:
        export.mkdir(mode=0o700, parents=True, exist_ok=False)
    launcher = Path(__file__).resolve().parents[1]/"deployment/rc_plus2/board/live_mop_source.sh"
    frame_bytes = 960*1280*3
    first = next(iter(work))
    env = replay_environment()
    for scalar in ('0', '1'):
        env['UDTA_REPLAY_SCALAR'] = scalar
        count = 0
        retry = False
        same = 0
        last_hash = None
        with tempfile.TemporaryFile() as diagnostics, raw_file.open("rb") as raw, subprocess.Popen(
                ["bash", str(launcher), "--capture-stdin"], stdin=raw, stdout=subprocess.PIPE, stderr=diagnostics, env=env) as decoder:
            try:
                while True:
                    buf = decoder.stdout.read(frame_bytes)
                    if not buf:
                        break
                    require(len(buf) == frame_bytes, "Short decoded frame")
                    seq = meta["base"] + count
                    in_window = window is not None and lo <= seq <= hi
                    if count in work or in_window:
                        image, box = clear_preview_padding(np.frombuffer(buf, np.uint8).reshape(960,1280,3))
                    if count in work:
                        r = work[count]
                        actual = sha256(memoryview(image)).hexdigest()
                        if count == first and scalar == '0' and (actual != r["sha256"] or box != r["content_box"]):
                            # ARM and x86 swscale may round differently. Restart before writing any PNG.
                            decoder.kill()
                            retry = True
                            break
                        require(actual == r["sha256"] and box == r["content_box"],
                                f"Pixel or padding mismatch at {count}")
                        same += actual == last_hash
                        last_hash = actual
                    if in_window or (window is None and export and count in work and
                                     (export_seqs is None or seq in export_seqs)):
                        require(cv2.imwrite(str(export/f"{seq:09d}.png"), image), "PNG write failed")
                    count += 1
            except BaseException:
                decoder.kill()
                raise
            if retry:
                continue
            require(decoder.wait() == 0, "Decoder failed")
            diagnostics.seek(0)
            messages = diagnostics.read()
            sys.stderr.write(messages.decode(errors="replace"))
        require(previous < count, "Missing final work frame")
        break
    return dict(decoder_log_lines=len(messages.splitlines()), decoding_errors=messages.count(b"Decoding error:"),
                scalar_replay=scalar == "1", bytes=size, decoded=count, work=len(work), skipped_through_last=previous+1-len(work),
                field_matches=len(work) if field else None, adjacent_equal_pixels=same,
                first_seq=next(iter(work.values()))["seq"], last_seq=work[previous]["seq"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--field", type=Path)
    parser.add_argument("--export", type=Path, help="New directory for lossless working frames")
    args = parser.parse_args()
    try:
        print(json.dumps(verify(args.folder, args.field, args.export), indent=2))
    except (ValueError, TypeError, KeyError, OSError, cv2.error) as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        sys.exit(1)
