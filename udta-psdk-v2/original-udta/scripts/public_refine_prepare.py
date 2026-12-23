"""Build a public-only, sequence-isolated detection round with reproducible sampling."""
from collections import Counter, defaultdict
import hashlib
import json
import os
from pathlib import Path
import random

import cv2
import numpy as np
import yaml

from scripts.public_joint_prepare import export
from scripts.refine_r2_prepare import positive_guard

ROOT = Path(__file__).resolve().parents[1]
WORK = Path(os.environ.get('UDTA_PUBLIC_REFINE_WORK','/media/stafff/data2/UDTA_training/public_refine_20261209'))
BASE = ROOT / 'output/small_hardneg_20261208_r2/prepared'
INITIAL = ROOT / 'output/field_p2_20261208/export/uav_p2.pt'
EXCLUDED_GROUPS = {'mavvid_train_44', 'mavvid_train_45'}
COMPLEX_GROUPS = {f'mavvid_train_{i}' for i in (16, 21, 25, 47, 48, 49, 50, 51)}


def read_rows(path):
    return [json.loads(line) for line in path.read_text().splitlines()]


def write_rows(path, rows):
    path.write_text(''.join(json.dumps(row)+'\n' for row in rows))


def balanced_sample(rows, count, rng):
    groups = defaultdict(list)
    for row in rows:
        groups[row['split_group']].append(row)
    for values in groups.values():
        rng.shuffle(values)
    selected = []
    while groups and len(selected) < count:
        for group in sorted(list(groups)):
            selected.append(groups[group].pop())
            if not groups[group]:
                del groups[group]
            if len(selected) == count:
                break
    return selected


def crop_row(row, side, rng, *, negative=False):
    image = cv2.imread(row['image'])
    height, width = image.shape[:2]
    cw, ch = min(side, width), min(side, height)
    if negative:
        left, top = rng.randint(0, width-cw), rng.randint(0, height-ch)
        if not positive_guard(row['boxes'], [left, top, left+cw, top+ch]):
            return None
    else:
        a, b, c, d = rng.choice(row['boxes'])
        left = max(0, min(width-cw, round((a+c-cw)/2+rng.uniform(-.2,.2)*cw)))
        top = max(0, min(height-ch, round((b+d-ch)/2+rng.uniform(-.2,.2)*ch)))
    boxes = []
    for a, b, c, d in row['boxes']:
        if min(c, left+cw) <= max(a, left) or min(d, top+ch) <= max(b, top):
            continue
        if a < left or b < top or c > left+cw or d > top+ch:
            return None
        boxes.append([a-left, b-top, c-left, d-top])
    if negative == bool(boxes):
        return None
    identity = f"{row['id']}_{'bg' if negative else 'crop'}_{side}"
    path = WORK / 'derived' / f'{identity}.jpg'
    patch = image[top:top+ch, left:left+cw]
    if patch.std() < 10:
        return None
    if not cv2.imwrite(str(path), patch, [cv2.IMWRITE_JPEG_QUALITY, 96]):
        raise OSError(path)
    return {**row, 'id':identity, 'image':str(path), 'width':cw, 'height':ch, 'boxes':boxes,
            'kind':'source_gt_excluded_background' if negative else 'native_crop',
            'parent':row['id'], 'rect':[left,top,left+cw,top+ch]}


