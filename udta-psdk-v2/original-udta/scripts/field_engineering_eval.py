"""Select a public-trained UAV perception profile using public development footage."""

import argparse
from collections import Counter, defaultdict
import json
import math
import os
from pathlib import Path
from time import perf_counter

os.environ["YOLO_AUTOINSTALL"] = "false"

import cv2
import numpy as np
import torch
from ultralytics import YOLO

from scripts.compare_small_eval import positions
from scripts.field_adapt_data import ROOT, WORK as FIELD_REVIEW, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_edge import suppress
from scripts.field_adapt_eval import ignored, measure, merge_retained
from scripts.field_adapt_scale import combine_scales, frame_rows
from scripts.public_joint_eval import box_iou, match, source_canvas

DATA = Path("/media/stafff/data2")
TRAIN = DATA/"UDTA_training"
WORK = DATA/"UDTA_validation/field_engineering_20261209"
PUBLIC = TRAIN/"public_refine_20261209/manifest.jsonl"
FRED_DEVELOPMENT = TRAIN/"public_joint_20261208/prepared/test_manifest.jsonl"
FRED_HOLDOUT = TRAIN/"small_hardneg_20261208_r2/prepared/test_manifest.jsonl"
FOG = DATA/"UDTA_validation/field_external_20261209/manifest.json"
BOARD_MODEL = ROOT/"output/deployment/field_vision_models/uav_field.onnx"
BOARD_PERSON = ROOT/"output/field_retrieval_20261208/models/person.onnx"
BOARD_PROFILE = ("archive_onnx",640,640,1280,"board_canvas")
FLOOR = .02
MODELS = {
    "stock_s":ROOT/"output/off_the_shelf_20261208/yolo26s-drone-1280.pt",
    "public_s_p2":TRAIN/"public_refine_20261209/runs/balanced_p2/weights/best.pt",
    "public_n_p2":TRAIN/"small_hardneg_20261208_r2/runs/refine_r2/weights/best.pt",
}
PROFILES = {
    "stock_s_square1280": ("stock_s",1280,1280,1280,"full"),
    "stock_s_rect1280": ("stock_s",736,1280,1280,"full"),
    "stock_s_rect960": ("stock_s",544,960,1280,"full"),
    "public_s_full640": ("public_s_p2",640,640,1280,"full"),
    "public_s_full1280": ("public_s_p2",736,1280,1280,"full"),
    "public_s_tile1280": ("public_s_p2",640,640,1280,"tile"),
    "public_s_tile1920": ("public_s_p2",640,640,1920,"tile"),
    "public_n_full640": ("public_n_p2",640,640,1280,"full"),
    "public_n_full1280": ("public_n_p2",736,1280,1280,"full"),
    "public_n_tile1280": ("public_n_p2",640,640,1280,"tile"),
    "public_n_tile1920": ("public_n_p2",640,640,1920,"tile"),
}
EXPERIMENTS = {
    "public_s_lowlight1280": ("public_s_p2",736,1280,1280,"lowlight"),
    "public_n_zoom1280": ("public_n_p2",640,640,1280,"zoom"),
    "stock_s_zoom1280": ("stock_s",640,640,1280,"zoom"),
    "stock_s_zoom1920": ("stock_s",640,640,1920,"zoom"),
}
FUSIONS = {
    "s_full_tile": ("public_s_full1280","public_s_tile1280"),
    "n_full_zoom": ("public_n_full1280","public_n_zoom1280"),
    "dual_full": ("public_s_full1280","public_n_full1280"),
    "s_exposure": ("public_s_full1280","public_s_lowlight1280"),
}


def choose_even(rows, count):
    rows=sorted(rows,key=lambda r:(r.get("frame_index") if r.get("frame_index") is not None else -1,r["id"]))
    indices=np.rint(np.linspace(0,len(rows)-1,min(len(rows),count))).astype(int)
    return [rows[i] for i in indices]


def groups(rows, positive_split=False):
    buckets=defaultdict(list)
    for row in rows:
        key=(row["source"],row.get("capture_group") or row.get("split_group") or row.get("sequence_id",row["id"]))
        if positive_split:
            key+=("positive" if row["boxes"] else "negative",)
        buckets[key].append(row)
    return buckets


