"""Test conditional use of a second detection head without replacing strong detections."""

import argparse
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.field_adapt_data import read_json, read_jsonl, sha, write_json
from scripts.field_adapt_edge import CandidateDetector, LOW, WORK, apply_profile, begin, capture, initial, public_challenge, run_bank, suppress
from scripts.field_adapt_eval import measure, rank
from scripts.field_adapt_scale import MICROBATCH, frame_rows, measure_choice
from scripts.public_joint_eval import box_iou

STRONG_SUPPORT=.07
SUPPORT_IOU=.4
PRIMARY_PROPOSAL_FLOOR=.05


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
        return [box for box,supported in zip(primary,corroborated,strict=True)
                if box[4]>=configuration["weak_limit"] or supported]
    eligible=[box for box in near if box[4]>=configuration["rescue_threshold"]]
    if configuration["cross_head_rescue"]:
        corroborated=agreement(eligible,all_one)
        eligible=[box for box,supported in zip(eligible,corroborated,strict=True)
                  if supported or box[4]>=configuration["primary_threshold"]]
    if configuration.get("recover_border_pair"):
        boundary=[box for box in edge if box[4]>=PRIMARY_PROPOSAL_FLOOR]
        weaker=[box for box in near if PRIMARY_PROPOSAL_FLOOR<=box[4]<configuration["rescue_threshold"]]
        verified=agreement(weaker,boundary)
        eligible=suppress(eligible+[box for box,ok in zip(weaker,verified,strict=True) if ok],.45)
    return eligible


def remove_score_imbalanced_overlaps(boxes):
    kept=[]
    for box in sorted(boxes,key=lambda b:b[4],reverse=True):
        stronger=[other[:4] for other in kept if other[4]>=2*box[4]]
        if not stronger or (box_iou([box[:4]],stronger)[0]<.35).all():
            kept.append(box)
    return kept


def paired_banks(work, model):
    a=read_jsonl(work/"development_start.jsonl")+read_jsonl(work/"tower_start.jsonl")
    b=read_jsonl(work/f"development_{model}.jsonl")+read_jsonl(work/f"tower_{model}.jsonl")
    assert all(x["id"]==y["id"] and x["truth"]==y["truth"] for x,y in zip(a,b,strict=True))
    return zip(a,b,strict=True)


def from_cache(pairs, configuration):
    rows=[]
    for row,other in pairs:
        primary=row["predictions"]["reference"]
        many=other["predictions"]["many"]
        main=[box for box in primary["boxes"] if box[4]>=configuration["primary_threshold"]]
        called=needs_auxiliary(main,configuration)
        started=perf_counter()
        raw=row["raw"]["one/standard"]["views"]
        all_one=[box for view in raw for key in ("accepted","rejected") for box in view[key]]
        edge=[box for view in raw for box in view["rejected"]]
        boxes=guarded_boxes(main,many["boxes"],all_one,configuration,edge) if called else main
        if configuration.get("score_imbalanced_dedup"):
            boxes=remove_score_imbalanced_overlaps(boxes)
        work_ms=(perf_counter()-started)*1000
        rows.append({**row,"used_rescue":called,"predictions":{"guarded":dict(boxes=boxes,
            ms=primary["ms"]+(many["ms"]+work_ms if called else 0.),
            views=primary["views"]+(many["views"] if called else 0))}})
    return rows


def at_fixed_output(rows, recipe):
    # The two stages have already applied their frozen score cutoffs.
    combined=measure_choice(rows,recipe,0.)
    positives=measure_choice([r for r in rows if r["truth"]],recipe,0.)
    negatives=measure_choice([r for r in rows if not r["truth"]],recipe,0.)
    activated=sum(row.get("used_rescue",False) for row in rows)
    return dict(combined=combined,field=positives,tower=negatives,activations=activated)


