"""Isolate low detection scores, tile seams and duplicate boxes on development frames."""

import argparse
import json
import math
from pathlib import Path
import random
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import positions
from scripts.field_adapt_data import PREVIOUS as PUBLIC, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_eval import measure, rank, score
from scripts.field_adapt_scale import BatchDetector, MICROBATCH, PREVIOUS as R1, WORK as R2, frame_rows, measure_choice, verify_plan
from scripts.field_adapt_scale_data import extra_rows
from scripts.public_joint_eval import box_iou, source_canvas

WORK = R2.with_name("field_adapt_20261209_r3")
LOW = .005
PROFILES = {
    "reference": ("one", "standard", .05, .45),
    "low_floor": ("one", "standard", LOW, .45),
    "low_floor_nms35": ("one", "standard", LOW, .35),
    "balanced": ("one", "balanced", LOW, .45),
    "balanced_nms35": ("one", "balanced", LOW, .35),
    "many": ("many", "standard", LOW, .45),
    "many_balanced": ("many", "balanced", LOW, .45),
}
EXTRA_PROFILES = {
    "many_nms35": ("many", "standard", LOW, .35),
    "many_balanced_nms35": ("many", "balanced", LOW, .35),
}


class CandidateDetector(BatchDetector):
    def __init__(self, weights, head):
        super().__init__(weights,640)
        self.head=head

    def predict_batch(self, views):
        boxes=[]
        for offset in range(0,len(views),MICROBATCH):
            results=self.model.predict(views[offset:offset+MICROBATCH],imgsz=640,
                conf=LOW,iou=.45,device=0,rect=False,verbose=False,max_det=300,nms=self.head=="many")
            for result in results:
                rows=result.boxes.data.cpu().numpy()
                boxes.append(rows[rows[:,5]==0,:5].tolist())
        assert bool(self.model.predictor.model.end2end)==(self.head=="one")
        return boxes


def initial():
    frozen=read_json(R2/"freeze.json")["choice"]
    assert frozen["recipe"]=="tiles1280"
    checkpoint=Path(frozen["weight"])
    assert sha(checkpoint)==frozen["weight_sha256"]
    return checkpoint,frozen["threshold"]


def development():
    return sorted(frame_rows("validation")+extra_rows(R2,"validation"),key=lambda row:(row["source"],row["frame"]))


def begin(work):
    verify_plan(R2)
    checkpoint,threshold=initial()
    work.mkdir(parents=True,exist_ok=True)
    plan=dict(weight=str(checkpoint),weight_sha256=sha(checkpoint),previous_threshold=threshold,
              r2_freeze=sha(R2/"freeze.json"),split=sha(R1/"split_lock.json"),
              locked_labels=sha(R1/"review/evaluation.json"),dev_labels=sha(R2/"review/extra_reviews.json"),
              intended_scope="Existing same-flight development only for model/threshold selection; prior 28-frame regression retained.",
              candidate_floor=LOW,matching_iou=.5)
    path=work/"plan.json"
    if path.exists():
        assert read_json(path)==plan
    else:
        write_json(path,plan)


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
    for (x,y,crop),boxes in zip(crops,near,strict=True):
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


def run_bank(work, name, weights, rows, profiles):
    path=work/f"{name}.jsonl"
    fingerprint=sha(weights)
    if path.exists():
        saved=read_jsonl(path)
        assert len(saved)==len(rows)
        assert all(a["id"]==b["id"] and a["truth"]==b["truth"] and a["image"]==b["image"] for a,b in zip(saved,rows))
        assert all(a["weights_sha256"]==fingerprint and a["profiles"]==profiles for a in saved)
        return saved
    heads={value[0] for value in profiles.values()}
    detectors={head:CandidateDetector(weights,head) for head in sorted(heads)}
    zeros=[np.zeros((640,640,3),dtype=np.uint8)]*MICROBATCH
    for detector in detectors.values():
        for _ in range(2):
            detector.predict_batch(zeros)
    output=[]
    part=path.with_suffix(".partial")
    with part.open("w") as stream:
        for row in rows:
            image=cv2.imread(row["image"])
            if image is None:
                raise FileNotFoundError(row["image"])
            banks={}
            variants={}
            for label,profile in profiles.items():
                head,layout,_,_=profile
                key=f"{head}/{layout}"
                if key not in banks:
                    views,ms=measure(lambda:capture(detectors[head],image,layout))
                    banks[key]=dict(views=views,ms=ms)
                view_set=banks[key]
                start=perf_counter()
                boxes=apply_profile(view_set["views"],profile)
                variants[label]=dict(boxes=boxes,ms=view_set["ms"]+(perf_counter()-start)*1000,
                                     views=len(view_set["views"]))
            result={**row,"predictions":variants,"weights_sha256":fingerprint,"profiles":profiles,"raw":banks}
            stream.write(json.dumps(result)+"\n")
            output.append(result)
    part.replace(path)
    del detectors
    torch.cuda.empty_cache()
    print("CAPTURED",name,len(output),flush=True)
    return output


