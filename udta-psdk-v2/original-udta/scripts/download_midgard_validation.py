"""Download a deterministic, evenly spaced subset from the authors' public share."""
import argparse
import base64
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

BASE = "https://nasmrs.fel.cvut.cz/public.php/webdav/"
# This is the public sharing token published by the dataset authors, not a user credential.
AUTH = "Basic " + base64.b64encode(b"YKF6vzsDxiDLc1m:").decode()
SCENES = ["countryside-natural/south-narrow", "urban/appartment-buildings",
          "indoor-modern/warehouse-transition", "indoor-modern/glass-cube"]


def request(path, method="GET"):
    req = urllib.request.Request(BASE + path, method=method,
                                 headers={"Authorization": AUTH, "Depth": "1"})
    with urllib.request.urlopen(req, timeout=45) as stream:
        return stream.read()


def files(path):
    root = ET.fromstring(request(path, "PROPFIND"))
    return sorted(urllib.parse.unquote(e.text).rsplit("/", 1)[-1]
                  for e in root.iter() if e.tag.endswith("}href") and not e.text.endswith("/"))


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_validation/complex_20261207"))
    p.add_argument("--count", type=int, default=40)
    args = p.parse_args()
    if args.count < 2:
        p.error("count must be >= 2")
    root = args.work / "raw/midgard"
    root.mkdir(parents=True, exist_ok=True)
    tasks, selection = [], []
    for scene in SCENES:
        images, labels = files(scene + "/images/"), files(scene + "/annotation/")
        label_map = {name.rsplit(".", 1)[0].split("_")[-1]: name for name in labels}
        selected = [images[round(i * (len(images) - 1) / (min(len(images), args.count) - 1))]
                    for i in range(min(len(images), args.count))]
        for name in selected:
            label = label_map[name.rsplit(".", 1)[0].split("_")[-1]]
            tasks.extend([scene + "/images/" + name, scene + "/annotation/" + label])
        selection.append(dict(scene=scene, available=len(images), selected=selected,
                              method="evenly spaced original indices; no model-based filtering"))
    tasks.extend(["README.txt", "countryside-natural/README.txt", "urban/README.txt", "indoor-modern/README.txt"])

    def download(path):
        dest = root / path
        dest.parent.mkdir(parents=True, exist_ok=True)
        if not dest.exists():
            data = request(path)
            dest.with_suffix(dest.suffix + ".part").write_bytes(data)
            dest.with_suffix(dest.suffix + ".part").rename(dest)
        return dict(file=path, url=BASE + path, bytes=dest.stat().st_size,
                    sha256=hashlib.sha256(dest.read_bytes()).hexdigest())

    rows = []
    with ThreadPoolExecutor(max_workers=6) as pool:
        for i, row in enumerate(pool.map(download, tasks)):
            rows.append(row)
            if i % 40 == 0:
                print(f"Downloaded {i+1}/{len(tasks)}", flush=True)
    (root / "download_manifest.json").write_text(json.dumps(rows, indent=2))
    (root / "selection.json").write_text(json.dumps(selection, indent=2))
    print(f"Complete: {len(rows)} files, {sum(r['bytes'] for r in rows)} bytes")


if __name__ == "__main__":
    main()
