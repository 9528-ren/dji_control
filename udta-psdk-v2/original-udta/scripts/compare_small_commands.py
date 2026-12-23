"""Save the exact entry points and pinned environments used in this experiment."""
from scripts.compare_small_eval import WORK


def main():
    commands='''Run from /home/stafff/my_work/UDTA.
Generated artifacts are preserved. Evaluation scripts reject existing result directories.
Archive the matching output subdirectory before an intentional rerun.

YOLO11s training, frozen public split
.venv/bin/python -m scripts.compare_small_train_yolo

COCO conversion and RTMDet configuration
.venv/bin/python -m scripts.compare_small_prepare_rtm

RTMDet-s training, isolated pinned environment
output/small_target_compare_20261208/rtm_env/bin/python -m scripts.compare_small_train_rtm

YOLO26n-P2 scale and tile ablations
.venv/bin/python -m scripts.compare_small_eval --backend yolo --weights output/small_hardneg_20261208_r2/selected/best.pt --name yolo26p2 --mode full640
.venv/bin/python -m scripts.compare_small_eval --backend yolo --weights output/small_hardneg_20261208_r2/selected/best.pt --name yolo26p2 --mode full960
.venv/bin/python -m scripts.compare_small_eval --backend yolo --weights output/small_hardneg_20261208_r2/selected/best.pt --name yolo26p2 --mode tiles640
.venv/bin/python -m scripts.compare_small_eval --backend yolo --weights output/small_hardneg_20261208_r2/selected/best.pt --name yolo26p2 --mode tiles640_border

Saved snapshot selection, all model ablations, frozen field evaluation, continuous replay and report
.venv/bin/python -m scripts.compare_small_finish

Frozen whole-video replay
Use the selected model's environment, recorded in frozen_selection.json.
.venv/bin/python -m scripts.compare_small_video
output/small_target_compare_20261208/rtm_env/bin/python -m scripts.compare_small_video

Report regeneration
.venv/bin/python -m scripts.compare_small_report

Environment for YOLO candidates
torch2.2.2+cu121, ultralytics8.4.215, numpy1.26.4, RTX4060.
Environment for RTMDet
torch2.1.2+cu121, mmcv2.1.0 official cu121/torch2.1 wheel, mmengine0.10.7, mmdet3.3.0.
Official MMDetection v3.3.0 source and model configuration are retained in the experiment directory.
Labels and split trace back to small_hardneg_20261208_r2/prepared/trainval_manifest.jsonl.
The current real-flight session is excluded from all training and model selection.
'''
    (WORK/'commands.txt').write_text(commands)


if __name__=='__main__':
    main()
