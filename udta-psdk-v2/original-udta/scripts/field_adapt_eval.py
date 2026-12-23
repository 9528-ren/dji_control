"""Compare fixed detection policies on reviewed development and locked evaluation frames."""

import argparse
from collections import Counter, defaultdict
import csv
import json
import math
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import infer
from scripts.field_adapt_audit import best_box, network_wh
from scripts.field_adapt_data import NEW, OLD, WORK, read_json, read_jsonl, sha, write_json
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.public_joint_eval import box_iou, match

BASELINES = {"old": OLD, "public": NEW}
RECIPES = ("legacy_refine", "tiles1920", "tiles1280", "full640", "retain_proposal")
LEGACY_THRESHOLD = .55


def reviewed_rows(work, split):
    reviews = read_json(work/"review"/f"{split}.json")
    return [{**r, "truth": reviews[r["id"]]["boxes"], "review": reviews[r["id"]]}
            for r in read_json(work/"batch.json") if r["split"] == split
            and reviews[r["id"]]["status"] in ("reviewed_positive","reviewed_negative")]


def select_boxes(frame, detector, recipe, *, trace=None):
    if recipe=="full640":
        return infer(detector,frame,"full640",trace=trace)[0]
    width=1280 if recipe=="tiles1280" else 1920
    proposals,_=infer(detector,frame,"tiles640_border",tile_source_width=width,trace=trace)
    if recipe in ("tiles1920","tiles1280"):
        return proposals
    refined,crops=refine(detector,frame,proposals)
    if trace is not None:
        trace.update(crops=crops, refined=refined)
    return merge_retained(proposals,refined) if recipe=="retain_proposal" else refined


def merge_retained(proposals, refined):
    results=[]
    for box in sorted(proposals+refined,key=lambda b:b[4],reverse=True):
        if not results or max(box_iou([box[:4]],[r[:4] for r in results])[0]) < .45:
            results.append(box)
    return results


def measure(function):
    torch.cuda.synchronize()
    start=perf_counter()
    result=function()
    torch.cuda.synchronize()
    return result, (perf_counter()-start)*1000


def collect(frame, detector, variants):
    outputs={}
    if any(name in variants for name in ("legacy_refine","tiles1920","retain_proposal")):
        (proposals,views),elapsed=measure(lambda: infer(detector,frame,"tiles640_border"))
        outputs["tiles1920"]=dict(boxes=proposals,ms=elapsed,views=views)
        if any(name in variants for name in ("legacy_refine","retain_proposal")):
            (refined,crops),extra=measure(lambda: refine(detector,frame,proposals))
            outputs["legacy_refine"]=dict(boxes=refined,ms=elapsed+extra,views=views+len(crops))
            if "retain_proposal" in variants:
                retained,merge_ms=measure(lambda: merge_retained(proposals,refined))
                outputs["retain_proposal"]=dict(boxes=retained,ms=elapsed+extra+merge_ms,views=views+len(crops))
    for name in ("full640","tiles1280"):
        if name in variants:
            boxes,elapsed=measure(lambda: select_boxes(frame,detector,name))
            outputs[name]=dict(boxes=boxes,ms=elapsed,views=1 if name=="full640" else 7)
    return {name:outputs[name] for name in variants}


def run(work, name, weights, split, variants):
    evaluation=work/"predictions"
    evaluation.mkdir(exist_ok=True)
    path=evaluation/f"{split}_{name}.jsonl"
    rows=reviewed_rows(work,split)
    checksum=sha(weights)
    if path.exists():
        records=read_jsonl(path)
        assert records and all(r["weight_sha256"]==checksum for r in records)
        assert [r["id"] for r in rows]==[r["id"] for r in records]
        assert all(r["truth"]==s["truth"] and r["review"]["ignore"]==s["review"]["ignore"]
                   for r,s in zip(records,rows,strict=True))
        assert all(set(r["predictions"])==set(variants) for r in records)
        return records
    detector=Detector(weights,640)
    for _ in range(3):
        detector.predict(np.zeros((640,640,3),dtype=np.uint8))
    assert detector.model.predictor.model.end2end
    records=[]
    partial=path.with_suffix(".partial")
    with partial.open("w") as stream:
        for row in rows:
            image=cv2.imread(str(work/row["image"]))
            if image is None:
                raise FileNotFoundError(row["image"])
            predictions=collect(image,detector,variants)
            record={**row,"predictions":predictions,"weight_sha256":checksum}
            records.append(record)
            stream.write(json.dumps(record)+"\n")
    partial.replace(path)
    del detector
    torch.cuda.empty_cache()
    print("RECORDED",split,name,len(records),flush=True)
    return records