def eval_row(row, domain):
    return {**row,"truth":row["boxes"],"domain":domain}


def verify_public_weights():
    stages={}
    for name in ("public_joint_20261208","field_p2_20261208","public_refine_20261209","small_hardneg_20261208_r2"):
        root=TRAIN/name
        manifest=root/"manifest.jsonl"
        if not manifest.exists():
            manifest=root/"prepared/trainval_manifest.jsonl"
        rows=read_jsonl(manifest)
        counts=Counter(r["source"] for r in rows if r["split"]=="train")
        assert not any("/UDTA_field/" in r["image"] or r["source"].startswith("DJI_202612") for r in rows)
        metadata=root/"training_parameters.json"
        if metadata.exists():
            params=read_json(metadata)
            if params.get("manifest_sha256"):
                assert params["manifest_sha256"]==sha(manifest),name
        stages[name]=dict(manifest=str(manifest),sha256=sha(manifest),train_sources=counts)
    init=read_json(TRAIN/"public_refine_20261209/training_parameters.json")
    assert init["initial_sha256"]==sha(Path(init["initial"]))
    assert read_json(TRAIN/"field_p2_20261208/audit.json")["pretrained_sha256"]==sha(MODELS["stock_s"])
    return dict(stages=stages,weights={k:dict(path=str(p),sha256=sha(p)) for k,p in MODELS.items()},
                caveat="Third-party base weights report their dataset families; individual pretrained images are unavailable.")


def prepare(work):
    work.mkdir(parents=True,exist_ok=True)
    primary=[r for r in read_jsonl(PUBLIC) if r["split"]=="val"]
    dev_core=[eval_row(r,"public_dev") for g in groups(primary,True).values() for r in choose_even(g,5)]
    cross=read_jsonl(FRED_DEVELOPMENT)
    dev_fred=[eval_row(r,"fred_dev") for g in groups(cross).values() for r in choose_even(g,14)]
    fred=[r for r in read_jsonl(FRED_HOLDOUT) if r["sequence_id"]!="187"]
    held=[eval_row(r,"fred_holdout") for g in groups(fred).values() for r in choose_even(g,26)]
    fog=[{**row,"domain":"fog_regression","boxes":row["truth"]} for row in read_json(FOG)]
    dev=dev_core+dev_fred
    assert not set(groups(cross))&set(groups(fred))
    assert not {r["id"] for r in dev}&{r["id"] for r in held+fog}
    assert not any("/UDTA_field/" in r["image"] for r in dev+held+fog)
    metadata=verify_public_weights()
    write_json(work/"weights_audit.json",metadata)
    write_json(work/"development.json",dev)
    write_json(work/"public_holdout.json",held+fog)
    write_json(work/"plan.json",dict(development_sha256=sha(work/"development.json"),
        public_holdout_sha256=sha(work/"public_holdout.json"),weights=metadata["weights"],profiles=PROFILES,
        project_footage_policy="Project flight clips are loaded only by the post-freeze regression stage. "
                               "No training, fine-tuning, calibration or profile search uses them.",
        split_policy="Public RGB validation plus eight developing FRED sequences. Seven other FRED sequences and the public fog sample are inference only.",
        selection_policy="Rank accuracy across the two public development domains before latency. "
                         "Use the same cutoff for precision and recall and require IoU .5 matches."))
    print("PUBLIC_SPLITS",Counter(r["domain"] for r in dev+held+fog),flush=True)


def check_plan(work):
    plan=read_json(work/"plan.json")
    assert plan["development_sha256"]==sha(work/"development.json")
    assert plan["public_holdout_sha256"]==sha(work/"public_holdout.json")
    assert all(sha(Path(detail["path"]))==detail["sha256"] for detail in plan["weights"].values())
    return plan


class PublicDetector:
    def __init__(self, weights):
        self.model=YOLO(str(weights))
        assert "drone" in self.model.names[0].lower() or self.model.names[0].lower()=="uav"

    def predict(self, images, size):
        boxes=[]
        for offset in range(0,len(images),4):
            results=self.model.predict(
                images[offset:offset+4],imgsz=list(size),rect=False,device=0,
                conf=FLOOR,classes=[0],nms=False,max_det=300,verbose=False,
            )
            boxes.extend([result.boxes.data.cpu().numpy()[:,:5].tolist() for result in results])
        assert self.model.predictor.model.end2end
        return boxes


