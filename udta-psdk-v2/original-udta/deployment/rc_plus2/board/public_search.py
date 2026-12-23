"""Offline public-model search. Inputs are full-image xyxy in source pixels."""
import cv2
import numpy as np
from deployment.manifold3.tensorrt_detect import onnx_session
from deployment.rc_plus2.board.guarded_uav import box_iou, suppress


class PublicSearch:
    def __init__(self, model):
        self.session = onnx_session(model, threads=1, use_cuda=False)

    def features(self, image, branches):
        height, width = image.shape[:2]
        gain = min(1., 1280/width, 960/height)
        crops, anchors, features = [], [], []
        for branch, proposals in enumerate(branches):
            for box in proposals:
                x, y, u, v, score = map(float, box)
                e = max(u-x, v-y)
                if e <= 0:
                    continue
                support = 0.
                for other, values in enumerate(branches):
                    if other == branch or not values:
                        continue
                    overlaps = box_iou([box[:4]], [b[:4] for b in values])[0]
                    support = max(support, max((b[4] for b, i in zip(values, overlaps) if i >= .35), default=0.))
                entry = dict(box=[x,y,u,v], score=score, branch=branch, support=support, extent=e*gain)
                features.append(entry)
                size = max(12, round(e*2.4))
                l = round((x+u-size)/2)
                t = round((y+v-size)/2)
                if e*gain > 96 or l < 0 or t < 0 or l+size > width or t+size > height:
                    continue
                tile = cv2.cvtColor(image[t:t+size,l:l+size], cv2.COLOR_BGR2GRAY)
                tile = cv2.resize(tile,(32,32)).astype(np.float32)
                crops.append(np.clip((tile-tile.mean())/(tile.std()+5), -3, 3))
                anchors.append((entry,l,t,size))
        if crops:
            raw = self.session.run(None, {'patch':np.stack(crops)[:,None]})[0]
            for (entry,l,t,size), (logit,x,y,w,h) in zip(anchors,raw):
                entry['prob'] = float(1/(1+np.exp(-np.clip(logit,-30,30))))
                if .04 < w < .95 and .04 < h < .95 and max(abs(x),abs(y)) < .28:
                    pred = [l+size*(.5+x-w/2),t+size*(.5+y-h/2),l+size*(.5+x+w/2),t+size*(.5+y+h/2)]
                    if box_iou([pred],[entry['box']])[0,0] >= .25:
                        entry['refined'] = list(map(float,pred))
        return features

    @staticmethod
    def rank(features, penalty, correction, agreement):
        boxes = []
        for r in features:
            # Ranking only, not a calibrated probability.
            s = r['score']
            p = r.get('prob',1.)
            score = (s+agreement*(1.-s)*r['support'])*(1.-penalty*(1.-p))
            box = r['box']
            if 'refined' in r and p >= .8:
                box = [x+(y-x)*correction for x,y in zip(box,r['refined'])]
            boxes.append(box+[score])
        return suppress(boxes,.45) if boxes else []
