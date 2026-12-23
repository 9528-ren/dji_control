"""Download a reproducible sample from the TIB-Net authors' published file listing."""
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import re
import requests

WORK=Path('/media/stafff/data2/UDTA_training/tiny_uav_20261208')


def main():
    listing=json.loads(Path('/tmp/udta_tibnet_files.json').read_text())
    wanted={round(1+i*2849/23) for i in range(24)}
    selected=[r for r in listing if Path(r['path']).stem.isdigit() and int(Path(r['path']).stem) in wanted]
    selected+=[r for r in listing if r['path'].endswith('.docx')]
    root=WORK/'raw/tib_net'
    root.mkdir(parents=True,exist_ok=True)
    (root/'published_listing.json').write_text(json.dumps(listing,indent=2))
    def fetch(row):
        path=root/row['path']
        path.parent.mkdir(parents=True,exist_ok=True)
        if path.exists():return
        identity=row['url'].split('id=')[1]
        url='https://drive.usercontent.google.com/download'
        r=requests.get(url,params={'id':identity,'export':'download','confirm':'t'},timeout=45)
        r.raise_for_status()
        if r.content[:50].lower().find(b'html')>=0:raise RuntimeError((path,'HTML response'))
        path.write_bytes(r.content)
        print('TIB',row['path'],len(r.content),flush=True)
    with ThreadPoolExecutor(max_workers=5) as pool:list(pool.map(fetch,selected))
    print('TIB_SAMPLE_COMPLETE',flush=True)

if __name__=='__main__':main()
