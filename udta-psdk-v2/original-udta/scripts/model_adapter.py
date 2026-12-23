"""Isolate each upstream project in its own process (they all use `lib`)."""
import importlib
import sys
from pathlib import Path
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[1]
CONFIGS = {
    'LETrack': ('letrack', 'baseline_WOCE'),
    'SGLATrack': ('sglatrack', 'deit_distilled'),
    'AVTrack': ('avtrack', 'deit_tiny_patch16_224'),
}

def create_tracker(name):
    import torch
    if not torch.cuda.is_available():
        raise RuntimeError('Official adapters require CUDA. Run outside GPU-isolating sandbox.')
    torch.set_num_threads(2)
    repo = ROOT / 'third_party' / name
    module, config = CONFIGS[name]
    checkpoint = ROOT / 'models' / (name + '.pth.tar')
    if not checkpoint.exists():
        raise FileNotFoundError(f'Official trained weights missing: {checkpoint}')
    sys.path.insert(0, str(repo))
    conf = importlib.import_module(f'lib.config.{module}.config')
    conf.update_config_from_file(str(repo / 'experiments' / module / (config + '.yaml')))
    cfg = conf.cfg
    params = SimpleNamespace(cfg=cfg, checkpoint=str(checkpoint), debug=0,
        save_all_boxes=False, template_factor=cfg.TEST.TEMPLATE_FACTOR,
        template_size=cfg.TEST.TEMPLATE_SIZE, search_factor=cfg.TEST.SEARCH_FACTOR,
        search_size=cfg.TEST.SEARCH_SIZE)
    cls = importlib.import_module(f'lib.test.tracker.{module}').get_tracker_class()
    return cls(params, 'uav123')

if __name__ == '__main__':
    import numpy as np
    import torch
    t = create_tracker(sys.argv[1])
    image = np.full((360, 640, 3), 180, np.uint8)
    image[150:170, 300:340] = 30
    t.initialize(image, {'init_bbox': [300, 150, 40, 20]})
    print(t.track(image))
    torch.cuda.synchronize()
