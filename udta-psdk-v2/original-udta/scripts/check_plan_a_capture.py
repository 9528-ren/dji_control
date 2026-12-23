"""Read-only check of a FieldVision ZIP. No SDK connection or extraction."""
import argparse
import json
import sys
import zipfile
import zlib
from pathlib import Path, PurePosixPath


def lines(stream):
    for raw in stream:
        if raw.strip():
            record = json.loads(raw)
            if not isinstance(record, dict):
                raise ValueError("Expected a JSON object per line")
            yield record


def frame_key(row):
    key = row["board_id"], row["seq"], row["decoded_at_monotonic_ns"]
    if any(part is None or part == "" for part in key):
        raise ValueError("Missing frame identity")
    return key


def check_video(archive, index):
    folder = str(PurePosixPath(index).parent)
    errors = set()
    sizes, formats, lenses = {}, set(), set()
    first = last = closed = segment = pts = None
    n = 0
    largest_gap = 0
    with archive.open(index) as f:
        for r in lines(f):
            if closed is not None:
                errors.add("records_after_close")
            if r.get("event") == "closed":
                closed = r
                continue
            name = r["file"]
            if PurePosixPath(name).name != name or not name.startswith("camera-"):
                raise ValueError("Bad camera file name")
            if r["frame"] != n or r["offset"] != sizes.get(name, 0) or r["bytes"] <= 0:
                errors.add("index_or_offset")
            if name != segment:
                if name in sizes or not r["keyframe"]:
                    errors.add("segment_start")
                segment, pts = name, None
            if pts is not None and r["pts_ms"] < pts:
                errors.add("pts_regression")
            pts = r["pts_ms"]
            if r["codec"] not in ("H264", "H265") or not name.lower().endswith("." + r["codec"].lower()):
                errors.add("codec")
            sizes[name] = sizes.get(name, 0) + r["bytes"]
            formats.add((r["codec"], r["width"], r["height"]))
            lenses.add(r["lens"])
            t = r["elapsed_ns"]
            if last is not None:
                if t <= last:
                    errors.add("non_increasing_arrival")
                largest_gap = max(largest_gap, t - last)
            else:
                first = t
            last = t
            n += 1
    if not n or not closed or closed.get("frames") != n or closed.get("error", True) is not None:
        errors.add("missing_frames_or_close_error")
    if lenses != {"WIDE_CAMERA"}:
        errors.add("not_wide_only")
    if len(formats) != 1:
        errors.add("format_changed")
    if len(sizes) != 1:
        errors.add("review_segments")
    for name, size in sizes.items():
        if archive.getinfo(folder + "/" + name).file_size != size:
            errors.add("file_size")
    return dict(folder=folder, frames=n, formats=sorted(formats), lenses=sorted(lenses),
                sizes=sizes, start_ns=first, end_ns=last,
                arrival_span_s=round((last-first)/1e9, 3) if n else 0,
                max_arrival_gap_ms=round(largest_gap/1e6, 2), issues=sorted(errors))


def check(path, boards, passive, require_capture_only=False):
    passive = passive or require_capture_only
    issues = set()
    board_keys = set()
    for file in boards:
        with file.open("rb") as f:
            for row in lines(f):
                if row.get("event") == "frame":
                    board_keys.add(frame_key(row))
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        if len(names) != len(set(names)):
            issues.add("duplicate_zip_names")
        bad = z.testzip()
        if bad:
            raise ValueError("CRC error in " + bad)
        logs = [s for s in names if "/" not in s and s.endswith(".jsonl")]
        if len(logs) != 1:
            raise ValueError("Expected one session JSONL at ZIP root")
        videos = [check_video(z, s) for s in sorted(names) if s.endswith("/frames.jsonl")]
        if not videos:
            issues.add("no_video")
        folders = {v["folder"] for v in videos}
        listed = {v["folder"] + "/" + name for v in videos for name in v["sizes"]}
        if listed != {s for s in names if s.endswith((".h264", ".h265"))}:
            issues.add("unindexed_bitstream")
        start, stop, frames = [], [], []
        commands = attempts = 0
        modes = []
        with z.open(logs[0]) as f:
            for row in lines(f):
                event, d = row["event"], row.get("detail") or {}
                if event == "session_open":
                    modes.append(d.get("capture_only"))
                elif event == "frame":
                    frames.append((row["elapsed_ns"], frame_key(d), d))
                elif event == "record_start":
                    start.append(d["directory"])
                elif event == "record_stop":
                    stop.append(d["directory"])
                elif event == "flight_command":
                    commands += 1
                elif event in ("visual_follow_authorized", "uav_flight_requested", "mannequin_flight_request"):
                    attempts += 1
                elif event == "record_error":
                    issues.add("rc_record_error")
        if sorted(folders) != sorted(start) or sorted(start) != sorted(stop):
            issues.add("start_stop_folders")
        if passive and (commands or attempts):
            issues.add("flight_events_in_passive_session")
        if require_capture_only and (len(modes) != 1 or modes[0] is not True):
            issues.add("capture_only_build_unverified")
        for v in videos:
            window = [r for r in frames if v["frames"] and v["start_ns"] <= r[0] <= v["end_ns"]]
            keys = {r[1] for r in window}
            v["distinct_rc_results"] = len(keys)
            v["matched_board_results"] = len(keys & board_keys) if boards else None
            if not keys:
                v["issues"].append("no_rc_results")
            if boards and keys - board_keys:
                v["issues"].append("board_result_match_incomplete")
            if any(d.get("rc_lens") != "WIDE_CAMERA" or d.get("rc_zoom_ratio") != 1
                   or d.get("mode") != "live" or d.get("source_size") != [1280, 960]
                   or d.get("content_box") != [0, 0, 1280, 960] for _, _, d in window):
                v["issues"].append("review_lens_or_geometry")
            if v["issues"]:
                issues.add("check_recordings")
    return dict(session=logs[0], issues=sorted(issues), passive_check=passive,
                capture_only=modes[0] if len(modes)==1 else None,
                flight_commands=commands, authorization_events=attempts,
                board_files=len(boards), recordings=videos)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("zip", type=Path)
    p.add_argument("--board", action="append", type=Path, default=[],
                   help="Matching field-*.jsonl log, repeat if required")
    p.add_argument("--passive", action="store_true", help="Flag flight command/authorization in whole RC session")
    p.add_argument("--require-capture-only", action="store_true",
                   help="Require one capture-only session marker and check for flight events")
    a = p.parse_args()
    try:
        result = check(a.zip, a.board, a.passive, a.require_capture_only)
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile, RuntimeError,
            EOFError, zlib.error, AttributeError) as exc:
        print(json.dumps({"input_error": str(exc)}, ensure_ascii=False), file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 1 if result["issues"] else 0


if __name__ == "__main__":
    sys.exit(main())
