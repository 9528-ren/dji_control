"""The frozen R3 UAV detector. Uses only OpenCV, NumPy and board ONNX runtime."""
import hashlib
import json

import cv2
import numpy as np

from deployment.manifold3.tensorrt_detect import OnnxCpu, decode, prepare

LOW = .005
PRIMARY_PROPOSAL_FLOOR = .05
STRONG_SUPPORT = .07
SUPPORT_IOU = .4

def box_iou(a, b):
    a, b = np.asarray(a, float).reshape(-1, 4), np.asarray(b, float).reshape(-1, 4)
    overlap = np.maximum(0, np.minimum(a[:, None, 2:], b[None, :, 2:])-np.maximum(a[:, None, :2], b[None, :, :2])).prod(2)
    area = lambda x: np.maximum(0, x[:, 2:]-x[:, :2]).prod(1)
    return overlap / np.maximum(1e-9, area(a)[:, None]+area(b)[None, :]-overlap)


def source_canvas(image, truths):
    h,w=image.shape[:2]
    gain=min(1280/w,960/h)
    nw,nh=round(w*gain),round(h*gain)
    left,top=(1280-nw)//2,(960-nh)//2
    canvas=np.zeros((960,1280,3),np.uint8)
    canvas[top:top+nh,left:left+nw]=cv2.resize(image,(nw,nh),interpolation=cv2.INTER_LINEAR)
    boxes=[[x1*gain+left,y1*gain+top,x2*gain+left,y2*gain+top] for x1,y1,x2,y2 in truths]
    return canvas,boxes,(left,top,left+nw,top+nh)


def positions(length, tile):
    if length <= tile:
        return [0]
    values = list(range(0, length-tile+1, round(tile*.8)))
    return sorted(set(values+[length-tile]))


def balanced_positions(length):
    regular=positions(length,640)
    if len(regular)<=2:
        return regular
    return [round((length-640)*index/(len(regular)-1)) for index in range(len(regular))]


def capture(detector, image, layout):
    height,width=image.shape[:2]
    gain=min(1.,1280/width)
    frame=cv2.resize(image,(round(width*gain),round(height*gain)))
    fh,fw=frame.shape[:2]
    g=min(1280/width,960/height)
    canvas,_,(left,top,_,_)=source_canvas(image,[])
    grid=positions if layout=="standard" else lambda length,_:balanced_positions(length)
    crops=[(x,y,frame[y:y+640,x:x+640]) for y in grid(fh,640) for x in grid(fw,640)]
    full,*near=detector.predict_batch([canvas]+[crop for _,_,crop in crops])
    main=[[(a-left)/g,(b-top)/g,(c-left)/g,(d-top)/g,s] for a,b,c,d,s in full]
    views=[dict(location=None,accepted=main,rejected=[])]
    for (x,y,crop),boxes in zip(crops,near):
        h,w=crop.shape[:2]
        accepted,rejected=[],[]
        for a,b,c,d,s in boxes:
            mapped=[(a+x)/gain,(b+y)/gain,(c+x)/gain,(d+y)/gain,s]
            border=((x>0 and a<2) or (y>0 and b<2) or (x+w<fw and c>w-2) or (y+h<fh and d>h-2))
            (rejected if border else accepted).append(mapped)
        views.append(dict(location=[x,y,x+w,y+h],accepted=accepted,rejected=rejected))
    return views


def suppress(boxes, iou):
    if not boxes:
        return []
    array=np.asarray(boxes)
    eligible=np.argsort(-array[:,4],kind="stable")
    kept=[]
    while len(eligible):
        first,*rest=eligible
        kept.append(boxes[first])
        if not rest:
            break
        rest=np.asarray(rest)
        eligible=rest[box_iou(array[[first],:4],array[rest,:4])[0]<iou]
    return kept


def apply_profile(views, profile):
    _,_,floor,iou=profile
    return suppress([box for v in views for box in v["accepted"] if box[4]>=floor],iou)


def needs_auxiliary(primary, configuration):
    return not primary or any(b[4]<configuration["weak_limit"] for b in primary)


def agreement(a, b):
    if not a or not b:
        return np.zeros(len(a),dtype=bool)
    return (box_iou([p[:4] for p in a],[p[:4] for p in b])>=SUPPORT_IOU).any(axis=1)


