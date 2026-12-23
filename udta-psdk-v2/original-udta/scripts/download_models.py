"""Download official checkpoints with exact size, hash and disk guards.

The manifest accompanies the delivered snapshot. No Hugging Face mirrors or
untrained backbone checkpoints are substituted for trained tracking weights.
"""
import hashlib
import io
import json
import shutil
import urllib.request
import zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
manifest=json.loads((ROOT/'sources/manifest.json').read_text())
dest=ROOT/'models';dest.mkdir(exist_ok=True)
for item in manifest['weights']:
    p=ROOT/item['path']
    if p.exists() and hashlib.sha256(p.read_bytes()).hexdigest()==item['sha256']:
        print('Verified existing',p.name);continue
    cap=item['download_bytes']
    if shutil.disk_usage(ROOT).free<cap+item['bytes']+1024**3:
        raise RuntimeError('Insufficient space; preserve at least 1 GiB after download')
    print('Downloading official weights',p.name,flush=True)
    part=dest/(item['name']+'.download.part')
    offset=part.stat().st_size if part.exists() else 0
    if offset>cap:raise ValueError('Unexpected partial file size')
    while offset<cap:
        end=min(offset+8*1024**2,cap)-1
        for attempt in range(3):
            try:
                req=urllib.request.Request(item['url'],headers={'Range':f'bytes={offset}-{end}'})
                with urllib.request.urlopen(req,timeout=60) as r:
                    if r.status!=206 or r.headers.get('Content-Range')!=f'bytes {offset}-{end}/{cap}':
                        raise ValueError('Server did not honor the exact byte range')
                    chunk=r.read(end-offset+2)
                if len(chunk)!=end-offset+1:raise ValueError('Incomplete range')
                break
            except Exception:
                if attempt==2:raise
        with part.open('ab') as f:f.write(chunk)
        offset=end+1
    data=part.read_bytes()
    if len(data)!=cap:raise ValueError('Download size mismatch; refusing to use file')
    if item.get('zip_member'):
        with zipfile.ZipFile(io.BytesIO(data)) as z:
            info=z.getinfo(item['zip_member'])
            if info.file_size!=item['bytes']:raise ValueError('Archive member size mismatch')
            data=z.read(info)
    if hashlib.sha256(data).hexdigest()!=item['sha256']:raise ValueError('Checkpoint hash mismatch')
    p.write_bytes(data)
    part.unlink()
    print('Verified',p.name)
