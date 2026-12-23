"""Resume the desktop indoor sequence matrix from verified manifests."""
import json
import subprocess
import sys
from pathlib import Path

from .prepare import TARGETS, read_cases

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "output/indoor_preparation"


def main():
    cases = read_cases()["cases"]
    for case, config in cases.items():
        for target in config.get("targets", TARGETS):
            directory = OUTPUT / f"{target}_{case}"
            width, height = (240, 136) if case == "low_resolution" else (480, 270)
            fps = 6 if case == "low_fps" else 12
            manifest = directory / "manifest.json"
            if not manifest.exists():
                print(f"Generating {directory.name}", flush=True)
                subprocess.run([sys.executable, "-m", "indoor_sim.prepare", "generate",
                                "--case", case, "--target", target, "--out", str(directory),
                                "--width", str(width), "--height", str(height), "--fps", str(fps)],
                               cwd=ROOT, check=True, timeout=300)
            data = json.loads(manifest.read_text())
            count = fps * 4
            settings = data["settings"]
            if ((data["target_type"], data["case"], data["frames"]) != (target, case, count)
                    or (settings["width"], settings["height"], settings["fps"]) != (width, height, fps)
                    or len((directory / "truth.jsonl").read_text().splitlines()) != count
                    or not (directory / "input.mp4").stat().st_size
                    or any(len(list((directory / folder).glob("*.png"))) != count
                           for folder in ("semantic", "instance", "amodal", "depth"))):
                raise ValueError(f"Incomplete or incompatible sequence: {directory}")
            print(f"Verified {directory.name}: {count} frames", flush=True)


if __name__ == "__main__":
    main()
