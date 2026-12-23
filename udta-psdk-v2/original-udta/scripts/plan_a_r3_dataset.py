"""Reviewed wide-camera frames -> isolated R3 development and validation datasets."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import shutil
import tempfile

import cv2
import yaml

ROOT = Path(__file__).resolve().parents[1]
MANIFEST = ROOT / 'output/vision_0247/manifest.json'


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def validate(rows):
    flights, sites, frames, pixels = {}, {}, set(), {}
    for row in rows:
        run, leader, group = row['run_id'], row['leader'], row['group']
        if leader not in ('M4E','M400') or not re.fullmatch(r'[DV][0-9]{2}',group):
            raise ValueError('Only D/V development manifests allowed. Keep blind flights separate.')
        split = 'train' if group.startswith('D') else 'val'
        if not run or not row['site'].strip() or not row['source_id'] or not row['reviewer']:
            raise ValueError('Missing provenance')
        if row['camera']!='wide_1x' or row['reviewed'] is not True:
            raise ValueError('Only reviewed wide frames')
        info = (leader,group,row['site'])
        if flights.setdefault(run, info)!=info:
            raise ValueError('Conflicting run assignment')
        for key in [('site',row['site'].strip().casefold()),('recording',row['source_id'])]:
            if sites.setdefault(key,split)!=split:
                raise ValueError('Group leakage')
        key = (row['source_id'],row['seq'])
        if key in frames or type(key[1])!=int or key[1]<0:
            raise ValueError('Duplicate or invalid source frame')
        frames.add(key)
        path=Path(row['image'])
        if digest(path)!=row['sha256']:
            raise ValueError('Image checksum mismatch')
        image=cv2.imread(str(path))
        if image is None or image.shape!=(960,1280,3):
            raise ValueError('Expected 1280x960 working canvas')
        pixel_hash=hashlib.sha256(image.tobytes()).hexdigest()
        if pixels.setdefault(pixel_hash,split)!=split:
            raise ValueError('Duplicate pixels across splits')
        l,t,r,b=row['content_box']
        if not (0<=l<r<=1280 and 0<=t<b<=960) or any(type(x)!=int for x in (l,t,r,b)):
            raise ValueError('Invalid content area')
        boxes=row['boxes']
        if not isinstance(boxes,list) or row['state']!=('visible' if boxes else 'empty'):
            raise ValueError('Resolve unknown, occluded or unreviewed scenes first')
        for x,y,u,v in boxes:
            if not (l<=x<u<=r and t<=y<v<=b):
                raise ValueError('Box outside active image')
        yield split,row,image


def patches(image,row):
    l,t,r,b=row['content_box']
    boxes=row['boxes']
    yield 'global',image,boxes
    # Mirror detector tiling and selected-window scale, never label a cut target as background.
    rects=set()
    for size in (320,480,640):
        s=min(size,r-l,b-t)
        centers=[((x+u)/2,(y+v)/2) for x,y,u,v in boxes] or [((l+r)/2,(t+b)/2)]
        for cx,cy in centers:
            rects.add((max(l,min(r-s,round(cx-s/2))),max(t,min(b-s,round(cy-s/2))),s))
    if min(r-l,b-t)>=640:
        for x in (l,(l+r-640)//2,r-640):
            for y in (t,b-640):
                rects.add((x,y,640))
    for index,(a,c,s) in enumerate(sorted(rects)):
        labels=[]
        for x,y,u,v in boxes:
            if min(u,a+s)<=max(x,a) or min(v,c+s)<=max(y,c):
                continue
            if x<a or y<c or u>a+s or v>c+s:
                break
            labels.append([x-a,y-c,u-a,v-c])
        else:
            yield str(index),image[c:c+s,a:a+s],labels


def prepare(manifest,dest):
    dest=dest.resolve()
    if dest.exists():
        raise FileExistsError(dest)
    dest.parent.mkdir(parents=True,exist_ok=True)
    counts=Counter()
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        out=Path(tmp)/'dataset'
        for split in ['train','val']:
            for kind in ['images','labels']:
                (out/kind/split).mkdir(parents=True)
        shutil.copyfile(manifest,out/'source.jsonl')
        with (out/'source.jsonl').open() as src,(out/'index.jsonl').open('w') as log:
            for i,(split,row,image) in enumerate(validate(map(json.loads,src))):
                counts[f"{split}/{row['leader']}/{row['state']}"]+=1
                for name,im,boxes in patches(image,row):
                    stem=f'f{i:07d}_{name}'
                    h,w=im.shape[:2]
                    path=out/'images'/split/(stem+'.png')
                    label=out/'labels'/split/(stem+'.txt')
                    if not cv2.imwrite(str(path),im):
                        raise OSError(path)
                    label.write_text(''.join(f'0 {(a+c)/(2*w):.9f} {(b+d)/(2*h):.9f} {(c-a)/w:.9f} {(d-b)/h:.9f}\n' for a,b,c,d in boxes))
                    print(json.dumps(dict(split=split,stem=stem,source_line=i+1,image=digest(path),label=digest(label))),file=log)
        for split in ['train','val']:
            if not any(counts[f'{split}/{m}/visible'] for m in ('M4E','M400')):
                raise ValueError('Missing positive examples in '+split)
        (out/'data.yaml').write_text(yaml.safe_dump(dict(path=str(dest),train='images/train',val='images/val',names={0:'UAV'})))
        (out/'audit.json').write_text(json.dumps(dict(counts=counts,hashes={k:digest(out/k) for k in ['index.jsonl','data.yaml','source.jsonl']}),indent=2))
        out.rename(dest)


def check(dest):
    audit=json.loads((dest/'audit.json').read_text())
    if set(audit['hashes']) != {'index.jsonl','data.yaml','source.jsonl'}:
        raise ValueError('Incomplete audit')
    for k,h in audit['hashes'].items():
        if digest(dest/k)!=h:
            raise ValueError('Changed '+k)
    counts=Counter()
    with (dest/'source.jsonl').open() as src:
        for row in map(json.loads,src):
            split='train' if row['group'].startswith('D') else 'val'
            counts[f"{split}/{row['leader']}/{row['state']}"]+=1
    if dict(counts)!=audit['counts']:
        raise ValueError('Incorrect audit counts')
    expected=set()
    for row in map(json.loads,(dest/'index.jsonl').read_text().splitlines()):
        for kind,suffix in [('image','.png'),('label','.txt')]:
            file=dest/(kind+'s')/row['split']/(row['stem']+suffix)
            if digest(file)!=row[kind]:
                raise ValueError('Changed '+str(file))
            expected.add(file)
    actual={p for folder in ('images','labels') for p in (dest/folder).rglob('*') if p.is_file() and p.suffix!='.cache'}
    if actual!=expected or yaml.safe_load((dest/'data.yaml').read_text())['path']!=str(dest.resolve()):
        raise ValueError('Unexpected samples or moved dataset')
    return audit


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('dataset',type=Path)
    parser.add_argument('--prepare',type=Path)
    args=parser.parse_args()
    if args.prepare:
        prepare(args.prepare,args.dataset)
    print(json.dumps(check(args.dataset),indent=2))
