"""Acquire fixed public drone-data subsets; preserve source indices and hashes."""
from __future__ import annotations

import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import re
import zipfile

import requests

from scripts.public_data_httpzip import HTTPZip


def natural(name):
    return [int(x) if x.isdigit() else x for x in re.split(r"(\d+)", name)]


def mavvid(work):
    """Retrieve original ZIP members, not recompressed proxy images."""
    root=work/'raw/mavvid'
    root.mkdir(parents=True,exist_ok=True)
    url='https://huggingface.co/datasets/guaguarobotics/mav-vid/resolve/main/yolo/mav_vid_dataset.zip'
    archive=HTTPZip(url,11560397824)
    infos={i.filename:i for i in archive.archive.infolist()}
    selection=json.loads((work/'sources/mavvid_selection.json').read_text())
    tasks=[]
    for name in selection['selected']:
        p=Path(name)
        tasks.extend((name,str(p.with_suffix('.txt'))))
    # Native archive labels are under lbl, lab or txt in some releases; exact names are checked.
    for i,name in enumerate(tasks):
        if name not in infos and name.endswith('.txt'):
            base=Path(name).name;split=Path(name).parts[1]
            matches=[x for x in infos if Path(x).name==base and Path(x).parts[1]==split]
            if len(matches)!=1:raise ValueError(f'Cannot uniquely resolve source label {name}')
            tasks[i]=matches[0]
    def fetch(name):
        p=Path(name);dest=root/p.parts[1]/p.name;dest.parent.mkdir(parents=True,exist_ok=True)
        if not dest.exists():
            content=archive.member(infos[name]);tmp=dest.with_suffix(dest.suffix+'.part')
            tmp.write_bytes(content);tmp.rename(dest)
        return dict(file=str(dest.relative_to(root)),member=name,bytes=dest.stat().st_size,
                    sha256=hashlib.sha256(dest.read_bytes()).hexdigest())
    with ThreadPoolExecutor(16) as pool:files=list(pool.map(fetch,tasks))
    (root/'download_manifest.json').write_text(json.dumps(files,indent=2))
    print('MAVVID_DONE',len(selection['selected']),flush=True)


def fred(work):
    selection = json.loads((work / "sources/fred_selection.json").read_text())
    for entry in selection["sequences"]:
        seq = Path(entry["path"]).stem
        out = work / "raw/fred_rgb" / seq
        out.mkdir(parents=True, exist_ok=True)
        if (out / "canonical_manifest.json").exists():
            previous = json.loads((out / "canonical_manifest.json").read_text())
            if previous.get("selection") == "Fixed middle 12 seconds at native 30Hz; no model predictions":
                continue
            (out / "format_inspection_manifest.json").write_text(json.dumps(previous, indent=2))
        local = work / "raw/fred" / (seq + ".zip")
        public_url = "https://huggingface.co/datasets/GabrieleMagrini/FRED/resolve/main/" + entry["path"]
        if local.exists():
            archive = zipfile.ZipFile(local)
            infos, reader = archive.infolist(), archive.read
        else:
            archive = HTTPZip(public_url + "?download=1", entry["size"])
            infos, reader = archive.archive.infolist(), archive.member
        rgb = sorted([i for i in infos if "/RGB/" in i.filename and i.filename.endswith(".jpg")],
                     key=lambda i: natural(i.filename))
        events = sorted([i.filename for i in infos if "/Event/Frames/" in i.filename and i.filename.endswith(".png")],
                        key=natural)
        if len(rgb) != len(events):
            raise ValueError(f"FRED {seq}: RGB/event frame count mismatch")
        n = min(360, len(rgb))
        first = (len(rgb) - n) // 2
        indices = list(range(first, first + n))
        tasks = [rgb[i] for i in indices] + [i for i in infos if i.filename.endswith(("coordinates_rgb.txt", "coordinates.txt"))]

        def fetch(info):
            dest = out / Path(info.filename).name
            if not dest.exists():
                content = reader(info)
                temporary = dest.with_suffix(dest.suffix + ".part")
                temporary.write_bytes(content)
                temporary.rename(dest)
            return dict(file=dest.name, member=info.filename, bytes=dest.stat().st_size,
                        sha256=hashlib.sha256(dest.read_bytes()).hexdigest())

        with ThreadPoolExecutor(12) as pool:
            files = list(pool.map(fetch, tasks))
        rows = [dict(file=Path(rgb[i].filename).name, frame_index=i,
                     annotation_timestamp=str(float(f"{(i + 1) * .033333:.6f}")),
                     event_file=Path(events[i]).name) for i in indices]
        (out / "canonical_manifest.json").write_text(json.dumps(dict(
            source_url=public_url, archive_bytes=entry["size"], total_rgb_frames=len(rgb),
            selection="Fixed middle 12 seconds at native 30Hz; no model predictions",
            annotation_alignment="Author loader: natural filename order; timestamp=(index+1)*0.033333 rounded to six decimals",
            frames=rows, files=files), indent=2))
        print("FRED_DONE", seq, len(rows), flush=True)


