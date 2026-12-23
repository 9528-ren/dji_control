"""Fetch selected official NPS video members with HTTP range reads and CRC checking."""
from concurrent.futures import ThreadPoolExecutor
import io
import json
from pathlib import Path
import struct
import time
import zipfile
import requests

WORK=Path('/media/stafff/data2/UDTA_training/tiny_uav_20261208')
URL='https://www.datadepot.rcac.purdue.edu/bouman/data/uav/Videos.zip'
SIZE=2035637654

class RemoteZip(io.RawIOBase):
    def __init__(self):self.position=0
    def seekable(self):return True
    def seek(self,offset,whence=0):
        self.position=offset if whence==0 else self.position+offset if whence==1 else SIZE+offset
        return self.position
    def tell(self):return self.position
    def read(self,size=-1):
        if size<0:size=SIZE-self.position
        if size<=0:return b''
        end=min(SIZE,self.position+size)-1
        for attempt in range(3):
            try:
                r=requests.get(URL,headers={'Range':f'bytes={self.position}-{end}','Accept-Encoding':'identity'},timeout=(20,120))
                r.raise_for_status()
                assert r.status_code==206 and len(r.content)==end-self.position+1,(r.status_code,len(r.content),size)
                self.position=end+1
                return r.content
            except Exception:
                if attempt==2:raise
                time.sleep(2)


def main():
    folder=WORK/'raw/nps/videos'
    folder.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(RemoteZip()) as z:
        listing=[dict(name=i.filename,size=i.file_size,compressed=i.compress_size) for i in z.infolist()]
    (WORK/'raw/nps/archive_members.json').write_text(json.dumps(listing,indent=2))
    videos=[r for r in listing if r['name'].lower().endswith(('.mov','.mp4','.avi')) and '__MACOSX' not in r['name']]
    print('ARCHIVE',len(videos),videos[:3],flush=True)
    # Complete videos, spread through the original release. No prediction used to select.
    wanted={1,3,5,7,10,13,17,20,24,28,32,36,40,44,48,50}
    def fetch(row):
        import re
        number=int(re.search(r'Clip_(\d+)',row['name'],re.I).group(1))
        if number not in wanted:return
        destination=folder/Path(row['name']).name
        if destination.exists() and destination.stat().st_size==row['size']:return
        with zipfile.ZipFile(RemoteZip()) as z:
            data=z.read(row['name'])
        partial=destination.with_suffix(destination.suffix+'.part')
        partial.write_bytes(data)
        partial.replace(destination)
        print('VIDEO_COMPLETE',number,len(data),flush=True)
    with ThreadPoolExecutor(max_workers=6) as pool:
        list(pool.map(fetch,videos))
    print('NPS_SUBSET_COMPLETE',flush=True)

if __name__=='__main__':main()
