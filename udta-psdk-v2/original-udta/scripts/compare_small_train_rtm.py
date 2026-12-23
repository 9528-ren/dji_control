"""Run RTMDet training with the separately pinned MMDetection environment."""
import json
from pathlib import Path
import time

WORK=Path('/media/stafff/data2/UDTA_training/small_target_compare_20261208')


def main():
    import torch
    from mmengine.config import Config
    from mmengine.runner import Runner
    from mmdet.utils import register_all_modules
    torch.set_num_threads(8)
    register_all_modules()
    config=Config.fromfile(str(WORK/'rtmdet_s_public.py'))
    runner=Runner.from_cfg(config)
    assert len(runner.train_dataloader.dataset)==9001
    assert len(runner.val_dataloader.dataset)==1082
    start=time.time()
    runner.train()
    (WORK/'rtmdet_complete.json').write_text(json.dumps(dict(duration_s=time.time()-start,
        hardware=torch.cuda.get_device_name(0),torch=torch.__version__)))


if __name__=='__main__':
    main()