def halmstad_negatives(work):
    root = work / "raw/halmstad_extra"
    root.mkdir(parents=True, exist_ok=True)
    api = "https://api.github.com/repos/DroneDetectionThesis/Drone-detection-dataset/contents/Data/Video_V"
    listing = requests.get(api, timeout=30)
    if listing.status_code == 403:
        # Public static files remain available when GitHub's metadata API is rate limited.
        base = "https://raw.githubusercontent.com/DroneDetectionThesis/Drone-detection-dataset/master/Data/Video_V/"
        names = ([f"V_BIRD_{i:03d}" for i in range(1, 7)]
                 + [f"V_AIRPLANE_{i:03d}" for i in range(1, 3)]
                 + [f"V_HELICOPTER_{i:03d}" for i in range(1, 3)])
        entries = [dict(name=n + suffix, download_url=base + n + suffix)
                   for n in names for suffix in (".mp4", "_LABELS.mat")]
    else:
        listing.raise_for_status()
        entries = listing.json()
    videos = sorted([x for x in entries if x["name"].startswith(("V_BIRD_", "V_AIRPLANE_", "V_HELICOPTER_"))
                     and x["name"].endswith(".mp4")], key=lambda x: x["name"])
    # Six bird and four other aircraft sequences, chosen by name before inference.
    chosen = ([x for x in videos if x["name"].startswith("V_BIRD_")][:6]
              + [x for x in videos if x["name"].startswith("V_AIRPLANE_")][:2]
              + [x for x in videos if x["name"].startswith("V_HELICOPTER_")][:2])
    names = {x["name"]: x for x in entries}
    tasks = chosen + [names[x["name"].replace(".mp4", "_LABELS.mat")] for x in chosen]

    def fetch(item):
        dest = root / item["name"]
        if not dest.exists():
            response = requests.get(item["download_url"], timeout=90)
            response.raise_for_status()
            dest.write_bytes(response.content)
        return dict(file=dest.name, url=item["download_url"], bytes=dest.stat().st_size,
                    sha256=hashlib.sha256(dest.read_bytes()).hexdigest())

    with ThreadPoolExecutor(6) as pool:
        files = list(pool.map(fetch, tasks))
    (root / "download_manifest.json").write_text(json.dumps(files, indent=2))
    print("HALMSTAD_NEGATIVES_DONE", len(chosen), flush=True)


def halmstad(work):
    root=work/'raw/halmstad';root.mkdir(parents=True,exist_ok=True)
    base='https://raw.githubusercontent.com/DroneDetectionThesis/Drone-detection-dataset/master/Data/Video_V/'
    names=[f'V_DRONE_{i:03d}{suffix}' for i in range(1,115) for suffix in ('.mp4','_LABELS.mat')]
    def fetch(name):
        dest=root/name
        if not dest.exists():
            r=requests.get(base+name,timeout=120);r.raise_for_status()
            tmp=dest.with_suffix(dest.suffix+'.part');tmp.write_bytes(r.content);tmp.rename(dest)
        return dict(file=name,url=base+name,bytes=dest.stat().st_size,
                    sha256=hashlib.sha256(dest.read_bytes()).hexdigest())
    with ThreadPoolExecutor(6) as pool:files=list(pool.map(fetch,names))
    # Keep manifests in this run, even if raw videos are linked from an earlier inventory.
    (work/'sources/halmstad_video_download_manifest.json').write_text(json.dumps(files,indent=2))
    halmstad_negatives(work)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("kind", choices=("fred", "halmstad-negatives", "halmstad", "mavvid"))
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_training/public_joint_20261208"))
    args = parser.parse_args()
    {'fred':fred,'halmstad-negatives':halmstad_negatives,'halmstad':halmstad,'mavvid':mavvid}[args.kind](args.work)