def views(image, profile):
    _,ih,iw,limit,mode=profile
    height,width=image.shape[:2]
    factor=min(1.,limit/width,.75*limit/height)
    fw,fh=round(width*factor),round(height*factor)
    source=cv2.resize(image,(fw,fh),interpolation=cv2.INTER_LINEAR)
    if mode in ("full","lowlight"):
        locations=[(0,0,fw,fh)]
    else:
        th,tw=(384,384) if mode=="zoom" else (ih,iw)
        locations=[(left,top,min(left+tw,fw),min(top+th,fh))
                   for top in positions(fh,th) for left in positions(fw,tw)]
    return source,locations,fw/width,fh/height


def detect(detector, image, profile):
    _,ih,iw,_,mode=profile
    source,locations,sx,sy=views(image,profile)
    fh,fw=source.shape[:2]
    adjusted=False
    if mode=="lowlight":
        luma=cv2.cvtColor(source[::8,::8],cv2.COLOR_BGR2GRAY)
        if np.median(luma)<85:
            table=np.rint(255*(np.arange(256)/255)**.60).astype(np.uint8)
            source=cv2.LUT(source,table)
            adjusted=True
    crops=[source[b:d,a:c] for a,b,c,d in locations]
    predictions=detector.predict(crops,(ih,iw))
    boxes,discarded=[],[]
    for (a,b,c,d),batch in zip(locations,predictions,strict=True):
        for x,y,u,v,score in batch:
            mapped=[(x+a)/sx,(y+b)/sy,(u+a)/sx,(v+b)/sy,score]
            edge=mode in ("tile","zoom") and ((a>0 and x<2) or (b>0 and y<2)
                    or (c<fw and u>c-a-2) or (d<fh and v>d-b-2))
            (discarded if edge else boxes).append(mapped)
    return dict(boxes=suppress(boxes,.45) if mode in ("tile","zoom") else boxes,before_merge=boxes,
                discarded=discarded,views=len(locations),source_size=[fw,fh],lowlight_adjusted=adjusted)


def rows_for(work,name,profile,rows):
    cache=work/f"{name}.jsonl"
    weights=MODELS[profile[0]]
    fingerprint=sha(weights)
    if cache.exists():
        data=read_jsonl(cache)
        assert [x["id"] for x in data]==[x["id"] for x in rows]
        assert all(x["profile"]==list(profile) and x["weight_sha"]==fingerprint and x["truth"]==y["truth"]
                   for x,y in zip(data,rows,strict=True))
        return data
    runner=PublicDetector(weights)
    ih,iw=profile[1:3]
    for batch in (1,4,1):
        runner.predict([np.zeros((ih,iw,3),dtype=np.uint8)]*batch,(ih,iw))
    out=[]
    partial=cache.with_suffix(".partial")
    with partial.open("w") as stream:
        for row in rows:
            image=cv2.imread(row["image"])
            if image is None:
                raise FileNotFoundError(row["image"])
            result,ms=measure(lambda:detect(runner,image,profile))
            entry={**row,"profile":list(profile),"weight_sha":fingerprint,"inference":{**result,"ms":ms}}
            stream.write(json.dumps(entry)+"\n")
            out.append(entry)
    partial.replace(cache)
    del runner
    torch.cuda.empty_cache()
    print("PROFILE",name,len(out),round(float(np.median([r["inference"]["ms"] for r in out])),1),flush=True)
    return out


