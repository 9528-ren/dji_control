"""Fetch six previously unused public NPS source clips; validate member CRC."""
from pathlib import Path
import hashlib
import json
import zipfile
from scripts.tiny_uav_fetch import RemoteZip

OUT=Path("output/plan_a_audit_20261215")
CLIPS=(18,23,27,34,39,43)

if __name__=="__main__":
    folder=OUT/"independent"
    folder.mkdir(exist_ok=True,parents=True)
    hashes={}
    with zipfile.ZipFile(RemoteZip()) as z:
        for i in CLIPS:
            name=f"Clip_{i}.mov"
            path=folder/name
            src=z.getinfo("Videos/"+name)
            if not path.exists():
                path.write_bytes(z.read(src))
            data=path.read_bytes()
            if len(data)!=src.file_size or zipfile.crc32(data)!=src.CRC:
                raise ValueError(name)
            hashes[name]=hashlib.sha256(data).hexdigest()
            print(name,len(data),flush=True)
    (folder/"sha256.json").write_text(json.dumps(hashes,indent=2))
