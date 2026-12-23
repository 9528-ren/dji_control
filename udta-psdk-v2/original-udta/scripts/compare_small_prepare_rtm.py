"""Prepare COCO labels and a pinned MMDetection fine-tuning configuration."""
import json
from pathlib import Path
from PIL import Image

WORK = Path('/media/stafff/data2/UDTA_training/small_target_compare_20261208')
DATA = Path('/media/stafff/data2/UDTA_training/small_hardneg_20261208_r2/dataset')


def main():
    for split in ('train', 'val'):
        images, annotations = [], []
        for index, path in enumerate(sorted((DATA/'images'/split).iterdir()), 1):
            if path.suffix.lower() not in ('.jpg', '.jpeg', '.png'):
                continue
            with Image.open(path) as image:
                width, height = image.size
            images.append(dict(id=index, file_name=str(path), width=width, height=height))
            label = DATA/'labels'/split/(path.stem+'.txt')
            for row in label.read_text().splitlines():
                category, x, y, w, h = map(float, row.split())
                assert category == 0 and w > 0 and h > 0
                box = [(x-w/2)*width, (y-h/2)*height, w*width, h*height]
                annotations.append(dict(id=len(annotations)+1, image_id=index,
                                        category_id=1, bbox=box, area=box[2]*box[3], iscrowd=0))
        (WORK/f'rtm_{split}.json').write_text(json.dumps(dict(
            images=images, annotations=annotations, categories=[dict(id=1, name='UAV')])))
    base = WORK/'mmdetection-3.3.0/configs/rtmdet/rtmdet_s_8xb32-300e_coco.py'
    config = f'''_base_ = {str(base)!r}
model = dict(backbone=dict(init_cfg=None), bbox_head=dict(num_classes=1),
             test_cfg=dict(score_thr=0.05, nms=dict(type='nms', iou_threshold=0.45), max_per_img=300))
metainfo = dict(classes=('UAV',), palette=[(0, 255, 0)])
pipeline = [dict(type='LoadImageFromFile'), dict(type='LoadAnnotations', with_bbox=True),
            dict(type='RandomResize', scale=(640,640), ratio_range=(0.7,1.3), keep_ratio=True),
            dict(type='RandomCrop', crop_size=(640,640), allow_negative_crop=True),
            dict(type='RandomFlip', prob=0.5),
            dict(type='Pad', size=(640,640), pad_val=dict(img=(114,114,114))),
            dict(type='PackDetInputs')]
train_dataloader = dict(batch_size=8, num_workers=4, persistent_workers=True,
    dataset=dict(_delete_=True, type='CocoDataset', ann_file={str(WORK/'rtm_train.json')!r},
                 data_prefix=dict(img=''), metainfo=metainfo, pipeline=pipeline,
                 filter_cfg=dict(filter_empty_gt=False)))
val_dataloader = dict(batch_size=8, num_workers=4,
    dataset=dict(ann_file={str(WORK/'rtm_val.json')!r}, data_prefix=dict(img=''), metainfo=metainfo))
val_evaluator = dict(ann_file={str(WORK/'rtm_val.json')!r})
test_dataloader = val_dataloader
test_evaluator = val_evaluator
train_cfg = dict(type='EpochBasedTrainLoop', max_epochs=18, val_interval=3, dynamic_intervals=[])
optim_wrapper = dict(type='AmpOptimWrapper', loss_scale='dynamic',
    optimizer=dict(type='AdamW', lr=0.0003, weight_decay=0.0005), clip_grad=dict(max_norm=10, norm_type=2))
param_scheduler = [dict(type='LinearLR', start_factor=0.1, by_epoch=True, begin=0, end=1, convert_to_iter_based=True),
                   dict(type='CosineAnnealingLR', eta_min=0.00003, begin=1, end=18, T_max=17, by_epoch=True, convert_to_iter_based=True)]
custom_hooks = []
default_hooks = dict(checkpoint=dict(interval=3, max_keep_ckpts=6, save_best='coco/bbox_mAP'))
load_from = {str(WORK/'rtmdet_s_coco.pth')!r}
work_dir = {str(WORK/'runs/rtmdet_s')!r}
randomness = dict(seed=20261208, deterministic=True)
auto_scale_lr = dict(enable=False)
'''
    (WORK/'rtmdet_s_public.py').write_text(config)
    print('COCO datasets and fixed RTMDet configuration prepared')


if __name__ == '__main__':
    main()