def guarded_boxes(primary, near, all_one, configuration, edge=()):
    if primary:
        near_at_support=[b for b in near if b[4]>=STRONG_SUPPORT]
        corroborated=agreement(primary,near_at_support)
        return [box for box,supported in zip(primary,corroborated)
                if box[4]>=configuration["weak_limit"] or supported]
    eligible=[box for box in near if box[4]>=configuration["rescue_threshold"]]
    if configuration["cross_head_rescue"]:
        corroborated=agreement(eligible,all_one)
        eligible=[box for box,supported in zip(eligible,corroborated)
                  if supported or box[4]>=configuration["primary_threshold"]]
    if configuration.get("recover_border_pair"):
        boundary=[box for box in edge if box[4]>=PRIMARY_PROPOSAL_FLOOR]
        weaker=[box for box in near if PRIMARY_PROPOSAL_FLOOR<=box[4]<configuration["rescue_threshold"]]
        verified=agreement(weaker,boundary)
        eligible=suppress(eligible+[box for box,ok in zip(weaker,verified) if ok],.45)
    return eligible


def remove_score_imbalanced_overlaps(boxes):
    kept=[]
    for box in sorted(boxes,key=lambda b:b[4],reverse=True):
        stronger=[other[:4] for other in kept if other[4]>=2*box[4]]
        if not stronger or (box_iou([box[:4]],stronger)[0]<.35).all():
            kept.append(box)
    return kept


def guarded_inference(primary, secondary, image, configuration, trace=None):
    views=capture(primary,image,"standard")
    boxes=apply_profile(views,("one","standard",PRIMARY_PROPOSAL_FLOOR,.45))
    accepted=[b for b in boxes if b[4]>=configuration["primary_threshold"]]
    called=needs_auxiliary(accepted,configuration)
    count=len(views)
    if trace is not None:
        trace["primary_views"] = views
    if called:
        fallback=capture(secondary,image,"standard")
        auxiliary=apply_profile(fallback,("many","standard",LOW,.45))
        all_one=[box for view in views for key in ("accepted","rejected") for box in view[key]]
        edge=[box for view in views for box in view["rejected"]]
        result=guarded_boxes(accepted,auxiliary,all_one,configuration,edge)
        count+=len(fallback)
        if trace is not None:
            trace["auxiliary_views"] = fallback
    else:
        result=accepted
    if configuration.get("score_imbalanced_dedup"):
        result=remove_score_imbalanced_overlaps(result)
    return result,count,called


class OnnxViews:
    def __init__(self, weight, use_cuda):
        self.network = OnnxCpu(weight, use_cuda=use_cuda)
        if (self.network.height, self.network.width) != (640, 640):
            raise ValueError("R3 guard expects static 640x640 inputs")

    def predict_classes(self, image):
        ready, ratio, left, top = prepare(image, 640, 640)
        return decode(self.network.infer(ready), LOW, ratio, left, top, image.shape)

    def predict_batch(self, images):
        return [[row[:5] for row in self.predict_classes(image) if row[5] == 0]
                for image in images]


class PatchVerifier:
    """Public-data local classifier. The crop must have real image context."""
    def __init__(self, path, spec):
        from deployment.manifold3.tensorrt_detect import onnx_session
        if hashlib.sha256(path.read_bytes()).hexdigest()!=spec["sha256"]:
            raise ValueError("Patch verifier ONNX hash mismatch")
        self.session=onnx_session(path,threads=1,use_cuda=False)
        self.threshold=float(spec["joint_threshold"])
        if not .5 <= self.threshold <= 1:
            raise ValueError("Invalid patch acceptance threshold")

    def scores(self, frame, content_box, boxes, indices):
        left,top,right,bottom=map(int,content_box)
        patches=[]
        keys=[]
        for i in indices:
            a,b,c,d=boxes[i][:4]
            extent=max(c-a,d-b)
            if extent>64 or min(c-a,d-b)<3:
                continue
            side=max(8,round(2*extent))
            x,y=round((a+c-side)/2),round((b+d-side)/2)
            if x<left or y<top or x+side>right or y+side>bottom:
                continue
            tile=cv2.cvtColor(frame[y:y+side,x:x+side],cv2.COLOR_BGR2GRAY)
            patch=cv2.resize(tile,(32,32)).astype(np.float32)
            patches.append(np.clip((patch-patch.mean())/(patch.std()+5),-3,3))
            keys.append(i)
        if not patches:
            return {}
        logits=self.session.run(None,{'patch':np.stack(patches)[:,None]})[0]
        return dict(zip(keys,(1/(1+np.exp(np.clip(logits[:,0]-logits[:,1],-50,50)))).tolist()))


