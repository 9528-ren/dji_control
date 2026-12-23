"""Verify recorded-frame pairing and reporting through the native CLI."""

import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest


EXECUTABLE = sys.argv.pop(1)


def observation(seq, session="same-session"):
    return {
        "event": "frame",
        "seq": seq,
        "board_id": session,
        "decoded_at_monotonic_ns": 1000 + seq,
        "source_size": [320, 240],
        "objects": [{"kind": "person", "box": [0, 0.2, 0.3, 0.4]}],
        "state": "tracking",
        "track_id": "recorded-identity",
    }


def write_recording(path, rows):
    lines = [row if isinstance(row, str) else json.dumps(row) for row in rows]
    path.write_text("\n".join(lines), encoding="utf-8")


class ReplayContract(unittest.TestCase):
    def test_comparison_and_recording_integrity(self):
        with TemporaryDirectory() as directory:
            board = Path(directory) / "board.jsonl"
            controller = Path(directory) / "controller.jsonl"
            write_recording(board, [
                observation(1),
                dict(observation(2), locked=None),
                observation(3),
                observation(4),
                '{"event":"frame"',
            ])
            write_recording(controller, [
                {"event": "session_open", "detail": {"app_version": "replay-test"}},
                {"event": "frame", "detail": dict(
                    observation(1), objects=[{"box": [0.0, 0.2, 0.3, 0.4], "kind": "person"}],
                )},
                {"event": "frame", "detail": dict(observation(2), track_id="other")},
                observation(3, session="different-session"),
                observation(4),
                observation(4),
                dict(observation(5), board_id=""),
                dict(observation(1), event="frame_consumed", age_ms=17.5),
                dict(observation(4), event="frame_consumed", age_ms=100.0),
                {"event": "image_follow_exit", "detail": {"reason": "飞手停止"}},
                {"event": "image_follow_exit", "detail": {"reason": "画面已重置"}},
            ])
            output = subprocess.check_output(
                [EXECUTABLE, "--rc", controller, "--board", board],
                encoding="utf-8",
            )
        report = json.loads(output)
        self.assertEqual(report["board"]["invalid_record_lines"], [5])
        self.assertEqual(report["controller"]["ambiguous_frame_keys"], 1)
        self.assertEqual(report["controller"]["unkeyed_records"], {"frame": 1})
        self.assertEqual(report["controller"]["consumed_frame_age_p95_ms"], 17.5)
        self.assertEqual(report["controller"]["consumed_without_matching_frame"], 1)
        self.assertEqual(report["controller"]["recorded_exit_sequence"], ["飞手停止", "画面已重置"])
        self.assertEqual(report["comparison"], {
            "paired_frames": 2,
            "identical_observations": 1,
            "different_observations": 1,
            "mismatches_by_field": {"track_id": 1, "locked": 1},
            "board_frames_without_controller_pair": 2,
            "controller_frames_without_board_pair": 1,
        })

    def test_directory_is_not_a_recording(self):
        with TemporaryDirectory() as directory:
            process = subprocess.run(
                [EXECUTABLE, "--rc", directory], capture_output=True, check=False,
            )
        self.assertEqual(process.returncode, 1)
        self.assertIn(b"Expected a saved recording file", process.stderr)


if __name__ == "__main__":
    unittest.main()