def metrics(rows, threshold, *, bins=False):
    tp=fp=targets=negative=negative_fp=0
    ignored_predictions=0
    sizes=defaultdict(lambda:dict(targets=0,tp=0))
    for row in rows:
        infer=row["inference"]
        boxes=[b for b in infer["boxes"] if b[4]>=threshold]
        truth=row["truth"]
        hits,used=match(truth,boxes)
        tp+=len(hits)
        uncertain=row.get("review",{}).get("ignore",[])
        neutral=sum(i not in used and ignored(box,uncertain) for i,box in enumerate(boxes))
        unmatched=len(boxes)-len(used)-neutral
        fp+=unmatched
        ignored_predictions+=neutral
        targets+=len(truth)
        negative+=int(not truth)
        negative_fp+=int(not truth and unmatched>0)
        if bins:
            # An identical 640-input reference makes the same targets comparable across recipes.
            factor=min(1.,1280/row["width"],960/row["height"])*.5
            for i,(a,b,c,d) in enumerate(truth):
                size=min(c-a,d-b)*factor
                key="<8" if size<8 else "8–16" if size<16 else "16–32" if size<32 else "≥32"
                sizes[key]["targets"]+=1
                sizes[key]["tp"]+=int(i in hits)
    time=[row["inference"]["ms"] for row in rows]
    return dict(frames=len(rows),targets=targets,tp=tp,fp=fp,fn=targets-tp,
        precision=tp/(tp+fp) if tp+fp else 0.,recall=tp/targets if targets else 0.,
        negative_frames=negative,negative_frames_with_fp=negative_fp,ignored_predictions=ignored_predictions,
        fixed_640_input_short_side_bins=sizes,
        median_ms=float(np.median(time)),p95_ms=float(np.percentile(time,95)))


def development_rank(all_metrics, fred):
    p,r=all_metrics["precision"],all_metrics["recall"]
    q,s=fred["precision"],fred["recall"]
    return (min(p,r,q,s)>=.9,min(q,s),min(p,r),(2*p*r/(p+r) if p+r else 0.))


def cutoff_points(rows):
    thresholds={FLOOR,.18,.25,.32,.4}
    for row in rows:
        boxes=row["inference"]["boxes"]
        if boxes and row["truth"]:
            overlaps=box_iou(row["truth"],[b[:4] for b in boxes])
            for index in np.flatnonzero(overlaps.max(axis=0)>=.5):
                value=boxes[index][4]
                thresholds.update((value,math.nextafter(value,1.)))
    return sorted(thresholds)


def candidate_rows(work, split, recipe, sample, cache):
    profile=recipe.get("profile")
    name=recipe["name"]
    if profile:
        if name not in cache:
            cache[name]=rows_for(work,f"{split}_{name}",profile,sample)
        return cache[name]
    components=[candidate_rows(work,split,dict(name=key,profile=(PROFILES|EXPERIMENTS)[key]),sample,cache)
                for key in recipe["components"]]
    combined=[]
    for left,right in zip(*components,strict=True):
        a,b=left["inference"],right["inference"]
        boxes=(combine_scales(a["boxes"],b["boxes"],agreement=True) if recipe["fusion"]=="agreement"
               else merge_retained(a["boxes"],b["boxes"]))
        combined.append({**left,"recipe":name,"inference":dict(boxes=boxes,ms=a["ms"]+b["ms"],
            before_merge=a["before_merge"]+b["before_merge"],discarded=a["discarded"]+b["discarded"])})
    return combined


def candidate_summary(recipe, rows):
    fred=[r for r in rows if r["domain"]=="fred_dev"]
    scores=[]
    for threshold in cutoff_points(rows):
        overall,f=metrics(rows,threshold),metrics(fred,threshold)
        scores.append((development_rank(overall,f),threshold,overall,f))
    rank,threshold,overall,fred_score=max(scores,key=lambda v:v[0])
    # Freeze a cutoff between two consecutive scores, when possible, for export tolerance.
    all_scores=[b[4] for row in rows for b in row["inference"]["boxes"]]
    lo=max((v for v in all_scores if v<threshold),default=FLOOR)
    hi=min((v for v in all_scores if v>=threshold),default=1.)
    steady=max(FLOOR,(lo+hi)/2)
    assert metrics(rows,steady)==overall
    summary=dict(**recipe,threshold=steady,metrics=overall,fred_dev=fred_score,rank=rank)
    curve=[dict(threshold=v,development=o,fred_dev=f) for _,v,o,f in scores]
    print("DEVELOPMENT",recipe["name"],round(steady,5),[overall[k] for k in ("tp","fp","fn")],
          [fred_score[k] for k in ("tp","fp","fn")],flush=True)
    return summary,curve


def ranking(row):
    return tuple(row["rank"]),-row["metrics"]["p95_ms"]