def ignored(box, regions):
    center=(box[0]+box[2])/2, (box[1]+box[3])/2
    return any(a<=center[0]<=c and b<=center[1]<=d for a,b,c,d in regions)


def count_frame(truth, regions, boxes, threshold):
    predictions=[p for p in boxes if p[4]>=threshold]
    hits, used=match(truth,predictions)
    ignored_pred=sum(i not in used and ignored(p,regions) for i,p in enumerate(predictions))
    return hits, len(predictions)-len(used)-ignored_pred, ignored_pred


def score(rows, recipe, threshold, *, diagnostics=False):
    tp=fp=targets=ignored_count=0
    negatives=neg_fp=0
    bins=defaultdict(lambda:dict(targets=0,tp=0))
    times=[]
    for row in rows:
        truth=row["truth"]
        predictions=row["predictions"][recipe]
        matched, unmatched, unknown = count_frame(truth,row["review"]["ignore"],predictions["boxes"],threshold)
        targets+=len(truth)
        tp+=len(matched)
        fp+=unmatched
        ignored_count+=unknown
        negatives+=int(not truth)
        neg_fp+=int(not truth and unmatched>0)
        if diagnostics:
            times.append(predictions["ms"])
            for index, target in enumerate(truth):
                full,tile=network_wh(target,row["width"],row["height"])
                if recipe=="tiles1280" and tile:
                    tile=[value*2/3 for value in tile]
                size=min(tile or full) if recipe!="full640" else min(full)
                key="<8" if size<8 else "8–16" if size<16 else "16–32" if size<32 else "≥32"
                bins[key]["targets"]+=1
                bins[key]["tp"]+=int(index in matched)
    result=dict(frames=len(rows),targets=targets,tp=tp,fp=fp,fn=targets-tp,ignored_predictions=ignored_count,
                negatives=negatives,negative_frames_with_fp=neg_fp,
                precision=tp/(tp+fp) if tp+fp else 0.,recall=tp/targets if targets else 0.)
    if diagnostics:
        result.update(median_ms=float(np.median(times)),p95_ms=float(np.percentile(times,95)),
                      bins={key:{**value,"recall":value["tp"]/value["targets"]} for key,value in sorted(bins.items())})
    return result


def curve(rows, recipe):
    scores={round(value,4) for value in np.arange(.05,.951,.01)} | {.55}
    # Include every recorded change near a correct output and its next representable value.
    for row in rows:
        boxes=row["predictions"][recipe]["boxes"]
        if not boxes or not row["truth"]:
            continue
        overlaps=box_iou(row["truth"],[p[:4] for p in boxes])
        for box_index in np.where(overlaps.max(axis=0)>=.5)[0]:
            value=boxes[box_index][4]
            scores.update((value,math.nextafter(value,1.)))
    return [dict(threshold=threshold,**score(rows,recipe,threshold)) for threshold in sorted(scores)]


def rank(row):
    p,r=row["precision"],row["recall"]
    meets=p>=.9 and r>=.9
    return meets,min(p,r),(2*p*r/(p+r) if p+r else 0.)


def stable_threshold(rows, recipe, threshold):
    scores=[p[4] for row in rows for p in row["predictions"][recipe]["boxes"]]
    lower=max((s for s in scores if s<threshold),default=0.)
    upper=min((s for s in scores if s>=threshold),default=1.)
    # Any cutoff strictly inside this interval produces the same validation decisions.
    return max(.05,(lower+upper)/2)


def analyze_dev(work, checkpoints, output_path):
    candidates=[]
    curves={}
    for name,weights in checkpoints.items():
        rows=run(work,name,weights,"validation",RECIPES)
        for recipe in RECIPES:
            values=curve(rows,recipe)
            curves[(name,recipe)]=values
            point=max(values,key=rank)
            threshold=stable_threshold(rows,recipe,point["threshold"])
            candidates.append(dict(name=name,weights=str(weights.resolve()),sha256=sha(weights),recipe=recipe,
                                   threshold=threshold, scanned_threshold=point["threshold"],
                                   metrics=score(rows,recipe,threshold,diagnostics=True)))
    choice=max(candidates,key=lambda c:(rank(c["metrics"]),-c["metrics"]["median_ms"]))
    write_json(output_path, dict(choice=choice,candidates=candidates,
        scoring="IoU >= .5, one-to-one. Rank both >=.9 first, then maximize min(P,R), then F1, then lower desktop median. Move the selected cutoff inside the interval with identical validation outputs.",
        inference="YOLO one-to-one head, input640x640, floor .05, fixed 20% overlap and NMS IoU .45.",
        validation_labels_sha256=sha(work/"review/validation.json"),split_sha256=sha(work/"split_lock.json")))
    stem=output_path.stem
    with (work/f"{stem}_curve.csv").open("w",newline="") as stream:
        writer=csv.writer(stream)
        writer.writerow(["model","recipe","threshold","tp","fp","fn","precision","recall"])
        for (name,recipe),values in curves.items():
            for point in values:
                writer.writerow([name,recipe]+[point[k] for k in ("threshold","tp","fp","fn","precision","recall")])
    plot_curve(work/f"{stem}_pr.png",curves,choice)
    print("DEVELOPMENT",stem,choice["name"],choice["recipe"],choice["threshold"],
          {k:choice["metrics"][k] for k in ("tp","fp","fn","precision","recall")},flush=True)
    return choice


