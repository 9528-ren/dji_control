"""Record model provenance and verify the unchanged public/field inputs."""
import hashlib
import json
from pathlib import Path
from scripts.compare_small_eval import WORK, DATA
from scripts.compare_small_field import REVIEW


def sha(path):
    digest=hashlib.sha256()
    with path.open('rb') as source:
        for chunk in iter(lambda:source.read(1024*1024),b''):
            digest.update(chunk)
    return digest.hexdigest()


def main():
    models=[]
    for name,path,url in [
        ('yolo11s',WORK/'yolo11s.pt','https://docs.ultralytics.com/models/yolo11/'),
        ('rtmdet_s',WORK/'rtmdet_s_coco.pth','https://github.com/open-mmlab/mmdetection/tree/v3.3.0/configs/rtmdet'),
        ('yolo26p2',DATA/'selected/best.pt','https://docs.ultralytics.com/models/yolo26/')]:
        models.append(dict(name=name,path=str(path),sha256=sha(path),official_reference=url))
    counts={}
    for split in ('train','val'):
        coco=json.loads((WORK/f'rtm_{split}.json').read_text())
        assert len(coco['categories'])==1 and coco['categories'][0]['name']=='UAV'
        expected=0
        for image in coco['images']:
            label=DATA/'dataset/labels'/split/(Path(image['file_name']).stem+'.txt')
            expected+=len(label.read_text().splitlines())
        assert expected==len(coco['annotations'])
        counts[split]=dict(images=len(coco['images']),boxes=expected)
    assert counts['train']['images']==9001 and counts['val']['images']==1082
    reviews=json.loads((REVIEW/'annotations/reviews.json').read_text())
    states={state:sum(r['status']==state for r in reviews.values()) for state in ('reviewed_positive','reviewed_negative','uncertain','unreviewed')}
    assert states==dict(reviewed_positive=39,reviewed_negative=0,uncertain=1,unreviewed=0)
    result=dict(model_sources=models,public_counts=counts,field_states=states,
                public_manifest_sha256=sha(DATA/'prepared/trainval_manifest.jsonl'),
                human_review_sha256=sha(REVIEW/'annotations/reviews.json'),
                field_scope='Same flight, 72.606 seconds; existing 39 positive frames used for final scene detection scoring.',
                geometry_scope='Both oblique and same-height remain project goals; video-only samples lack synchronized relative altitude truth.')
    (WORK/'inventory_verification.json').write_text(json.dumps(result,indent=2))
    print(json.dumps(counts),states)


if __name__=='__main__':
    main()
