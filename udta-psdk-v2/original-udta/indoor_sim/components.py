"""Learn an RGB component quality filter from separate randomized calibration images."""
import cv2
import numpy as np
import torch

from .final_model import OUT, WEIGHTS, Segmenter, sample

FILTER = OUT / "components.xml"


def components(logits):
    probs = torch.softmax(logits,0).numpy()
    labels = probs.argmax(0).astype(np.uint8)
    for cls in range(1,7):
        count,ids,stats,_ = cv2.connectedComponentsWithStats((labels==cls).astype(np.uint8))
        for i in range(1,count):
            x,y,w,h,n = map(int,stats[i])
            if n<2:
                continue
            window=np.s_[y:y+h,x:x+w]
            mask=ids[window]==i
            confidence=probs[cls][window][mask]
            features=[cls,w,h,n/(w*h),confidence.mean(),confidence.max(),confidence.std(),
                      min(x,labels.shape[1]-x-w)==0,min(y,labels.shape[0]-y-h)==0]
            yield cls,window,mask,features


def filter_mask(logits,forest):
    labels=np.zeros(logits.shape[1:],np.uint8)
    parts=list(components(logits))
    if parts:
        features=np.asarray([part[-1] for part in parts],np.float32)
        votes=forest.predict(features)[1].ravel()
        for (cls,window,mask,_),keep in zip(parts,votes):
            if keep:
                labels[window][mask]=cls
    return labels


@torch.inference_mode()
def calibrate():
    if FILTER.is_file():
        return
    torch.set_num_threads(2)
    cv2.setRNGSeed(4071)
    rng=np.random.default_rng(4071)
    model=Segmenter().eval()
    model.load_state_dict(torch.load(WEIGHTS,map_location="cpu",weights_only=True))
    features,labels=[],[]
    for i in range(420):
        image,truth=sample(rng,10000+i)
        logits=model(torch.from_numpy(image).permute(2,0,1)[None].float()/255)[0]
        for cls,window,mask,values in components(logits):
            actual=truth[window]==cls
            good=np.count_nonzero(actual & mask)
            labels.append(int(good >= .55*mask.sum() and good >= .4*actual.sum()))
            features.append(values)
    forest=cv2.ml.RTrees_create()
    forest.setMaxDepth(12)
    forest.setMinSampleCount(8)
    forest.setTermCriteria((cv2.TERM_CRITERIA_MAX_ITER,60,0))
    forest.train(np.asarray(features,np.float32),cv2.ml.ROW_SAMPLE,np.asarray(labels,np.int32))
    temp=FILTER.with_name("components.tmp.xml")
    forest.save(str(temp))
    temp.replace(FILTER)
    print(f"Calibrated on {len(labels)} components",flush=True)


if __name__=="__main__":
    calibrate()
