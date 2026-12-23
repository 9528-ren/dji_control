"""Apply source-level visual QC exclusions before any second-round training."""
from pathlib import Path
from collections import Counter
import json,shutil
from scripts.refine_r2_prepare import WORK,save_label


def main():
    w=WORK;p=w/'prepared';archive=p/'pre_visual_qc';archive.mkdir(exist_ok=True)
    for name in ('base_manifest.jsonl','negative_manifest.jsonl','mosaic_manifest.jsonl','trainval_manifest.jsonl','split_audit.json'):
        if not (archive/name).exists():shutil.copy2(p/name,archive/name)
    load=lambda name:[json.loads(x) for x in (archive/name).read_text().splitlines()]
    bad_native={'mavvid_train_11'}
    bad_negative={f'mavvid_train_{i}' for i in (10,11,12,13,14,15,17,18,21,25,36,44,45,46)}
    base=[r for r in load('base_manifest.jsonl') if r['split_group'] not in bad_native]
    negative=[r for r in load('negative_manifest.jsonl') if not set(r['parent_groups'])&bad_negative]
    allowed={r['id'] for r in base+negative}
    mosaics=[r for r in load('mosaic_manifest.jsonl') if set(r['parents'])<=allowed]
    rows=base+negative+mosaics;ids={r['id'] for r in rows}
    for split in ('train','val'):
        for image in (w/'dataset/images'/split).glob('*.jpg'):
            if image.stem not in ids:
                image.unlink();(w/'dataset/labels'/split/(image.stem+'.txt')).unlink()
    for name,rr in [('base',base),('negative',negative),('mosaic',mosaics),('trainval',rows)]:
        (p/(name+'_manifest.jsonl')).write_text(''.join(json.dumps(r)+'\n' for r in rr))
    audit=json.loads((p/'split_audit.json').read_text());audit['counts']=dict(Counter(r['split'] for r in rows));audit['kinds']=dict(Counter(r['kind'] for r in rows))
    audit['visual_qc']={'quarantined_native_groups':sorted(bad_native),'reason':'Verified unlabelled parked UAVs in original source and an apparent false-positive crop. Whole source group excluded.',
      'excluded_negative_groups':sorted(bad_negative),'negative_reason':'Conservative exclusion of test-team/parked-aircraft scenes and burned-in promotional graphics from background crops.',
      'derived_parents_checked':True,'source_raw_files_modified':False}
    train_groups={r['split_group'] for r in base if r['split']=='train'};val_groups={r['split_group'] for r in base if r['split']=='val'}
    assert not train_groups&val_groups
    assert all(set(r['parent_groups'])<=train_groups for r in negative+mosaics)
    audit['native_train_groups']=len(train_groups)
    (p/'split_audit.json').write_text(json.dumps(audit,indent=2));print('VISUAL_QC_APPLIED',audit,flush=True)


if __name__=='__main__':main()
