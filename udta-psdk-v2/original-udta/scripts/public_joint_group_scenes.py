"""Conservatively unite visually repeated source captures before splitting."""
import json
from pathlib import Path
from collections import defaultdict
import cv2,numpy as np


def main():
    w=Path('/media/stafff/data2/UDTA_training/public_joint_20261208')
    rows=[json.loads(x) for x in (w/'prepared/trainval_manifest.jsonl').read_text().splitlines()]
    parent={r['capture_group']:r['capture_group'] for r in rows}
    def root(g):
        while parent[g]!=g:parent[g]=parent[parent[g]];g=parent[g]
        return g
    buckets=defaultdict(list);cache={};edges=[]
    def thumb(i):
        if i not in cache:
            cache[i]=cv2.resize(cv2.imread(rows[i]['image'],0),(96,96)).astype(np.float32)
        return cache[i]
    for i,r in enumerate(rows):
        p=int(r['phash'],16)
        candidates=set(j for bit in range(4) for j in buckets[(bit,(p>>(16*bit))&65535)])
        for j in candidates:
            other=rows[j];a,b=root(r['capture_group']),root(other['capture_group'])
            if a==b or r['source']!=other['source']:continue
            if abs(r['width']/r['height']-other['width']/other['height'])>.01:continue
            if (p^int(other['phash'],16)).bit_count()>4:continue
            x,y=thumb(i),thumb(j)
            if min(x.std(),y.std())<12:continue
            mae=float(np.abs(x-y).mean())
            if mae<3:
                parent[max(a,b)]=min(a,b)
                edges.append(dict(a=r['id'],b=other['id'],groups=[a,b],mae=mae))
        for bit in range(4):buckets[(bit,(p>>(16*bit))&65535)].append(i)
    components=defaultdict(list)
    for group in parent:components[root(group)].append(group)
    result=dict(rule='All source groups compared before splitting; pHash Hamming<=4, same aspect, 96x96 gray MAE<3, std>=12; conservative capture grouping even if target positions differ',
                edges=edges,components=dict(components))
    (w/'prepared/background_group_edges.json').write_text(json.dumps(result,indent=2))
    print(json.dumps(result,indent=2))


if __name__=='__main__':cv2.setNumThreads(2);main()
