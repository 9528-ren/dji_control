"""Acquire all numbered TIB-Net images and original VOC labels from the author share."""
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import time
import requests
from scripts.tiny_uav_fetch import WORK


def main():
    listing=json.loads(Path('/tmp/udta_tibnet_files.json').read_text())
    root=WORK/'raw/tib_net'
    selected=[r for r in listing if Path(r['path']).stem.isdigit() and 1<=int(Path(r['path']).stem)<=2850]
    def fetch(row):
        path=root/row['path']
        if path.exists():return
        path.parent.mkdir(parents=True,exist_ok=True)
        identity=row['url'].split('id=')[1]
        for attempt in range(4):
            try:
                r=requests.get('https://drive.usercontent.google.com/download',params={'id':identity,'export':'download','confirm':'t'},timeout=(15,60))
                r.raise_for_status()
                if b'html' in r.content[:70].lower():raise RuntimeError('HTML response')
                partial=path.with_suffix(path.suffix+'.part')
                partial.write_bytes(r.content)
                partial.replace(path)
                return
            except Exception:
                if attempt==3:raise
                time.sleep(2**attempt)
    with ThreadPoolExecutor(max_workers=8) as pool:
        for i,_ in enumerate(pool.map(fetch,selected)):
            if i%200==0:print('TIB_FILES',i,len(selected),flush=True)
    print('TIB_FULL_COMPLETE',flush=True)

if __name__=='__main__':main()