def serial_profiles(profiles):
    return {k:list(v) for k,v in profiles.items()}


def pick_threshold(rows, name, minimum):
    scores={minimum}
    all_scores=[]
    for row in rows:
        boxes=row["predictions"][name]["boxes"]
        all_scores.extend(b[4] for b in boxes)
        if boxes and row["truth"]:
            overlaps=box_iou(row["truth"],[b[:4] for b in boxes])
            for index in np.flatnonzero(overlaps.max(axis=0)>=.5):
                value=boxes[index][4]
                scores.update((value,math.nextafter(value,1.)))
    selected=max(sorted(scores),key=lambda cutoff:rank(score(rows,name,cutoff)))
    lower=max((s for s in all_scores if s<selected),default=minimum)
    upper=min((s for s in all_scores if s>=selected),default=1.)
    threshold=max(minimum,(lower+upper)/2)
    return threshold,measure_choice(rows,name,threshold)


def baseline_check(rows, threshold):
    stable={r["id"]:r for r in read_jsonl(R2/"predictions/validation_dense_last.jsonl")}
    same=[]
    for row in rows:
        expected=[b for b in stable[row["id"]]["predictions"]["tiles1280"]["boxes"] if b[4]>=threshold]
        actual=[b for b in row["predictions"]["reference"]["boxes"] if b[4]>=threshold]
        same.append(dict(id=row["id"],matching=len(expected)==len(actual) and bool(np.allclose(expected,actual,rtol=0,atol=.01))))
    return same


def probe(work):
    begin(work)
    weights,threshold=initial()
    choices=serial_profiles(PROFILES)
    rows=run_bank(work,"development_start",weights,development(),choices)
    checks=baseline_check(rows,threshold)
    results={}
    for name,profile in choices.items():
        cutoff,metrics=pick_threshold(rows,name,profile[2])
        results[name]=dict(profile=profile,threshold=cutoff,metrics=metrics,
                            same_threshold=measure_choice(rows,name,threshold))
    write_json(work/"probe.json",dict(results=results,reference_checked=checks,initial_threshold=threshold))
    print("DEV_PROBE",[(name,case["metrics"]["tp"],case["metrics"]["fp"],case["metrics"]["fn"],
                        round(case["threshold"],4)) for name,case in results.items()],flush=True)


def extend_profiles(rows, profiles):
    enriched=[]
    for row in rows:
        predictions=row["predictions"].copy()
        for name,profile in profiles.items():
            entry=row["raw"][f"{profile[0]}/{profile[1]}"]
            start=perf_counter()
            boxes=apply_profile(entry["views"],profile)
            predictions[name]=dict(boxes=boxes,ms=entry["ms"]+(perf_counter()-start)*1000,views=len(entry["views"]))
        enriched.append({**row,"predictions":predictions})
    return enriched


def public_challenge(work):
    path=work/"public_challenge.json"
    rows=[r for r in read_jsonl(PUBLIC/"manifest.jsonl") if r["split"]=="val"]
    if path.exists():
        ids=read_json(path)
        by_id={row["id"]:row for row in rows}
        selected=[by_id[identifier] for identifier in ids]
    else:
        random.Random(20261209).shuffle(rows)
        selected=[]
        for group in ("many","empty"):
            take=[r for r in rows if (len(r["boxes"])>1 if group=="many" else not r["boxes"])]
            counted={}
            for row in take:
                group_id=row.get("capture_group") or row.get("split_group") or (row["source"],row.get("sequence_id",row["id"]))
                if counted.get(group_id,0)>=3:
                    continue
                counted[group_id]=counted.get(group_id,0)+1
                selected.append(row)
                if sum(counted.values())==24:
                    break
        write_json(path,[row["id"] for row in selected])
    return [{**row,"truth":row["boxes"],"review":{"ignore":[]}} for row in selected]


def compare_public(work, case, kinds):
    head,layout,floor,_=case["profile"]
    weights=Path(case["weight"])
    assert sha(weights)==case["weight_sha256"]
    profiles={"nms45":[head,layout,floor,.45],"nms35":[head,layout,floor,.35]}
    combined=run_bank(work,f"public_{case['model']}_{head}_{layout}_{floor:g}",weights,
                      public_challenge(work),profiles)
    return {label:{name:measure_choice([row for row in combined if check(row)],name,case["threshold"])
                   for name in profiles} for label,check in kinds.items()}