class GuardedUav:
    def __init__(self, manifest, use_cuda):
        self.profile = json.loads(manifest.read_text())
        spec=self.profile.get("patch_verifier")
        self.patch_verifier=PatchVerifier(manifest.parent/spec["name"],spec) if spec else None
        self.config = self.profile["configuration"]
        self.heads = []
        for key in ("primary", "secondary"):
            file = manifest.parent / self.profile[key]["name"]
            if hashlib.sha256(file.read_bytes()).hexdigest() != self.profile[key]["sha256"]:
                raise ValueError(f"R3 {key} ONNX hash mismatch")
            self.heads.append(OnnxViews(file, use_cuda))
        self.verifier=None
        specification=self.profile.get("verifier")
        if specification:
            file=manifest.parent/specification["name"]
            if hashlib.sha256(file.read_bytes()).hexdigest()!=specification["sha256"]:
                raise ValueError("Public verifier ONNX hash mismatch")
            self.verifier=OnnxViews(file,use_cuda)

    def verify_candidates(self, frame, content_box, boxes):
        specification=self.profile.get("verifier",{})
        threshold=specification.get("threshold",.25)
        verifier=getattr(self,"verifier",None)
        if verifier is None:
            return [],dict(ready=False,reason="public_verifier_unavailable",checks=[])
        left,top,right,bottom=map(int,content_box)
        checked,accepted=[],[]
        # Bound acquisition latency. Unchecked proposals remain available for
        # manual inspection; a budget miss is never evidence of background.
        budget=max(0,int(specification.get("max_candidates",4)))
        ranked=sorted(range(len(boxes)),key=lambda i:-boxes[i][4])[:budget]
        patch=getattr(self,"patch_verifier",None)
        patch_scores=patch.scores(frame,content_box,boxes,ranked) if patch else {}
        eligible=set(ranked)
        scene=None
        for index,box in enumerate(boxes):
            if index not in eligible:
                checked.append(dict(box=box,auto_confirmed=False,reason="verification_budget",evidence=[]))
                continue
            a,b,c,d,score=box
            evidence=[]
            passed=index in patch_scores and score*patch_scores[index]>=patch.threshold
            # Preserve both legacy views for small objects. When the 4x
            # context already spans 512 pixels, spend the duplicate call
            # on a tighter view. Never run the same clipped square twice.
            extent=max(c-a,d-b)
            wide=max(256,round(4*extent))
            second=512 if wide<512 else max(256,round(2*extent))
            # Reserve one extra close-up for the highest-ranked proposal.
            # A weak secondary background box must not consume a third pass.
            sizes=[second,wide] if extent >= 128 else [wide,second]
            if ranked and index==ranked[0]:
                if extent < 64:
                    sizes.append(max(96,round(4*extent)))
                elif extent >= 128 and score >= .60:
                    sizes.append(round(1.5*extent))
            sides=dict.fromkeys(min(size,right-left,bottom-top) for size in sizes)
            for side in (() if passed else sides):
                x=max(left,min(right-side,round((a+c-side)/2)))
                y=max(top,min(bottom-side,round((b+d-side)/2)))
                nearby=verifier.predict_batch([frame[y:y+side,x:x+side]])[0]
                mapped=[[u+x,v+y,r+x,s+y,p] for u,v,r,s,p in nearby]
                support=[p for p in mapped if box_iou([box[:4]],[p[:4]])[0,0]>=.35]
                strongest=max((p[4] for p in support),default=0.)
                evidence.append(dict(roi=[x,y,x+side,y+side],support=strongest,boxes=mapped))
                if strongest>=threshold:
                    passed=True
                    break
            # A tight crop can hide the wings of a larger aircraft. Check the
            # full canvas once, retaining competing classes for diagnostics.
            conflict=None
            if (passed and extent < 128) or (not passed and score >= .60):
                if scene is None:
                    scene=verifier.predict_classes(frame)
                matching=[row for row in scene if box_iou([box[:4]],[row[:4]])[0,0]>=.35]
                conflict=max((row for row in matching if int(row[5]) in (1,2,3) and row[4]>=.50),
                             key=lambda row:row[4], default=None)
                if conflict is not None:
                    passed=False
                elif any(row[5]==0 and row[4]>=threshold for row in matching):
                    passed=True
            if passed:
                accepted.append(box)
            checked.append(dict(box=box,auto_confirmed=passed,evidence=evidence,
                                patch_score=patch_scores.get(index),scene_conflict=conflict))
        return accepted,dict(ready=True,threshold=threshold,checks=checked,scene=scene)

    def detect(self, frame, content_box):
        x, y, right, bottom = content_box
        trace = {}
        boxes, views, rescue = guarded_inference(*self.heads, frame[y:bottom, x:right], self.config, trace)
        # Image pyramid: the model is biased toward small silhouettes. A large
        # telephoto target can fall outside that learned scale range. Test one
        # fixed 1/3 view on empty searches and large/partial proposals.
        # It remains a proposal; independent/manual confirmation is unchanged.
        if not boxes or any(max(c-a,d-b)>=160 for a,b,c,d,_ in boxes):
            contextual, context = self._context_view(frame[y:bottom, x:right])
            views += context['views']
            trace['small_context'] = context
            if not boxes:
                boxes=contextual
            else:
                # Do not seed a partial native-scale box and immediately switch
                # to a much larger context-scale box after selection. Replace
                # only a weak partial proposal fully covered by a stronger
                # context proposal, before the user inspects/confirms it.
                replacements=[];kept=[]
                for box in boxes:
                    a,b,c,d,score=box
                    area=max(1.,(c-a)*(d-b))
                    covering=[v for v in contextual if v[4]>score and
                              max(0,min(c,v[2])-max(a,v[0]))*max(0,min(d,v[3])-max(b,v[1]))/area>=.8]
                    if score<self.config['weak_limit'] and covering:
                        replacements.append(max(covering,key=lambda v:v[4]))
                    else:kept.append(box)
                boxes=suppress(kept+replacements,.45)
                trace['context_replaced_partial']=len(replacements)
        mapped = [[a + x, b + y, c + x, d + y, score] for a, b, c, d, score in boxes]
        return mapped, {"views": views, "fallback": rescue, "raw_active_area": trace}

    def detect_selected(self, frame, content_box, previous_box, window=None):
        if window is not None:
            return self._selected_at_window(frame, content_box, previous_box, window)
        if max(previous_box[2:]) >= 160:
            left,top,right,bottom=map(int,content_box)
            boxes,context=self._context_view(frame[top:bottom,left:right])
            mapped=[[a+left,b+top,c+left,d+top,s] for a,b,c,d,s in boxes]
            x,y,w,h=previous_box
            nearby=[b for b in mapped if box_iou([[x,y,x+w,y+h]],[b[:4]])[0,0]>=.1
                    and abs(np.log((b[2]-b[0])/w)-np.log((b[3]-b[1])/h))<=.54
                    and abs(np.log((b[2]-b[0])/w)+np.log((b[3]-b[1])/h))<=1.2]
            if nearby:
                return nearby,dict(mode='selected_context',views=context['views'],attempts=[context])
        attempts, total = [], 0
        if max(previous_box[2:]) >= 160:
            total += context["views"]
        seen = set()
        for size in (320, 480, 640):
            side = min(max(size, round(4*max(previous_box[2:]))),
                       content_box[2]-content_box[0], content_box[3]-content_box[1])
            if side in seen:
                continue
            seen.add(side)
            boxes, trace = self._selected_at_window(frame, content_box, previous_box, size)
            attempts.append(trace)
            total += trace["views"]
            if boxes:
                break
        if not boxes and max(previous_box[2:]) >= 160 and min(
                x-left, y-top, right-x-w, bottom-y-h) <= 2:
            # Partial silhouettes at a physical frame edge can extend slightly
            # into padding. Only the visible intersection may enter association.
            clipped = self._edge_view(frame[top:bottom,left:right])
            total += 1
            attempts.append(dict(mode="edge",views=1,candidates=len(clipped)))
            if len(clipped)==1:
                a,b,c,d,s=clipped[0]
                candidate=[a+left,b+top,c+left,d+top,s]
                if box_iou([[x,y,x+w,y+h]],[candidate[:4]])[0,0] >= .5:
                    return [candidate],dict(mode="edge_confirmation",views=total,attempts=attempts)
            # Partial context evidence is review-only. Never send a clipped
            # candidate to the selected tracker or change its confirmation time.
            pair=context.get("partial",[])
            if len(pair)==2 and all(len(group)==1 for group in pair):
                first,second=pair[0][0],pair[1][0]
                a,b,c,d,s=first
                hint=[a+left,b+top,c+left,d+top,s]
                if (box_iou([first[:4]],[second[:4]])[0,0]>=.75
                        and box_iou([[x,y,x+w,y+h]],[hint[:4]])[0,0]>=.60):
                    return [],dict(mode="partial_review",views=total,attempts=attempts,partial_hint=hint)
        return boxes, dict(mode="selected_roi", views=total, attempts=attempts,
                           fallback=any(t.get("fallback") for t in attempts))

    def _edge_view(self, image):
        h,w=image.shape[:2]
        nw,nh=round(w/4),round(h/4)
        left,top=(w-nw)//2,(h-nh)//2
        canvas=np.zeros_like(image)
        canvas[top:top+nh,left:left+nw]=cv2.resize(image,(nw,nh))
        result=[]
        for a,b,c,d,score in self.heads[0].predict_batch([canvas])[0]:
            if score < max(.25,self.config["primary_threshold"]):
                continue
            x,y=max(a,left),max(b,top)
            u,v=min(c,left+nw),min(d,top+nh)
            if u<=x or v<=y or (u-x)*(v-y)<.8*(c-a)*(d-b):
                continue
            result.append([(x-left)*w/nw,(y-top)*h/nh,(u-left)*w/nw,(v-top)*h/nh,score])
        return suppress(result,.45)

    def _context_view(self, image):
        h,w=image.shape[:2]
        nw,nh=round(w/3),round(h/3)
        left,top=(w-nw)//2,(h-nh)//2
        canvas=np.zeros_like(image)
        canvas[top:top+nh,left:left+nw]=cv2.resize(image,(nw,nh),interpolation=cv2.INTER_LINEAR)
        sx,sy=nw/w,nh/h
        partial = []
        def predict(head):
            predictions=head.predict_batch([canvas])[0]
            clipped=[]
            for a,b,c,d,score in predictions:
                if score < self.config["primary_threshold"] or c<=a or d<=b:
                    continue
                x,y,u,v=max(a,left),max(b,top),min(c,left+nw),min(d,top+nh)
                if u<=x or v<=y or (x,y,u,v)==(a,b,c,d):
                    continue
                if (u-x)*(v-y)>=.8*(c-a)*(d-b):
                    clipped.append([(x-left)/sx,(y-top)/sy,(u-left)/sx,(v-top)/sy,score])
            partial.append(suppress(clipped,.45))
            return [[(a-left)/sx,(b-top)/sy,(c-left)/sx,(d-top)/sy,s]
                    for a,b,c,d,s in predictions
                    if left<=a<c<=left+nw and top<=b<d<=top+nh]
        one=predict(self.heads[0])
        main=suppress([b for b in one if b[4]>=self.config['primary_threshold']],.45)
        fallback=needs_auxiliary(main,self.config)
        many=predict(self.heads[1]) if fallback else []
        boxes=guarded_boxes(main,suppress(many,.45),one,self.config) if fallback else main
        return boxes,dict(mode='small_context',scale=[sx,sy],views=2 if fallback else 1,
                          fallback=fallback,primary=one,secondary=many,partial=partial)

    def _selected_at_window(self, frame, content_box, previous_box, window):
        """Recheck the selected region on the current image, without a full tile search.

        The seed is the last verified tracker box, never a ground-truth annotation.
        Coordinates returned below remain in the original preview coordinate system.
        """
        left, top, right, bottom = map(int, content_box)
        x, y, width, height = previous_box
        side = min(max(int(window), round(4 * max(width, height))), right-left, bottom-top)
        if side < 16 or width <= 0 or height <= 0:
            return [], {"views": 0, "mode": "selected_roi", "reason": "invalid_roi"}
        x0 = max(left, min(right-side, round(x + width/2 - side/2)))
        y0 = max(top, min(bottom-side, round(y + height/2 - side/2)))
        crop = frame[y0:y0+side, x0:x0+side]
        traces = {}

        def predictions(head, name):
            accepted, rejected = [], []
            for row in head.predict_batch([crop])[0]:
                a, b, c, d, score = row
                # Internal crop edges can produce partial objects. The physical
                # image edges are handled separately by tracking/flight envelopes.
                clipped = ((x0 > left and a < 2) or (y0 > top and b < 2)
                           or (x0+side < right and c > side-2)
                           or (y0+side < bottom and d > side-2))
                (rejected if clipped else accepted).append(row)
            traces[name] = dict(accepted=accepted, rejected=rejected)
            return accepted

        one = predictions(self.heads[0], "primary")
        main = suppress([b for b in one if b[4] >= self.config["primary_threshold"]], .45)
        fallback = needs_auxiliary(main, self.config)
        result = main
        if fallback:
            many = suppress(predictions(self.heads[1], "secondary"), .45)
            result = guarded_boxes(main, many, one, self.config)
        if self.config.get("score_imbalanced_dedup"):
            result = remove_score_imbalanced_overlaps(result)
        mapped = [[a+x0, b+y0, c+x0, d+y0, score] for a,b,c,d,score in result]
        return mapped, dict(mode="selected_roi", views=2 if fallback else 1, fallback=fallback,
                            roi=[x0,y0,x0+side,y0+side], raw_roi=traces)
