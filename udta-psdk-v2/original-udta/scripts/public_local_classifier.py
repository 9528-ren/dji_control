"""Adapt the published GLAD appearance classifier using public training captures."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import random
import shutil

import cv2
import numpy as np
import torch
from torch.utils.data import DataLoader, TensorDataset

from scripts.public_refine_prepare import WORK, INITIAL, read_rows, balanced_sample


def appearance_model():
    path = WORK/'vendor/glad/Functions.py'
    spec = importlib.util.spec_from_file_location('udta_glad_appearance', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.Net()


def patch_rect(box, width, height):
    a,b,c,d = box[:4]
    side = max(16, round(1.5*max(c-a,d-b)))
    cw,ch = min(width,side),min(height,side)
    left = max(0,min(width-cw,round((a+c-cw)/2)))
    top = max(0,min(height-ch,round((b+d-ch)/2)))
    return left,top,left+cw,top+ch


def patch_tensor(image, rect):
    a,b,c,d = rect
    patch = cv2.resize(image[b:d,a:c],(32,32))
    # Preserve the author's BGR ToTensor preprocessing.
    return torch.from_numpy(np.ascontiguousarray(patch.transpose(2,0,1))).float()/255


class AppearanceClassifier:
    def __init__(self):
        self.model = appearance_model().to('cuda:0')
        self.model.load_state_dict(torch.load(WORK/'local_classifier.pt',map_location='cpu',weights_only=True),strict=True)
        self.model.eval()

    @torch.inference_mode()
    def scores(self, image, boxes):
        if not boxes:
            return []
        height,width = image.shape[:2]
        batch = torch.stack([patch_tensor(image,patch_rect(box,width,height)) for box in boxes]).to('cuda:0')
        return self.model(batch).softmax(1)[:,1].cpu().tolist()


def main(vendor):
    target = WORK/'vendor/glad'
    target.mkdir(parents=True,exist_ok=True)
    for name in ('Functions.py','README.md'):
        shutil.copy2(vendor/name,target/name)
    source_weights=vendor/'weights/Net_best.pth'
    if not source_weights.exists():
        source_weights=vendor/'Net_best.pth'
    shutil.copy2(source_weights,target/'Net_best.pth')
    if (WORK/'local_classifier.pt').exists():
        raise FileExistsError(WORK/'local_classifier.pt')
    torch.manual_seed(20261209)
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    rng = random.Random(20261209)
    rows = [r for r in read_rows(WORK/'manifest.jsonl') if r['split']=='train']
    positives = balanced_sample([r for r in rows if r['boxes']],1800,rng)
    negatives = [r for r in rows if not r['boxes']]
    inputs,labels,provenance = [],[],[]
    for row in positives:
        image = cv2.imread(row['image'])
        rect = patch_rect(rng.choice(row['boxes']),row['width'],row['height'])
        inputs.append(patch_tensor(image,rect));labels.append(1)
        provenance.append(dict(id=row['id'],source=row['source'],group=row['split_group'],rect=rect,label=1))
    # Mine only public, source-annotation-negative images. Detector silence is never a label.
    from scripts.field_p2_evaluate import Detector
    detector = Detector(INITIAL,640)
    for row in negatives:
        image = cv2.imread(row['image'])
        boxes = sorted(detector.predict(image),key=lambda b:b[4],reverse=True)[:2]
        side = min(row['width'],row['height'],rng.choice((32,48,64,96,128)))
        left,top = rng.randint(0,row['width']-side),rng.randint(0,row['height']-side)
        rects = [patch_rect(box,row['width'],row['height']) for box in boxes]
        rects.append((left,top,left+side,top+side))
        for rect in rects:
            inputs.append(patch_tensor(image,rect));labels.append(0)
            provenance.append(dict(id=row['id'],source=row['source'],group=row['split_group'],rect=rect,label=0))
    del detector
    torch.cuda.empty_cache()
    model = appearance_model().to('cuda:0')
    model.load_state_dict(torch.load(target/'Net_best.pth',map_location='cpu',weights_only=True),strict=True)
    loader = DataLoader(TensorDataset(torch.stack(inputs),torch.tensor(labels)),batch_size=128,
                        shuffle=True,generator=torch.Generator().manual_seed(20261209))
    optimizer = torch.optim.AdamW(model.parameters(),lr=.0002,weight_decay=.0001)
    counts = np.bincount(labels,minlength=2)
    criterion = torch.nn.CrossEntropyLoss(weight=torch.tensor(len(labels)/(2*counts),dtype=torch.float32,device='cuda:0'))
    history = []
    for epoch in range(5):
        model.train();losses=[]
        for images,truth in loader:
            images,truth = images.to('cuda:0'),truth.to('cuda:0')
            if rng.random()<.5:
                images = images.flip(-1)
            images = (images*rng.uniform(.85,1.15)).clamp(0,1)
            optimizer.zero_grad(set_to_none=True)
            loss = criterion(model(images),truth)
            loss.backward();optimizer.step();losses.append(float(loss.detach()))
        history.append(dict(epoch=epoch+1,training_loss=float(np.mean(losses))))
    torch.save(model.cpu().state_dict(),WORK/'local_classifier.pt')
    (WORK/'classifier_manifest.jsonl').write_text(''.join(json.dumps(r)+'\n' for r in provenance))
    (WORK/'classifier_training.json').write_text(json.dumps(dict(history=history,counts=counts.tolist(),
        initial_sha256=hashlib.sha256((target/'Net_best.pth').read_bytes()).hexdigest(),
        output_sha256=hashlib.sha256((WORK/'local_classifier.pt').read_bytes()).hexdigest(),
        input='32x32 BGR float0..1, proposal context1.5. Positive class1.',
        source='GLAD Net architecture and initialization, author repository ab9fd85e60c3f4cb61d79ea8ecd19d9362f5b380',
        policy='Public training groups only. Final operating point chosen on public detection validation.',
        negative_truth='Author non-UAV images and GT-excluded crops. Unannotated targets remain a limitation.'),indent=2))
    print('LOCAL_CLASSIFIER_TRAINED',counts.tolist(),flush=True)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--vendor',type=Path,required=True)
    main(parser.parse_args().vendor)