def develop_guard(work):
    begin(work)
    frozen=read_json(work/"freeze.json")
    weight,cutoff=initial()
    references=list(paired_banks(work,"start"))
    baseline=[]
    for row,_ in references:
        output=row["predictions"]["reference"]
        baseline.append({**row,"predictions":{"reference":{**output,"boxes":[b for b in output["boxes"] if b[4]>=cutoff]}}})
    primary=at_fixed_output(baseline,"reference")
    candidates=[]
    for model in ("start",frozen["trained_choice"]["model"]):
        pairs=list(paired_banks(work,model))
        auxiliary=weight if model=="start" else Path(frozen["trained_choice"]["weight"])
        for weak in (0.,2*cutoff):
            for challenge in (False,True):
                for threshold in (.015,.025,.04,.06,.08,.12,.2,1.):
                    configuration=dict(primary_weight=str(weight),primary_sha256=sha(weight),
                        primary_threshold=cutoff,aux_weight=str(auxiliary),aux_sha256=sha(auxiliary),
                        weak_limit=weak,cross_head_rescue=challenge,rescue_threshold=threshold,aux_model=model)
                    rows=from_cache(pairs,configuration)
                    candidates.append(dict(configuration=configuration,**at_fixed_output(rows,"guarded")))
    best=max(candidates,key=lambda case:(rank(case["combined"]),rank(case["field"]),-case["activations"]))
    eligible=rank(best["combined"])>rank(primary["combined"])
    path=work/"guard_trial.json"
    write_json(path,dict(baseline=primary,choice=best,candidates=candidates,advance=eligible,
        frozen_reference=sha(work/"freeze.json"),scope="Fit only on 30 development frames and 14 tower backgrounds."))
    if eligible:
        write_json(work/"guard_freeze.json",dict(choice=best,trial_sha256=sha(path)))
    print("GUARD_DEVELOPMENT",eligible,best["configuration"],
          [(name,best[name]["tp"],best[name]["fp"],best[name]["fn"]) for name in ("field","tower")],flush=True)


def confirm_guard(work):
    begin(work)
    trial=read_json(work/"guard_trial.json")
    if not trial["advance"]:
        return
    weight,threshold=initial()
    profiles={"reference":["one","standard",.05,.45],"many":["many","standard",LOW,.45]}
    public=run_bank(work,"public_guard",weight,public_challenge(work),profiles)
    public_pairs=list(zip(public,public,strict=True))
    parent=at_fixed_output(from_cache(public_pairs,dict(primary_threshold=threshold,weak_limit=0.,
                             cross_head_rescue=False,rescue_threshold=1.)),"guarded")
    best_rank=rank(trial["choice"]["combined"])
    candidates=[]
    for row in trial["candidates"]:
        config=row["configuration"]
        if rank(row["combined"])<best_rank or config["aux_sha256"]!=sha(weight):
            continue
        development_pairs=list(paired_banks(work,config["aux_model"]))
        for proposed in (False,True):
            configuration={**config,"score_imbalanced_dedup":proposed}
            dev=at_fixed_output(from_cache(development_pairs,configuration),"guarded")
            if rank(dev["combined"])<best_rank:
                continue
            checked=at_fixed_output(from_cache(public_pairs,configuration),"guarded")
            if checked["field"]["tp"]<parent["field"]["tp"]:
                continue
            candidates.append(dict(configuration=configuration,development=dev,public=checked))

    def order(row):
        checked=row["public"]
        config=row["configuration"]
        return (-checked["tower"]["negative_frames_with_fp"],-checked["tower"]["fp"],
                checked["field"]["tp"],-checked["field"]["fp"],
                -config["rescue_threshold"],not config["score_imbalanced_dedup"])

    choice=max(candidates,key=order) if candidates else None
    write_json(work/"guard_public_validation.json",dict(reference=parent,candidates=candidates,choice=choice,
        scope="Tie-break the existing development-level leaders using published labeled negative scenes and multi-UAV images, "
              "without changing the frozen primary model. Prefer fewer public background false alarms.",
        configuration_sha256=sha(work/"guard_trial.json")))
    if choice is None:
        print("GUARD_PUBLIC",False,flush=True)
        return
    write_json(work/"guard_refined_freeze.json",dict(choice=choice,validation_sha256=sha(work/"guard_public_validation.json")))
    print("GUARD_PUBLIC",True,choice["configuration"],
          [(key,choice["public"][key]["tp"],choice["public"][key]["fp"]) for key in ("field","tower")],flush=True)