def dev(work, *, experiments=False):
    plan=check_plan(work)
    sample=read_json(work/"development.json")
    recipes=[dict(name=name,profile=profile) for name,profile in plan["profiles"].items()]
    if experiments:
        recipes.extend(dict(name=name,profile=profile) for name,profile in EXPERIMENTS.items())
        recipes.extend(dict(name=f"{name}_{method}",components=keys,fusion=method)
                       for name,keys in FUSIONS.items() for method in ("union","agreement"))
    history,curves,cache=[],{},{}
    for recipe in recipes:
        rows=candidate_rows(work,"development",recipe,sample,cache)
        summary,curve=candidate_summary(recipe,rows)
        history.append(summary)
        curves[recipe["name"]]=curve
    choice=max(history,key=ranking)
    write_json(work/"draft_selection.json",dict(choice=choice,candidates=history,extended=experiments))
    write_json(work/"development_curves.json",curves)
    print("SHORTLIST",choice["name"],choice["threshold"],choice["rank"],flush=True)


def freeze(work):
    plan=check_plan(work)
    draft=read_json(work/"draft_selection.json")
    assert draft["extended"]
    candidates=draft["candidates"]
    single=max((r for r in candidates if "profile" in r and r["profile"][-1]=="full"),key=ranking)
    best=draft["choice"]
    choices=[best] if best["name"]==single["name"] else [best,single]
    if best.get("profile",[None,0,0,0])[3]>1280:
        board_cap=max((r for r in candidates if "profile" in r and r["profile"][3]<=1280),key=ranking)
        if board_cap["name"] not in {r["name"] for r in choices}:
            choices.insert(1,board_cap)
    path=work/"freeze.json"
    frozen=dict(choices=choices,match_iou=.5,development_sha256=plan["development_sha256"],
                public_holdout_sha256=plan["public_holdout_sha256"],
                draft_sha256=sha(work/"draft_selection.json"),code_sha256=sha(Path(__file__)),
                archive=dict(path=str(BOARD_MODEL),sha256=sha(BOARD_MODEL),threshold=.25,profile=BOARD_PROFILE),
                weights=plan["weights"],
                field_labels_sha256=sha(FIELD_REVIEW/"review/evaluation.json"),
                field_batch_sha256=sha(FIELD_REVIEW/"batch.json"))
    if path.exists():
        assert json.loads(json.dumps(frozen))==read_json(path),"Frozen comparison already exists"
    else:
        write_json(path,frozen)
    print("FROZEN",[(r["name"],r["threshold"]) for r in choices],flush=True)


def archive_rows(work, split, rows, baseline):
    from scripts.field_p2_export import OnnxCpu, prepare, decode

    path=work/f"{split}_archive_onnx.jsonl"
    weights=Path(baseline["path"])
    assert sha(weights)==baseline["sha256"]
    if path.exists():
        cached=read_jsonl(path)
        assert all(a["id"]==b["id"] and a["truth"]==b["truth"] and a["weight_sha"]==baseline["sha256"]
                   for a,b in zip(cached,rows,strict=True))
        return cached
    network=OnnxCpu(weights)
    assert (network.height,network.width)==tuple(BOARD_PROFILE[1:3])
    network.infer(np.zeros((network.height,network.width,3),np.uint8))
    results=[]
    partial=path.with_suffix(".partial")
    with partial.open("w") as stream:
        for row in rows:
            image=cv2.imread(row["image"])
            if image is None:
                raise FileNotFoundError(row["image"])
            start=perf_counter()
            frame,_,(left,top,right,bottom)=source_canvas(image,[])
            rgb,ratio,pad_left,pad_top=prepare(frame,network.height,network.width)
            raw=decode(network.infer(rgb),FLOOR,ratio,pad_left,pad_top,frame.shape)
            sx,sy=(right-left)/image.shape[1],(bottom-top)/image.shape[0]
            boxes=[]
            for x,y,u,v,score,label in raw:
                if label==0 and (u-x)>=2 and (v-y)>=2:
                    coords=[(x-left)/sx,(y-top)/sy,(u-left)/sx,(v-top)/sy]
                    boxes.append([*np.clip(coords,0,[image.shape[1],image.shape[0]]*2).tolist(),score])
            entry={**row,"profile":BOARD_PROFILE,"weight_sha":baseline["sha256"],
                   "inference":dict(boxes=boxes,ms=(perf_counter()-start)*1000)}
            stream.write(json.dumps(entry)+"\n")
            results.append(entry)
    partial.replace(path)
    network.close()
    return results


