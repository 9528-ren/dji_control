"""Release-only adverse geometry: low camera, nearby clutter and transparent panels."""
import os
from pathlib import Path
from tempfile import TemporaryDirectory

import cv2
import numpy as np
import torch

from .components import FILTER
from .fallback import Fallback
from .final_eval import evaluate, configure_delivery
from .final_model import OUT, WEIGHTS, TARGETS, Segmenter
from .prepare import read_cases, render_sequence
from .scene import IndoorScene


class ChallengeRoom(IndoorScene):
    def __init__(self, glass):
        super().__init__(480,270,layout="clutter")
        self.glass=glass
        self.objects.append(((.48,1.85,1.05),(.83,.055,2.10),41,"barrier",(151,187,195)))
        self.objects.append(((-.65,2.1,.21),(.55,.47,.42),25,"crate",(100,122,145)))

    def _view(self,t,camera):
        origin,basis,rays=super()._view(t,camera)
        origin[2]-=.5
        return origin,basis,rays

    def render(self,t,**kwargs):
        frame=super().render(t,**kwargs)
        if self.glass:
            # Blend only physical panel pixels. Obstacle truth retains the panel.
            # Dynamic target truth behind glass needs transmission-aware labels,
            # so this pane test deliberately uses empty-target sequences.
            objects=self.objects
            try:
                self.objects=[obj for obj in objects if obj[2]!=41]
                background=super().render(t,**kwargs)["bgr"]
            finally:
                self.objects=objects
            mask=frame["instance"]==41
            frame["bgr"][mask]=.12*frame["bgr"][mask]+.88*background[mask]
        return frame


@torch.inference_mode()
def main():
    torch.set_num_threads(2)
    cv2.setNumThreads(1)
    model=Segmenter().eval()
    model.load_state_dict(torch.load(WEIGHTS,map_location="cpu",weights_only=True))
    configure_delivery(model)
    for glass in (False,True):
        for target in TARGETS:
            name=f"{target}_{'glass_empty' if glass else 'near_obstacles'}"
            dest=OUT/"challenge_inputs"/name
            existing=OUT.parent/"indoor_final"/"challenge_inputs"/name
            if (existing/"manifest.json").is_file():
                dest=existing
            if not (dest/"manifest.json").is_file():
                dest.parent.mkdir(parents=True,exist_ok=True)
                case=dict(read_cases()["defaults"],layout="clutter",width=480,height=270,fps=12,
                          camera="translate",imaging="light_transition",seed=9207,
                          target_present=not glass,motion="turn")
                with TemporaryDirectory(dir=dest.parent) as tmp:
                    stage=Path(tmp)/"room"
                    stage.mkdir()
                    render_sequence(stage,case,name,target,ChallengeRoom(glass))
                    os.rename(stage,dest)
            evaluate(dest,model,"delivery_challenge")


if __name__=="__main__":
    main()