def main():
    if WORK.exists():
        raise FileExistsError(WORK)
    WORK.mkdir(parents=True)
    (WORK/'derived').mkdir()
    rng = random.Random(20261209)
    cv2.setNumThreads(2)
    base = read_rows(BASE/'base_manifest.jsonl')
    nps = [r for r in read_rows(ROOT/'output/tiny_uav_20261208/manifest.jsonl')
           if r['source']=='NPS-Drones' and r['kind']=='native']
    for row in nps:
        row['split_group'] = 'nps_'+row['split_group']
    train_base = [r for r in base if r['split']=='train' and r['split_group'] not in EXCLUDED_GROUPS]
    mav = balanced_sample([r for r in train_base if r['source']=='MAV-VID' and r['boxes']], 1400, rng)
    halm = balanced_sample([r for r in train_base if r['source']=='Halmstad' and r['boxes']], 300, rng)
    tiny = balanced_sample([r for r in nps if r['split']=='train'], 400, rng)
    train = mav+halm+tiny
    for row in mav+tiny:
        sizes = [rng.choice((640, 960, 1280))] if row['source']=='MAV-VID' else [rng.choice((384,512,640))]
        if row['split_group'] in COMPLEX_GROUPS:
            sizes.append(384)
        for side in dict.fromkeys(sizes):
            crop = crop_row(row, side, rng)
            if crop is not None:
                train.append(crop)
    negatives = [r for r in read_rows(BASE/'negative_manifest.jsonl')
                 if r['split_group'] not in EXCLUDED_GROUPS]
    train += balanced_sample(negatives, 900, rng)
    train += balanced_sample([r for r in train_base if not r['boxes']], 120, rng)

    val_mav = balanced_sample([r for r in base if r['split']=='val' and r['source']=='MAV-VID'], 228, rng)
    val_halm = [r for r in base if r['split']=='val' and r['source']=='Halmstad']
    val_tiny = balanced_sample([r for r in nps if r['split']=='val'], 240, rng)
    validation = val_mav+val_halm+val_tiny
    for row in val_mav[::2]:
        for _ in range(12):
            crop = crop_row(row, 640, rng, negative=True)
            if crop is not None:
                validation.append(crop)
                break
    all_rows = train+validation
    groups = {s:{r['split_group'] for r in all_rows if r['split']==s} for s in ('train','val')}
    assert not groups['train'] & groups['val']
    assert len({r['id'] for r in all_rows}) == len(all_rows)
    hashes = defaultdict(set)
    for row in all_rows:
        assert row['source'] in ('MAV-VID','Halmstad','NPS-Drones')
        assert not any(token in row['image'] for token in ('UDTA_field','field_review','FRED','fred_'))
        image = cv2.imread(row['image'])
        assert image.shape[:2] == (row['height'],row['width'])
        assert all(0 <= a < c <= row['width'] and 0 <= b < d <= row['height'] for a,b,c,d in row['boxes'])
        row['image_sha256'] = hashlib.sha256(image.tobytes()).hexdigest()
        hashes[row['split']].add(row['image_sha256'])
    assert not hashes['train'] & hashes['val']
    for split in ('train','val'):
        export(WORK, [r for r in all_rows if r['split']==split], split)
    write_rows(WORK/'manifest.jsonl', all_rows)
    (WORK/'dataset/data.yaml').write_text(yaml.safe_dump(dict(path=str(WORK/'dataset'),
        train='images/train',val='images/val',names={0:'UAV'})))
    audit = dict(counts=dict(Counter(r['split'] for r in all_rows)),
        by_source=[dict(split=s,source=source,frames=count) for (s,source),count in sorted(Counter((r['split'],r['source']) for r in all_rows).items())],
        by_kind=dict(Counter(r.get('kind','native') for r in all_rows)),
        groups={s:sorted(v) for s,v in groups.items()}, exact_pixel_hash_overlap=0,
        excluded_groups=sorted(EXCLUDED_GROUPS), extra_complex_crop_groups=sorted(COMPLEX_GROUPS),
        class_mapping={0:'UAV'}, initial=str(INITIAL),initial_sha256=hashlib.sha256(INITIAL.read_bytes()).hexdigest(),
        limitations='Public-author boxes. Background crops exclude expanded author targets. Unknown unannotated objects remain a label limitation. Inherited conservative source-capture groups; no field frame used.',
        field_policy='User recordings reserved for one evaluation after weight and all parameters are frozen. They have prior historical regression exposure, so final results are scene regression evidence.')
    (WORK/'data_audit.json').write_text(json.dumps(audit,indent=2))
    (WORK/'plan.json').write_text(json.dumps(dict(confidence_grid=[.15,.25,.35,.45,.55,.65,.75,.85],
        inference='640 input. Existing automatic tiles640_border and original-pixel local refinement.',
        selection='Public validation only. Prefer P>=.90 and R>=.90, otherwise macro source F2 diagnostic. Preserve and compare unchanged prior checkpoint.',
        validation_sources=['MAV-VID','Halmstad','NPS-Drones'], independent_public='FRED outdoor and NPS test clips',
        field_policy=audit['field_policy'],temporal='Past frames only. No hard motion veto for stationary targets.',
        hardware='Desktop RTX 4060. Camera and onboard control validation pending.'),indent=2))
    print(json.dumps(audit['counts']),flush=True)


if __name__ == '__main__':
    main()