def plot_curve(path, curves, choice):
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    figure,axis=plt.subplots(figsize=(7.3,5.2), layout="constrained")
    selected=[key for key in curves if key[1] in ("legacy_refine","tiles1280")] + [(choice["name"],choice["recipe"])]
    for key in dict.fromkeys(selected):
        values=curves[key]
        axis.plot([p["recall"] for p in values if p["tp"]+p["fp"]],
                  [p["precision"] for p in values if p["tp"]+p["fp"]],label=" / ".join(key))
    axis.axhspan(.9,1,color="grey",alpha=.06)
    axis.fill_between([.9,1],[.9,.9],[1,1],color="#7BBB7F",alpha=.25,label="90 / 90")
    axis.set(xlim=(0,1.02),ylim=(0,1.02),xlabel="Recall",ylabel="Precision",
             title="Development clips | IoU >= 0.50")
    axis.grid(alpha=.2)
    axis.legend(loc="best",fontsize=7)
    figure.savefig(path,dpi=155)
    plt.close(figure)


def final_evaluation(work):
    frozen=read_json(work/"freeze.json")
    label_lock=read_json(work/"review/label_lock.json")
    rows=reviewed_rows(work,"evaluation")
    if not rows:
        raise RuntimeError("No confirmed evaluation truth.")
    assert frozen["split_sha256"]==sha(work/"split_lock.json")
    assert frozen["validation_labels_sha256"]==sha(work/"review/validation.json")
    assert label_lock["reviews"]["evaluation"]==sha(work/"review/evaluation.json")
    choice=frozen["choice"]
    assert choice["sha256"]==sha(Path(choice["weights"]))
    cases={name:(weights,"legacy_refine",LEGACY_THRESHOLD) for name,weights in BASELINES.items()}
    cases["candidate"]=(Path(choice["weights"]),choice["recipe"],choice["threshold"])
    results={}
    for name,(weights,recipe,threshold) in cases.items():
        records=run(work,name,weights,"evaluation",(recipe,))
        results[name]=dict(weights=str(weights.resolve()),sha256=sha(weights),recipe=recipe,
                           threshold=threshold,metrics=score(records,recipe,threshold,diagnostics=True))
    target=results["candidate"]["metrics"]
    needed=max(0,math.ceil(.9*target["targets"])-target["tp"])
    extra=max(0,target["fp"]-(target["tp"]+needed)//9)
    write_json(work/"evaluation.json",dict(configuration_sha256=sha(work/"freeze.json"),
        label_sha256=sha(work/"review/evaluation.json"),hardware=torch.cuda.get_device_name(),
        results=results,goal_reached=target["precision"]>=.9 and target["recall"]>=.9,
        best_fixed_gap=dict(additional_hits_needed=needed,fp_reduction_needed_at_minimum_required_hits=extra),
        timing="Desktop synchronized serial preprocessing, forward and postprocessing. Excludes decode, tracking and rendering."))
    print("LOCKED_EVALUATION",{k: {m:v["metrics"][m] for m in ("tp","fp","fn")} for k,v in results.items()},flush=True)


def weight_control(work):
    """Hold the chosen processing and score cutoff fixed and vary only weights."""
    evaluated=read_json(work/"evaluation.json")
    freeze_path=work/"freeze.json"
    assert evaluated["configuration_sha256"]==sha(freeze_path)
    assert evaluated["label_sha256"]==sha(work/"review/evaluation.json")
    choice=read_json(freeze_path)["choice"]
    recipe,threshold=choice["recipe"],choice["threshold"]
    results={}
    for name,weights in BASELINES.items():
        rows=run(work,f"{name}_fixed",weights,"evaluation",(recipe,))
        results[name]=dict(weights=str(weights.resolve()),sha256=sha(weights),
                           metrics=score(rows,recipe,threshold,diagnostics=True))
    model=evaluated["results"]["candidate"]
    results["candidate"]={key:model[key] for key in ("weights","sha256","metrics")}
    write_json(work/"weight_control.json",dict(recipe=recipe,threshold=threshold,
        configuration_sha256=evaluated["configuration_sha256"],label_sha256=evaluated["label_sha256"],results=results))
    print("WEIGHT_CONTROL",{k:{m:v["metrics"][m] for m in ("tp","fp","fn")} for k,v in results.items()},flush=True)


def trace_evaluation(work):
    result=read_json(work/"evaluation.json")
    assert result["configuration_sha256"]==sha(work/"freeze.json")
    assert result["label_sha256"]==sha(work/"review/evaluation.json")
    case=result["results"]["candidate"]
    weights=Path(case["weights"])
    assert case["sha256"]==sha(weights)
    recipe,threshold=case["recipe"],case["threshold"]
    detector=Detector(weights,640)
    rows=read_jsonl(work/"predictions/evaluation_candidate.jsonl")
    details=[]
    counts=Counter()
    trace_path=work/"predictions/evaluation_candidate_stages.jsonl"
    partial=trace_path.with_suffix(".partial")
    with partial.open("w") as stream:
        for row in rows:
            frame=cv2.imread(str(work/row["image"]))
            trace={}
            boxes=select_boxes(frame,detector,recipe,trace=trace)
            prior=row["predictions"][recipe]["boxes"]
            assert len(boxes)==len(prior) and np.allclose(prior,boxes,atol=.01,rtol=0),row["id"]
            kept=[box for box in boxes if box[4]>=threshold]
            hits,used=match(row["truth"],kept)
            unmatched=[p for i,p in enumerate(kept) if i not in used]
            assert (hits,len(unmatched),0)==count_frame(row["truth"],row["review"]["ignore"],prior,threshold)
            pre_merge=trace["before_merge"]+[p for view in trace["views"] for p in view["border_rejected"]]
            local=[p for crop in trace.get("crops",[]) for p in crop["local_predictions"]]
            for index,target in enumerate(row["truth"]):
                observed=best_box(target,pre_merge+local)
                final=best_box(target,boxes)
                if index in hits:
                    reason="hit"
                elif final["iou"]>=.5:
                    reason="one_to_one_conflict" if best_box(target,kept)["iou"]>=.5 else "below_confidence"
                elif observed["iou"]>=.5:
                    reason="postprocess_removed_or_shifted"
                elif observed["iou"]>=.1:
                    reason="localization_iou_below_half"
                else:
                    reason="no_nearby_candidate_at_floor"
                counts[reason]+=1
                details.append(dict(id=row["id"],source=row["source"],frame=row["frame"],time_s=row["time_s"],
                                    target=index+1,reason=reason,nearest_observed=observed,nearest_final=final,
                                    unmatched=unmatched))
            trace.update(id=row["id"],frame=row["frame"],time_s=row["time_s"],final=boxes,at_threshold=kept)
            stream.write(json.dumps(trace)+"\n")
    partial.replace(trace_path)
    write_json(work/"evaluation_diagnosis.json",dict(counts=counts,targets=details,recipe=recipe,threshold=threshold,
        observed_floor=.05,nearby_iou=.1,note="Descriptive analysis of the frozen output. Raw logits below the floor and head TopK are unobserved."))
    print("LOCKED_DIAGNOSIS",dict(counts),flush=True)


def main(work, stage):
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    if stage=="baseline":
        analyze_dev(work,BASELINES,work/"first_experiment.json")
        # Reuse the proposal cache to mine confirmed backgrounds only in training segments.
        run(work,"old",OLD,"train",("tiles1920",))
        run(work,"public",NEW,"train",("tiles1920",))
    elif stage=="freeze":
        if (work/"freeze.json").exists():
            raise FileExistsError(work/"freeze.json")
        candidates={**BASELINES}
        for name in ("best","last"):
            candidates[f"adapt_{name}"]=work/"runs/adapt/weights"/f"{name}.pt"
        analyze_dev(work,candidates,work/"freeze.json")
    elif stage=="evaluation":
        final_evaluation(work)
    elif stage=="weight_control":
        weight_control(work)
    else:
        trace_evaluation(work)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--stage",choices=("baseline","freeze","evaluation","weight_control","trace"),required=True)
    parser.add_argument("--work",type=Path,default=WORK)
    options=parser.parse_args()
    main(options.work,options.stage)
