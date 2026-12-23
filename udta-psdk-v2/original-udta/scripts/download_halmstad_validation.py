"""Fetch Halmstad visible drone clips and two bird negatives, preserving hashes."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import urllib.request

BASE = "https://raw.githubusercontent.com/DroneDetectionThesis/Drone-detection-dataset/master/"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_validation/complex_20261207"))
    args = parser.parse_args()
    root = args.work / "raw/halmstad"
    root.mkdir(parents=True, exist_ok=True)
    names = [f"Data/Video_V/V_DRONE_{i:03d}{suffix}" for i in range(1, 115)
             for suffix in (".mp4", "_LABELS.mat")]
    names += [f"Data/Video_V/V_BIRD_{i:03d}{suffix}" for i in (1, 10)
              for suffix in (".mp4", "_LABELS.mat")]
    names += ["LICENSE", "Data/Create_a_dataset_from_videos_and_labels.m"]

    def download(path):
        dest = root / Path(path).name
        if not dest.exists():
            with urllib.request.urlopen(BASE + path, timeout=45) as stream:
                data = stream.read()
            temporary = dest.with_suffix(dest.suffix + ".part")
            temporary.write_bytes(data)
            temporary.rename(dest)
        return dict(file=dest.name, url=BASE + path, bytes=dest.stat().st_size,
                    sha256=hashlib.sha256(dest.read_bytes()).hexdigest())

    with ThreadPoolExecutor(max_workers=6) as pool:
        rows = list(pool.map(download, names))
    (root / "download_manifest.json").write_text(json.dumps(rows, indent=2))
    print(f"Downloaded {len(rows)} files; {sum(r['bytes'] for r in rows)} bytes")


if __name__ == "__main__":
    main()