def candidate_failures(rows, threshold):
    failures=Counter()
    details=[]
    for row in rows:
        truth=row["truth"]
        infer=row["inference"]
        all_boxes=infer["boxes"]
        predictions=[b for b in all_boxes if b[4]>=threshold]
        matched,_=match(truth,predictions)
        retained=box_iou(truth,[b[:4] for b in all_boxes])
        raw_boxes=infer.get("before_merge",all_boxes)+infer.get("discarded",[])
        raw=box_iou(truth,[b[:4] for b in raw_boxes])
        for i,box in enumerate(truth):
            if i in matched:
                reason="matched"
            elif np.any(retained[i]>=.5):
                reason="assignment" if any(b[4]>=threshold and v>=.5 for b,v in zip(all_boxes,retained[i],strict=True)) else "below_cutoff"
            elif np.any(raw[i]>=.5):
                reason="view_filter_or_merge"
            elif np.any(raw[i]>0):
                reason="overlap_below_0.5"
            else:
                reason="no_overlapping_proposal_at_0.02"
            index=int(retained[i].argmax()) if len(all_boxes) else None
            details.append(dict(id=row["id"],domain=row["domain"],timestamp_s=row.get("timestamp_s"),truth=box,
                                reason=reason,max_iou=float(retained[i,index]) if index is not None else 0.,
                                nearest=all_boxes[index] if index is not None else None))
            failures[reason]+=1
    return dict(counts=failures,targets=details)


def evaluate(work):
    plan=check_plan(work)
    frozen=read_json(work/"freeze.json")
    assert frozen["code_sha256"]==sha(Path(__file__))
    assert frozen["draft_sha256"]==sha(work/"draft_selection.json")
    assert frozen["public_holdout_sha256"]==plan["public_holdout_sha256"]
    assert frozen["field_labels_sha256"]==sha(FIELD_REVIEW/"review/evaluation.json")
    assert frozen["field_batch_sha256"]==sha(FIELD_REVIEW/"batch.json")
    public=read_json(work/"public_holdout.json")
    project=[{**r,"domain":"project_regression"} for r in frame_rows("evaluation")]
    write_json(work/"locked_project_regression.json",project)
    results={}
    for split,sample in (("public_test",public),("project_regression",project)):
        cache={}
        pairs=[("archive_full640",frozen["archive"]["threshold"],archive_rows(work,split,sample,frozen["archive"]))]
        for recipe in frozen["choices"]:
            rows=candidate_rows(work,split,recipe,sample,cache)
            pairs.append((recipe["name"],recipe["threshold"],rows))
            if "components" in recipe:
                with (work/f"{split}_{recipe['name']}.jsonl").open("w") as stream:
                    for row in rows:
                        stream.write(json.dumps(row)+"\n")
        for name,threshold,rows in pairs:
            dataset=results.setdefault(name,dict(threshold=threshold,datasets={}))
            for domain in sorted({r["domain"] for r in rows}):
                selected=[r for r in rows if r["domain"]==domain]
                result=metrics(selected,threshold,bins=True)
                dataset["datasets"][domain]=result
                write_json(work/f"misses_{name}_{domain}.json",candidate_failures(selected,threshold))
                print("FROZEN_RESULT",name,domain,[result[k] for k in ("tp","fp","fn")],flush=True)
    write_json(work/"evaluation.json",dict(results=results,freeze_sha256=sha(work/"freeze.json"),
        scope="Independent public groups with official boxes, plus locked project regression. "
              "No project labels, frames or outputs are read by either public development stage.",
        timing="GPU RTX 4060 for public-trained models, CPU ONNX for archive. Includes model geometry and postprocessing "
               "but excludes JPEG reads, preview, tracker, video I/O and aircraft. For fusion, sums component timings."))


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("prepare","dev","engineering-dev","freeze","evaluate"),required=True)
    args=parser.parse_args()
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    {"prepare":prepare,"dev":dev,"engineering-dev":lambda work:dev(work,experiments=True),
     "freeze":freeze,"evaluate":evaluate}[args.stage](args.work)
