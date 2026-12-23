"""Prepare the preselected new FRED cohort; never use it in training/selection."""
from pathlib import Path
from collections import defaultdict
import json,hashlib
import cv2
from scripts.refine_r2_prepare import WORK,save_label
from scripts.public_joint_prepare import fingerprint,clip


def main():
    w=WORK;selection=json.loads((w/'sources/fred_selection.json').read_text());rows=[]
    for entry in selection['sequences']:
        seq=Path(entry['path']).stem;folder=w/'raw/fred_rgb'/seq;meta=json.loads((folder/'canonical_manifest.json').read_text())
        labels=defaultdict(list)
        for line in (folder/'coordinates_rgb.txt').read_text().splitlines():
            stamp,values=line.split(':',1);parts=values.strip().split(',',5)
            if len(parts)!=6:raise ValueError(line)
            labels[round(float(stamp)*1e6)].append((list(map(float,parts[:4])),int(float(parts[4])),parts[5].strip()))
        for item in meta['frames']:
            path=folder/item['file'];image=cv2.imread(str(path));assert image is not None;h,width=image.shape[:2]
            stamp=float(item['annotation_timestamp']);truth=labels[round(stamp*1e6)];boxes=[clip(b,width,h) for b,_,_ in truth]
            if any(b is None for b in boxes):continue
            r=dict(id=f"fred_r2_{seq}_{item['frame_index']:06d}",source='FRED',split='test',sequence_id=seq,split_group='fred_'+seq,capture_group='fred_'+seq,
                   frame_index=item['frame_index'],timestamp_s=stamp,image=str(path),width=width,height=h,boxes=boxes,
                   target_ids=[i for _,i,_ in truth],target_models=[s for _,_,s in truth],original_member=item['file'],
                   annotation_policy='Author RGB coordinates; absent RGB timestamp treated as no annotated UAV. Not human-confirmed field truth.')
            fingerprint(r);rows.append(r);save_label(w,r)
    known={r['decoded_sha256'] for r in map(json.loads,(w/'prepared/base_manifest.jsonl').read_text().splitlines())}
    assert not any(r['decoded_sha256'] in known for r in rows)
    (w/'prepared/test_manifest.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in rows))
    (w/'prepared/test_audit.json').write_text(json.dumps(dict(images=len(rows),target_boxes=sum(len(r['boxes']) for r in rows),
        negative_by_source_annotations=sum(not r['boxes'] for r in rows),sequences=sorted({r['sequence_id'] for r in rows}),
        prior_sequences=selection['previously_evaluated_ids'],exact_native_training_overlaps=0,scope='New preselected 8 author test sequences, fixed middle12 seconds; not full benchmark',
        limitations='Same FRED collection as earlier diagnostic, though different sequences. RGB darkness/occlusion and tight source boxes remain uncertain; no model-dependent GT edits.'),indent=2))
    print('R2_FRED_PREPARED',len(rows),flush=True)


if __name__=='__main__':cv2.setNumThreads(2);main()
