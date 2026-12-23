#!/usr/bin/env python3
"""Audit existing UDTA JSONL logs without opening a camera or aircraft connection."""

import argparse
from collections import Counter
from hashlib import sha256
import json
import math
from pathlib import Path


OBSERVATION_FIELDS = (
    "mode", "camera_live", "protocol", "source_size", "content_box",
    "objects", "uav_proposals", "locked", "track_id", "state",
    "selection_epoch", "control_profile",
)


def frame_key(record):
    session = record.get("board_id")
    seq = record.get("seq")
    decoded = record.get("decoded_at_monotonic_ns")
    if (
        isinstance(session, str) and session
        and type(seq) is int and seq >= 0
        and type(decoded) is int and decoded >= 0
    ):
        return session, seq, decoded
    return None


class Recording:
    def __init__(self, path):
        self.frames = {}
        self.duplicate_frames = set()
        self.consumed = {}
        self.duplicate_consumed = set()
        self.events = Counter()
        self.invalid_records = []
        self.unkeyed = Counter()
        self.versions = Counter()
        self.exit_reasons = Counter()
        digest = sha256()
        with path.open("rb") as source:
            for line_number, line in enumerate(source, 1):
                digest.update(line)
                if not line.strip():
                    continue
                try:
                    event = json.loads(line)
                except (ValueError, UnicodeError):
                    self.invalid_records.append(line_number)
                    continue
                if not isinstance(event, dict) or not isinstance(event.get("event"), str):
                    self.invalid_records.append(line_number)
                    continue
                name = event["event"]
                detail = event.get("detail", event)
                if not isinstance(detail, dict):
                    self.invalid_records.append(line_number)
                    continue
                self.events[name] += 1
                if name == "frame":
                    self.index(detail, self.frames, self.duplicate_frames, name)
                elif name == "frame_consumed":
                    self.index(detail, self.consumed, self.duplicate_consumed, name)
                elif name == "session_open":
                    self.versions[str(detail.get("app_version", "unknown"))] += 1
                elif name == "image_follow_exit":
                    self.exit_reasons[str(detail.get("reason", "unknown"))] += 1
        self.digest = digest.hexdigest()

    def index(self, detail, records, duplicates, name):
        key = frame_key(detail)
        if key is None:
            self.unkeyed[name] += 1
        elif key in records:
            duplicates.add(key)
        else:
            records[key] = detail

    def unique_frames(self):
        return self.frames.keys() - self.duplicate_frames

    def summary(self):
        frames = [self.frames[key] for key in self.unique_frames()]
        lenses = Counter(str(f["rc_lens"]) for f in frames if "rc_lens" in f)
        locked = Counter(
            str(f["locked"].get("kind", "unknown"))
            for f in frames if isinstance(f.get("locked"), dict)
        )
        consumed = self.consumed.keys() - self.duplicate_consumed
        ages = sorted(
            age for key in consumed & self.unique_frames()
            if type(age := self.consumed[key].get("age_ms")) in (float, int)
            and math.isfinite(age) and age >= 0
        )
        return {
            "sha256": self.digest,
            "versions": self.versions,
            "events": self.events,
            "invalid_record_lines": self.invalid_records,
            "unkeyed_records": self.unkeyed,
            "unique_frame_keys": len(frames),
            "ambiguous_frame_keys": len(self.duplicate_frames),
            "ambiguous_consumed_keys": len(self.duplicate_consumed),
            "consumed_with_matching_frame": len(consumed & self.unique_frames()),
            "consumed_without_matching_frame": len(consumed - self.unique_frames()),
            "consumed_frame_age_samples": len(ages),
            "consumed_frame_age_p95_ms": ages[math.ceil(len(ages) * .95) - 1] if ages else None,
            "frames_by_lens": lenses,
            "locked_frames_by_kind": locked,
            "recorded_exit_reasons": self.exit_reasons,
        }


def compare(board, controller):
    board_keys = board.unique_frames()
    controller_keys = controller.unique_frames()
    keys = board_keys & controller_keys
    mismatches = Counter()
    matched = 0
    for key in keys:
        board_frame = board.frames[key]
        controller_frame = controller.frames[key]
        differing = [
            field for field in OBSERVATION_FIELDS
            if (field in board_frame) != (field in controller_frame)
            or board_frame.get(field) != controller_frame.get(field)
        ]
        if differing:
            mismatches.update(differing)
        else:
            matched += 1
    return {
        "paired_frames": len(keys),
        "identical_observations": matched,
        "different_observations": len(keys) - matched,
        "mismatches_by_field": mismatches,
        "board_frames_without_controller_pair": len(board_keys - controller_keys),
        "controller_frames_without_board_pair": len(controller_keys - board_keys),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rc", required=True, type=Path, help="Remote controller JSONL recording")
    parser.add_argument("--board", type=Path, help="Optional onboard JSONL recording from the same run")
    args = parser.parse_args()
    controller = Recording(args.rc)
    report = {"controller": controller.summary()}
    if args.board:
        board = Recording(args.board)
        report["board"] = board.summary()
        report["comparison"] = compare(board, controller)
    print(json.dumps(report, indent=2, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
