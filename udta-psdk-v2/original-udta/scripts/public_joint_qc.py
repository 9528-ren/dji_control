"""Audit public-data split isolation and bounded crop/near-duplicate candidates."""
from collections import defaultdict,Counter
import argparse,json
from pathlib import Path
import cv2
import numpy as np


def main(work):
    cv2.setNumThreads(2)
    rows=[]
    for name in ('trainval_manifest.jsonl','test_manifest.jsonl'):
        rows.extend(json.loads(x) for x in (work/'prepared'/name).read_text().splitlines())
    groups=defaultdict(set);hashes=defaultdict(list);bands=defaultdict(list);candidates=[]
    for i,r in enumerate(rows):
        groups[r['split_group']].add(r['split']);hashes[r['decoded_sha256']].append(r)
        p=int(r['phash'],16)
        if len(bands[(0,p&65535)])<1000:
            for bit in range(4):bands[(bit,(p>>(16*bit))&65535)].append(i)
    def thumbnail(row,fraction=1.):
        image=cv2.imread(row['image'],cv2.IMREAD_GRAYSCALE)
        if fraction<1:
            h,w=image.shape;y=round(h*(1-fraction)/2);x=round(w*(1-fraction)/2)
            image=image[y:h-y,x:w-x]
        return cv2.resize(image,(96,96)).astype(float)
    # Full-image pHash candidates from all four bands, verified using normalized pixel error.
    cache={}
    def cached(index,fraction=1.):
        key=(index,fraction)
        if key not in cache:cache[key]=thumbnail(rows[index],fraction).astype(np.float32)
        return cache[key]
    for i,r in enumerate(rows):
        p=int(r['phash'],16)
        other=set(j for bit in range(4) for j in bands[(bit,(p>>(16*bit))&65535)] if j<i and rows[j]['split']!=r['split'])
        for j in other:
            s=rows[j]
            if (p^int(s['phash'],16)).bit_count()>4:continue
            a=cached(i);b=cached(j)
            if min(a.std(),b.std())<12:continue
            checks=[(1.,float(np.mean(abs(a-b))))]
            # Explicit same-view central crop checks among image-hash candidates.
            for f in (.5,.65):
                checks.extend([(f,float(np.mean(abs(cached(i,f)-b)))),(-f,float(np.mean(abs(a-cached(j,f)))))])
            best=min(checks,key=lambda x:x[1])
            if best[1]<3:candidates.append(dict(a=r['id'],b=s['id'],crop_fraction=best[0],mae=best[1]))
        if i%2000==0:print('QC',i,'/',len(rows),flush=True)
    stats=[]
    for source,split in sorted({(r['source'],r['split']) for r in rows}):
        rr=[r for r in rows if (r['source'],r['split'])==(source,split)]
        wh=np.array([[b[2]-b[0],b[3]-b[1]] for r in rr for b in set(map(tuple,r['boxes']))])
        stats.append(dict(source=source,split=split,images=len(rr),negative_images=sum(not r['boxes'] for r in rr),
                          unique_boxes=len(wh),original_wh_percentiles=np.percentile(wh,[10,50,90],axis=0).tolist() if len(wh) else [],
                          sequences=len({r['sequence_id'] for r in rr}),groups=len({r['split_group'] for r in rr})))
    overlaps=[{'ids':[r['id'] for r in rr]} for rr in hashes.values() if len({r['split'] for r in rr})>1]
    leaks={k:list(v) for k,v in groups.items() if len(v)>1}
    report=dict(stats=stats,cross_split_group_leaks=leaks,cross_split_exact_image_overlaps=overlaps,
                cross_split_near_or_central_crop_candidates=candidates,
                limitation='pHash candidate generation can miss arbitrary crops, compression changes and undocumented source-video reuse. Same original sequences stay together; author provenance also checked.')
    (work/'prepared/quality_audit.json').write_text(json.dumps(report,indent=2))
    if overlaps or leaks or candidates:raise ValueError('Cross-split candidates require review before evaluation')
    print('QUALITY_AUDIT_COMPLETE',flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work',type=Path,default=Path('/media/stafff/data2/UDTA_training/public_joint_20261208'))
    main(parser.parse_args().work)