def validate_border_pair(work):
    begin(work)
    path=work/"guard_refined_freeze.json"
    if not path.exists():
        return
    source=read_json(path)
    base=source["choice"]["configuration"]
    config={**base,"recover_border_pair":True}
    dev=list(paired_banks(work,config["aux_model"]))
    public=read_jsonl(work/"public_guard.jsonl")
    pairs=list(zip(public,public,strict=True))
    experiments={}
    for label,options in (("current",base),("border_pair",config)):
        experiments[label]=dict(development=at_fixed_output(from_cache(dev,options),"guarded"),
                                public=at_fixed_output(from_cache(pairs,options),"guarded"))
    current,trial=experiments["current"],experiments["border_pair"]
    eligible=(
        rank(trial["development"]["combined"])>=rank(current["development"]["combined"])
        and trial["public"]["field"]["tp"]>=current["public"]["field"]["tp"]
        and trial["public"]["tower"]["fp"]<=current["public"]["tower"]["fp"]
    )
    validation=work/"guard_border_validation.json"
    write_json(validation,dict(experiments=experiments,advance=eligible,refined_sha256=sha(path),
        scope="Permit the legacy .05 candidate floor only for a matching primary box rejected at a tile edge. "
              "Require review of existing development and public validation banks before additional regression."))
    if eligible:
        write_json(work/"guard_border_freeze.json",dict(choice=dict(configuration=config,**trial),
                  validation_sha256=sha(validation)))
    print("GUARD_BORDER",eligible,
          [(label,case["development"]["combined"]["tp"],case["development"]["combined"]["fp"],
            case["public"]["tower"]["fp"]) for label,case in experiments.items()],flush=True)


def guarded_inference(primary, secondary, image, configuration):
    views=capture(primary,image,"standard")
    boxes=apply_profile(views,("one","standard",PRIMARY_PROPOSAL_FLOOR,.45))
    accepted=[b for b in boxes if b[4]>=configuration["primary_threshold"]]
    called=needs_auxiliary(accepted,configuration)
    count=len(views)
    if called:
        fallback=capture(secondary,image,"standard")
        auxiliary=apply_profile(fallback,("many","standard",LOW,.45))
        all_one=[box for view in views for key in ("accepted","rejected") for box in view[key]]
        edge=[box for view in views for box in view["rejected"]]
        result=guarded_boxes(accepted,auxiliary,all_one,configuration,edge)
        count+=len(fallback)
    else:
        result=accepted
    if configuration.get("score_imbalanced_dedup"):
        result=remove_score_imbalanced_overlaps(result)
    return result,count,called


def regress_guard(work, *, variant="guard"):
    begin(work)
    if variant in ("guard_refined","guard_border"):
        path=work/f"{variant}_freeze.json"
        if not path.exists():
            return
        selected=read_json(path)
        validation="guard_public_validation.json" if variant=="guard_refined" else "guard_border_validation.json"
        assert selected["validation_sha256"]==sha(work/validation)
    else:
        decision=read_json(work/"guard_trial.json")
        if not decision["advance"]:
            return
        path=work/"guard_freeze.json"
        selected=read_json(path)
        assert selected["trial_sha256"]==sha(work/"guard_trial.json")
    configuration=selected["choice"]["configuration"]
    one,aux=map(Path,(configuration["primary_weight"],configuration["aux_weight"]))
    assert sha(one)==configuration["primary_sha256"] and sha(aux)==configuration["aux_sha256"]
    primary=CandidateDetector(one,"one")
    secondary=CandidateDetector(aux,"many")
    zeros=[np.zeros((640,640,3),dtype=np.uint8)]*MICROBATCH
    for detector in (primary,secondary):
        detector.predict_batch(zeros)
    rows=[]
    for row in frame_rows("evaluation"):
        image=cv2.imread(row["image"])
        (boxes,views,called),ms=measure(lambda:guarded_inference(primary,secondary,image,configuration))
        rows.append({**row,"used_rescue":called,"predictions":{"guarded":dict(boxes=boxes,ms=ms,views=views)}})
    (work/f"{variant}_predictions.jsonl").write_text("".join(json.dumps(row)+"\n" for row in rows))
    metrics=measure_choice(rows,"guarded",0.)
    write_json(work/f"{variant}_regression.json",dict(metrics=metrics,activations=sum(r["used_rescue"] for r in rows),
        guard_sha256=sha(path),
        labels_sha256=read_json(work/"plan.json")["locked_labels"]))
    print("GUARD_REGRESSION",variant,metrics["tp"],metrics["fp"],metrics["fn"],flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("develop","regression","public","refined","border","border_regression"),
                        required=True)
    args=parser.parse_args()
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    {"develop":develop_guard,"regression":regress_guard,"public":confirm_guard,
     "refined":lambda work:regress_guard(work,variant="guard_refined"),"border":validate_border_pair,
     "border_regression":lambda work:regress_guard(work,variant="guard_border")}[args.stage](args.work)