def freeze(work):
    from scripts.field_adapt_edge_train import tower_development

    begin(work)
    destination=work/"freeze.json"
    if destination.exists():
        raise FileExistsError(destination)
    weights,_=initial()
    training=read_json(work/"training_complete.json")
    for path,digest in training["weights"].items():
        assert sha(Path(path))==digest
    chosen_models={"starting":weights,**{Path(p).stem:Path(p) for p in training["weights"]}}
    choices=serial_profiles({**PROFILES,**EXTRA_PROFILES})
    base_profiles=serial_profiles(PROFILES)
    towers=tower_development(work)
    dev=development()
    all_cases=[]
    for model,weight in chosen_models.items():
        if model=="starting":
            positives=run_bank(work,"development_start",weight,dev,base_profiles)
            negatives=run_bank(work,"tower_start",weight,towers,base_profiles)
            positives,negatives=(extend_profiles(bank,serial_profiles(EXTRA_PROFILES))
                                 for bank in (positives,negatives))
        else:
            positives=run_bank(work,f"development_{model}",weight,dev,choices)
            negatives=run_bank(work,f"tower_{model}",weight,towers,choices)
        for key,profile in choices.items():
            threshold,combined=pick_threshold(positives+negatives,key,profile[2])
            field=measure_choice(positives,key,threshold)
            tower=measure_choice(negatives,key,threshold)
            all_cases.append(dict(model=model,weight=str(weight),weight_sha256=sha(weight),recipe=key,profile=profile,
                                  threshold=threshold,combined=combined,field=field,tower=tower))

    def order(case):
        return rank(case["combined"]), rank(case["field"]), case["profile"][3]==.45, -case["field"]["median_ms"]

    kinds={"multiple_uav":lambda row:len(row["truth"])>1,"background":lambda row:not row["truth"]}
    checked={}

    def checked_selection(cases):
        for candidate in sorted(cases,key=order,reverse=True):
            if candidate["profile"][3]==.45:
                return candidate
            key=f"{candidate['model']}/{candidate['recipe']}"
            if key not in checked:
                public=compare_public(work,candidate,kinds)
                checked[key]=public
            matched=checked[key]["multiple_uav"]
            if matched["nms35"]["tp"]>=matched["nms45"]["tp"]:
                return candidate
        raise RuntimeError("No valid detection profile")

    choice=checked_selection(all_cases)
    trained=checked_selection([case for case in all_cases if case["model"]!="starting"])
    unchanged=checked_selection([case for case in all_cases if case["model"]=="starting"])
    public=compare_public(work,choice,kinds)
    write_json(destination,dict(choice=choice,trained_choice=trained,starting_choice=unchanged,candidates=all_cases,
        public_selected=public,public_nms_guards=checked,plan_sha256=sha(work/"plan.json"),
        negative_review_sha256=sha(work/"review/pylon_review.json"),
        scope="Choose on 30 development images plus 14 reviewed tower background crops. "
              "NMS .35 must retain at least as many annotated public multi-UAV targets as .45 at identical settings."))
    for label,case in (("FROZEN",choice),("TRAINED",trained),("STARTING",unchanged)):
        print(label,case["model"],case["recipe"],case["threshold"],
              [(key,case[key]["tp"],case[key]["fp"],case[key]["fn"]) for key in ("field","tower","combined")],flush=True)


def regression(work):
    begin(work)
    frozen=read_json(work/"freeze.json")
    assert frozen["plan_sha256"]==sha(work/"plan.json")
    assert frozen["negative_review_sha256"]==sha(work/"review/pylon_review.json")
    prior=read_json(R2/"regression.json")
    assert prior["labels_sha256"]==sha(R1/"review/evaluation.json")
    assert prior["frozen_sha256"]==sha(R2/"freeze.json")
    frame_list=frame_rows("evaluation")
    weight,_=initial()
    selected=frozen["choice"]
    compare=[("selected",selected)]
    if selected["model"]=="starting":
        compare.append(("tower_trained",frozen["trained_choice"]))
    else:
        compare.append(("same_config_previous_weight",{**selected,"model":"starting",
                        "weight":str(weight),"weight_sha256":sha(weight)}))
    results={"previous":prior["results"]["iteration"]}
    for name,case in compare:
        model=Path(case["weight"])
        assert sha(model)==case["weight_sha256"]
        bank=run_bank(work,f"regression_{name}",model,frame_list,{case["recipe"]:case["profile"]})
        results[name]={**case,"metrics":measure_choice(bank,case["recipe"],case["threshold"])}
    write_json(work/"regression.json",dict(results=results,labels_sha256=prior["labels_sha256"],
        frozen_sha256=sha(work/"freeze.json"),hardware=torch.cuda.get_device_name(),
        scope="Same 28 previously reviewed frames. The development clips and tower crops selected all parameters beforehand."))
    print("REGRESSION",[(name,v["metrics"]["tp"],v["metrics"]["fp"],v["metrics"]["fn"])
                        for name,v in results.items()],flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("probe","freeze","regression"),default="probe")
    options=parser.parse_args()
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    {"probe":probe,"freeze":freeze,"regression":regression}[options.stage](options.work)
