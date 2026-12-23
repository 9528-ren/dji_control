"""Create inference-only copies while retaining original training snapshots."""
import argparse
from pathlib import Path


def main(path,backend):
    import torch
    if backend=='yolo':
        from ultralytics.utils.torch_utils import strip_optimizer
        strip_optimizer(path)
        return
    checkpoint=torch.load(path,map_location='cpu')
    compact={k:checkpoint[k] for k in ('state_dict','meta') if k in checkpoint}
    torch.save(compact,path)


if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('--path',type=Path,required=True);parser.add_argument('--backend',required=True)
    args=parser.parse_args();main(args.path,args.backend)
