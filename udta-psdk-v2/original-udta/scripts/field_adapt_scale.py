"""Measure small-target source resolution and evaluate frozen same-flight detectors."""

import argparse
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import infer
from scripts.field_adapt_data import WORK as PREVIOUS, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_audit import best_box
from scripts.field_adapt_eval import count_frame, curve, measure, merge_retained, rank, reviewed_rows, score, stable_threshold
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.public_joint_eval import box_iou, source_canvas

WORK = PREVIOUS.with_name("field_adapt_20261209_r2")
WIDTHS = (1280, 1920, 2560, 3200, 3840)
BASE_RECIPE = "tiles1920"
BOARD_RECIPE = "board1280"
RESCUE_RECIPE = "weak_roi1920"
COMPACT_RECIPE = "compact1280"
COMPACT_UNION = "compact_union1280"
FUSION_PAIRS = {"union1280_1920": ("tiles1280","tiles1920"), "agree1280_1920": ("tiles1280","tiles1920")}
DEVELOPMENT_WIDTHS = (1280,1920,2560)
MICROBATCH = 4


class BatchDetector(Detector):
    def predict_batch(self, views):
        boxes = []
        for start in range(0, len(views), MICROBATCH):
            results = self.model.predict(
                views[start:start + MICROBATCH], imgsz=self.size, conf=.05, iou=.45,
                device=0, rect=False, verbose=False, max_det=300, nms=False,
            )
            for result in results:
                rows = result.boxes.data.cpu().numpy()
                boxes.append(rows[rows[:, 5] == 0, :5].tolist())
        return boxes


def original_configuration():
    base = read_json(PREVIOUS/"freeze.json")["choice"]
    assert base["recipe"] == BASE_RECIPE and sha(Path(base["weights"])) == base["sha256"]
    return base


def frame_rows(split):
    rows = reviewed_rows(PREVIOUS, split)
    lock = read_json(PREVIOUS/"review/label_lock.json")
    assert lock["reviews"][split] == sha(PREVIOUS/"review"/f"{split}.json")
    return [{**row, "image": str(PREVIOUS/row["image"])} for row in rows]


def board_simulation(detector, image):
    canvas,_,(left,top,right,bottom) = source_canvas(image,[])
    h,w = image.shape[:2]
    sx,sy = (right-left)/w,(bottom-top)/h
    boxes,views = infer(detector,canvas,"tiles640_border",tile_source_width=1280)
    return [[max(0.,(x-left)/sx),max(0.,(y-top)/sy),min(w,(u-left)/sx),min(h,(v-top)/sy),s]
            for x,y,u,v,s in boxes if left<=(x+u)/2<right and top<=(y+v)/2<bottom],views


def board_content(detector, frame, content):
    left,top,right,bottom=content
    h,w=frame.shape[:2]
    if not (0<=left<right<=w and 0<=top<bottom<=h):
        raise ValueError(f"Content rectangle {content} outside {w} by {h} frame")
    inner=frame[top:bottom,left:right]
    boxes,views=infer(detector,inner,"tiles640_border",tile_source_width=1280)
    return [[x+left,y+top,u+left,v+top,s] for x,y,u,v,s in boxes],views


def combine_scales(left, right, *, agreement):
    if not (agreement and left and right):
        return merge_retained(left,right)
    overlap = box_iou([box[:4] for box in left],[box[:4] for box in right])
    pairs = sorted(((overlap[i,j],i,j) for i,j in np.argwhere(overlap>=.5)),reverse=True)
    used_left,used_right = set(),set()
    combined = []
    for iou,i,j in pairs:
        if i in used_left or j in used_right:
            continue
        used_left.add(i)
        used_right.add(j)
        a,b = left[i],right[j]
        u,v = a[4],b[4]
        # Each width includes the same whole-frame view. Identical observations
        # provide a single score even when returned by both passes.
        if iou>=.995 and abs(u-v)<=.002:
            combined.append(max((a,b),key=lambda box:box[4]))
            continue
        bounds = [(x*u+y*v)/(u+v) for x,y in zip(a[:4],b[:4],strict=True)]
        combined.append([*bounds,1-(1-u)*(1-v)])
    other = [box for i,box in enumerate(left) if i not in used_left]
    other.extend(box for j,box in enumerate(right) if j not in used_right)
    return merge_retained(combined,other)


def weak_roi(detector, image, proposals):
    gain=min(1.,1920/image.shape[1])
    indices=[i for i,box in enumerate(proposals)
             if box[4]<.45 and gain*min(box[2]-box[0],box[3]-box[1])<24][:3]
    boxes=proposals.copy()
    if indices:
        _,crops=refine(detector,image,[proposals[i] for i in indices])
        for i,crop in zip(indices,crops,strict=True):
            main=proposals[i]
            supported=[p for p in crop["local_predictions"] if p[4]>=.5]
            if not supported:
                continue
            overlaps=box_iou([main[:4]],[p[:4] for p in supported])[0]
            confidence=max((p[4] for p,iou in zip(supported,overlaps,strict=True) if iou>=.45),default=0.)
            boxes[i]=main[:4]+[max(main[4],float(np.sqrt(main[4]*confidence)))]
    return boxes,len(indices)


def detect_policy(detector, image, recipe):
    if recipe==COMPACT_RECIPE:
        return infer(detector,image,"tiles640_border",tile_source_width=1280,tile_edge=480)
    if recipe==COMPACT_UNION:
        standard,n=detect_policy(detector,image,"tiles1280")
        compact,m=detect_policy(detector,image,COMPACT_RECIPE)
        return merge_retained(standard,compact),n+m
    if recipe in FUSION_PAIRS:
        left,right = FUSION_PAIRS[recipe]
        a,m = detect_policy(detector,image,left)
        b,n = detect_policy(detector,image,right)
        return combine_scales(a,b,agreement=recipe.startswith("agree")),m+n
    if recipe==BOARD_RECIPE:
        return board_simulation(detector,image)
    if recipe==RESCUE_RECIPE:
        boxes,views=detect_policy(detector,image,BASE_RECIPE)
        rescued,regions=weak_roi(detector,image,boxes)
        return rescued,views+regions
    width = int(recipe.removeprefix("tiles"))
    return infer(detector,image,"tiles640_border",tile_source_width=width)


def predict(work, name, weights, split, widths, *, rows=None, board=False, recipes=()):
    rows = frame_rows(split) if rows is None else rows
    choices = [f"tiles{width}" for width in widths]
    if board:
        choices.append(BOARD_RECIPE)
    choices.extend(recipes)
    folder = work/"predictions"
    folder.mkdir(exist_ok=True)
    path = folder/f"{split}_{name}.jsonl"
    checksum = sha(weights)
    if path.exists():
        saved = read_jsonl(path)
        assert [r["id"] for r in saved] == [r["id"] for r in rows]
        assert all(r["weight_sha256"] == checksum and list(r["predictions"]) == choices for r in saved)
        assert all(a["truth"] == b["truth"] and a["image"] == b["image"]
                   for a,b in zip(saved,rows,strict=True))
        return saved

    detector = BatchDetector(weights,640)
    warmup = [np.zeros((640,640,3),dtype=np.uint8)] * MICROBATCH
    for _ in range(3):
        detector.predict_batch(warmup)
    assert detector.model.predictor.model.end2end
    results = []
    partial = path.with_suffix(".partial")
    with partial.open("w") as stream:
        for row in rows:
            frame = cv2.imread(row["image"])
            if frame is None:
                raise FileNotFoundError(row["image"])
            variants = {}
            for choice in choices:
                if choice==RESCUE_RECIPE and BASE_RECIPE in variants:
                    previous=variants[BASE_RECIPE]
                    (boxes,views),milliseconds=measure(lambda: weak_roi(detector,frame,previous["boxes"]))
                    views+=previous["views"]
                    milliseconds+=previous["ms"]
                else:
                    (boxes,views),milliseconds = measure(lambda: detect_policy(detector,frame,choice))
                variants[choice] = dict(boxes=boxes,ms=milliseconds,views=views)
            result = {**row,"predictions":variants,"weight_sha256":checksum}
            results.append(result)
            stream.write(json.dumps(result)+"\n")
    partial.replace(path)
    del detector
    torch.cuda.empty_cache()
    print("PREDICTIONS",split,name,len(results),widths,flush=True)
    return results


def check_original_predictions(rows, baseline):
    reference = {row["id"]: row for row in
                 read_jsonl(PREVIOUS/"predictions"/f"validation_{baseline['name']}.jsonl")}
    checks = []
    for row in rows:
        original = reference[row["id"]]["predictions"][BASE_RECIPE]["boxes"]
        batched = row["predictions"][BASE_RECIPE]["boxes"]
        original = [b for b in original if b[4] >= baseline["threshold"]]
        batched = [b for b in batched if b[4] >= baseline["threshold"]]
        if not original or not batched:
            passed = len(original) == len(batched)
            checks.append(dict(id=row["id"],passed=passed,original=len(original),batched=len(batched)))
            continue
        overlaps = box_iou([p[:4] for p in original],[p[:4] for p in batched])
        nearest = overlaps.argmax(axis=1)
        minimum_iou = float(overlaps[np.arange(len(original)),nearest].min())
        score_error = max(abs(a[4]-batched[j][4]) for a,j in zip(original,nearest,strict=True))
        passed = len(original) == len(batched) == len(set(nearest)) and minimum_iou >= .99 and score_error <= .01
        checks.append(dict(id=row["id"],passed=passed,original=len(original),batched=len(batched),
                           minimum_iou=minimum_iou,score_error=score_error))
    return checks


def measure_choice(rows, recipe, threshold):
    # Report a fixed size reference across recipes so the same objects stay in the same bins.
    fixed_rows = [{**row,"predictions":{BASE_RECIPE:row["predictions"][recipe]}} for row in rows]
    metrics = score(fixed_rows,BASE_RECIPE,threshold,diagnostics=True)
    metrics["bins_reference"] = "best complete tile at source width 1920, short edge"
    metrics["views_median"] = float(np.median([row["predictions"][recipe]["views"] for row in rows]))
    return metrics


def scan(rows, recipe):
    values = curve(rows,recipe)
    best = max(values,key=rank)
    threshold = stable_threshold(rows,recipe,best["threshold"])
    return threshold, measure_choice(rows,recipe,threshold), values


def add_fusion(rows):
    enriched = []
    for row in rows:
        predictions = row["predictions"].copy()
        for recipe,(left,right) in FUSION_PAIRS.items():
            a,b = predictions[left],predictions[right]
            started = perf_counter()
            boxes = combine_scales(a["boxes"],b["boxes"],agreement=recipe.startswith("agree"))
            predictions[recipe] = dict(boxes=boxes,views=a["views"]+b["views"],
                ms=a["ms"]+b["ms"]+(perf_counter()-started)*1000)
        enriched.append({**row,"predictions":predictions})
    return enriched


def initialize(work):
    work.mkdir(parents=True, exist_ok=True)
    plan_file=work/"plan.json"
    if plan_file.exists():
        return
    write_json(plan_file,dict(previous=str(PREVIOUS),split_sha256=sha(PREVIOUS/"split_lock.json"),
        labels={split:sha(PREVIOUS/"review"/f"{split}.json") for split in ("train","validation","evaluation")},
        previous_configuration_sha256=sha(PREVIOUS/"freeze.json"),widths=WIDTHS,microbatch=MICROBATCH,
        detector_input=640,candidate_floor=.05,association_iou=.5,
        selection="Use the established development partitions only. The same 28 previously evaluated flight frames are regression data.",
        first_experiment="Change source width alone at the previous score cutoff; also measure operating points selected within development.",
        hardware=torch.cuda.get_device_name()))


def verify_plan(work):
    plan=read_json(work/"plan.json")
    assert plan["split_sha256"] == sha(PREVIOUS/"split_lock.json")
    assert plan["previous_configuration_sha256"] == sha(PREVIOUS/"freeze.json")
    assert all(checksum == sha(PREVIOUS/"review"/f"{split}.json") for split,checksum in plan["labels"].items())


def probe(work):
    initialize(work)
    verify_plan(work)
    baseline = original_configuration()
    rows = predict(work,"starting",Path(baseline["weights"]),"validation",WIDTHS)
    checks = check_original_predictions(rows,baseline)
    results = []
    curves = {}
    for width in WIDTHS:
        recipe = f"tiles{width}"
        threshold, metrics, values = scan(rows,recipe)
        results.append(dict(width=width,recipe=recipe,selected_threshold=threshold,
                            fixed_threshold_metrics=measure_choice(rows,recipe,baseline["threshold"]),
                            selected_metrics=metrics))
        curves[recipe] = values
    write_json(work/"source_width_probe.json",dict(initial=baseline["weights"],sha256=baseline["sha256"],
        fixed_threshold=baseline["threshold"],batch_parity=checks,results=results,weight_changes=0))
    write_json(work/"source_width_pr.json",curves)
    print("SOURCE_WIDTH_PROBE",[(row["width"],
        tuple(row["fixed_threshold_metrics"][k] for k in ("tp","fp","fn")),
        tuple(row["selected_metrics"][k] for k in ("tp","fp","fn"))) for row in results],flush=True)


def select_configuration(work):
    from scripts.field_adapt_scale_data import extra_rows

    verify_plan(work)
    output=work/"freeze.json"
    if output.exists():
        raise FileExistsError(output)
    train=read_json(work/"training_complete.json")
    base=original_configuration()
    weights={"starting": Path(base["weights"]), **{Path(p).stem: Path(p) for p in train["weights"]}}
    assert all(sha(Path(p))==digest for p,digest in train["weights"].items())
    anchors=frame_rows("validation")
    added=extra_rows(work,"validation")
    rows=sorted(anchors+added,key=lambda row:(row["source"],row["frame"]))
    anchor_ids={r["id"] for r in anchors}
    variants = tuple(f"tiles{w}" for w in DEVELOPMENT_WIDTHS)+(BOARD_RECIPE,RESCUE_RECIPE)+tuple(FUSION_PAIRS)
    candidates,curves=[],{}
    for name,weight in weights.items():
        predictions=add_fusion(predict(work,name,weight,"validation_dense",DEVELOPMENT_WIDTHS,rows=rows,
                                      board=True,recipes=(RESCUE_RECIPE,)))
        anchor_predictions = [row for row in predictions if row["id"] in anchor_ids]
        for recipe in variants:
            threshold,metrics,values=scan(predictions,recipe)
            candidate=dict(model=name,weight=str(weight),weight_sha256=sha(weight),recipe=recipe,
                threshold=threshold,metrics=metrics,original_16=measure_choice(anchor_predictions,recipe,threshold),
                prior_threshold_metrics=measure_choice(predictions,recipe,base["threshold"]))
            candidates.append(candidate)
            curves[f"{name}/{recipe}"]=values
    def ordering(case):
        return rank(case["metrics"]),-case["metrics"]["median_ms"]

    pick=max(candidates,key=ordering)
    board=max((c for c in candidates if c["recipe"]==BOARD_RECIPE),key=ordering)
    write_json(output,dict(choice=pick,board_compatible_choice=board,candidates=candidates,development_frames=len(rows),
        previous_plan_sha256=sha(work/"plan.json"),extra_review_sha256=sha(work/"review/extra_reviews.json"),
        primary_selection="Both P and R at least .9, then maximize min(P,R), then F1, then lower measured median.",
        score_scope="Thresholds selected on reviewed development only. All locked flight frames remain regression data.",
        board_scope="Offline 1280x960 source canvas emulates size and padding; no device decoder or measured board latency."))
    write_json(work/"development_curves.json",curves)
    for label,result in (("SCALE_FREEZE",pick),("BOARD_FREEZE",board)):
        print(label,result["model"],result["recipe"],result["threshold"],
              {k:result["metrics"][k] for k in ("tp","fp","fn","precision","recall")},flush=True)


def regression(work):
    verify_plan(work)
    freeze = read_json(work/"freeze.json")
    assert freeze["previous_plan_sha256"]==sha(work/"plan.json")
    assert freeze["extra_review_sha256"]==sha(work/"review/extra_reviews.json")
    source = read_json(PREVIOUS/"evaluation.json")
    assert source["configuration_sha256"]==sha(PREVIOUS/"freeze.json")
    assert source["label_sha256"]==sha(PREVIOUS/"review/evaluation.json")
    baseline=original_configuration()
    previous=source["results"]["candidate"]
    results = {"previous": {**previous,"weight":previous["weights"]}}
    rows=frame_rows("evaluation")
    for name,choice in (("iteration",freeze["choice"]),("board_emulation",freeze["board_compatible_choice"])):
        weights=Path(choice["weight"])
        assert choice["weight_sha256"]==sha(weights)
        recipe=choice["recipe"]
        records=predict(work,name,weights,"evaluation",(),rows=rows,recipes=(recipe,))
        results[name]=dict(weight=choice["weight"],weight_sha256=choice["weight_sha256"],recipe=recipe,
                           threshold=choice["threshold"],metrics=measure_choice(records,recipe,choice["threshold"]))
    winner=freeze["choice"]
    fixed=predict(work,"starting_fixed",Path(baseline["weights"]),"evaluation",(),rows=rows,recipes=(winner["recipe"],))
    control=dict(recipe=winner["recipe"],threshold=winner["threshold"],
                 metrics=measure_choice(fixed,winner["recipe"],winner["threshold"]),weight=baseline["weights"])
    write_json(work/"regression.json",dict(results=results,starting_at_iteration_settings=control,
        frozen_sha256=sha(work/"freeze.json"),labels_sha256=source["label_sha256"],hardware=torch.cuda.get_device_name(),
        timing="Measured synchronized desktop preprocessing, forward and postprocessing. Excludes decode/render/tracking.",
        scope="Previously evaluated 2 Hz frames from this flight. No locked frames used in fitting or selection."))
    print("REGRESSION",{k:{m:v["metrics"][m] for m in ("tp","fp","fn","precision","recall")}
                         for k,v in results.items()},flush=True)


def check_board_content(work):
    """Check parity when the real content rectangle is available before tiling."""
    verify_plan(work)
    frozen=read_json(work/"freeze.json")["choice"]
    if frozen["recipe"]!="tiles1280":
        return
    weights=Path(frozen["weight"])
    assert sha(weights)==frozen["weight_sha256"]
    result=read_json(work/"regression.json")
    assert result["frozen_sha256"]==sha(work/"freeze.json")
    assert result["labels_sha256"]==sha(PREVIOUS/"review/evaluation.json")
    detector=BatchDetector(weights,640)
    detector.predict_batch([np.zeros((640,640,3),dtype=np.uint8)]*MICROBATCH)
    cutoff=frozen["threshold"]
    rows=read_jsonl(work/"predictions/evaluation_iteration.jsonl")
    checks=[]
    predictions=[]
    for row in rows:
        frame=cv2.imread(row["image"])
        h,w=frame.shape[:2]
        canvas,_,content=source_canvas(frame,[])
        left,top,right,bottom=content
        sx,sy=(right-left)/w,(bottom-top)/h
        (boxes,views),ms=measure(lambda:board_content(detector,canvas,content))
        mapped=[[(a-left)/sx,(b-top)/sy,(c-left)/sx,(d-top)/sy,s] for a,b,c,d,s in boxes]
        expected=row["predictions"]["tiles1280"]["boxes"]
        exact=len(expected)==len(mapped) and np.allclose(expected,mapped,atol=.01,rtol=0)
        equal_kept=[b for b in expected if b[4]>=cutoff]
        actual_kept=[b for b in mapped if b[4]>=cutoff]
        exact=exact and len(equal_kept)==len(actual_kept) and np.allclose(equal_kept,actual_kept,atol=.01,rtol=0)
        checks.append(dict(id=row["id"],same_candidates=bool(exact),content=content,views=views))
        predictions.append({**row,"predictions":{"tiles1280":dict(boxes=mapped,views=views,ms=ms)}})
    metrics=measure_choice(predictions,"tiles1280",cutoff)
    write_json(work/"board_unpad_check.json",dict(checks=checks,metrics=metrics,threshold=cutoff,
        labels_sha256=result["labels_sha256"],frozen_sha256=result["frozen_sha256"],
        method="Remove the known effective image rectangle before tiling and remap to 1280x960 board coordinates.",
        scope="Ideal 1280x960 canvas based on the existing offline source. Field decoder compression/detail are not reproduced."))
    print("BOARD_CONTENT_PARITY",sum(r["same_candidates"] for r in checks),len(checks),
          {k:metrics[k] for k in ("tp","fp","fn")},flush=True)


def review_frozen_misses(work):
    case=read_json(work/"freeze.json")["choice"]
    if case["recipe"]!="tiles1280":
        return
    weights=Path(case["weight"])
    assert sha(weights)==case["weight_sha256"]
    detector=BatchDetector(weights,640)
    details=[]
    for row in read_jsonl(work/"predictions/evaluation_iteration.jsonl"):
        accepted=row["predictions"]["tiles1280"]["boxes"]
        hits,_,_=count_frame(row["truth"],row["review"]["ignore"],accepted,case["threshold"])
        if len(hits)==len(row["truth"]):
            continue
        trace={}
        image=cv2.imread(row["image"])
        boxes,_=infer(detector,image,"tiles640_border",tile_source_width=1280,trace=trace)
        assert len(boxes)==len(accepted) and np.allclose(boxes,accepted,atol=.01,rtol=0)
        rejected=[b for view in trace["views"] for b in view["border_rejected"]]
        observed=trace["before_merge"]+rejected
        misses=[dict(target=target,closest_observed=best_box(target,observed),
                     closest_final=best_box(target,boxes)) for i,target in enumerate(row["truth"]) if i not in hits]
        details.append(dict(id=row["id"],time_s=row["time_s"],frame=row["frame"],
                            misses=misses,observed_candidates=len(observed),trace=trace))
    write_json(work/"regression_miss_traces.json",details)
    print("MISS_TRACE",[(r["frame"],r["observed_candidates"]) for r in details],flush=True)


def compare_compact_tiles(work):
    from scripts.field_adapt_scale_data import extra_rows

    verify_plan(work)
    frozen=read_json(work/"freeze.json")
    case=frozen["choice"]
    if case["recipe"]!="tiles1280":
        return
    weights=Path(case["weight"])
    assert sha(weights)==case["weight_sha256"] and sha(work/"review/extra_reviews.json")==frozen["extra_review_sha256"]
    rows=sorted(frame_rows("validation")+extra_rows(work,"validation"),key=lambda r:(r["source"],r["frame"]))
    standard=read_jsonl(work/"predictions"/f"validation_dense_{case['model']}.jsonl")
    raw=predict(work,"compact",weights,"validation",(),rows=rows,recipes=(COMPACT_RECIPE,))
    samples=[]
    for a,b in zip(standard,raw,strict=True):
        assert a["id"]==b["id"] and a["truth"]==b["truth"]
        base=a["predictions"]["tiles1280"]
        compact=b["predictions"][COMPACT_RECIPE]
        start=perf_counter()
        merged=merge_retained(base["boxes"],compact["boxes"])
        extra=(perf_counter()-start)*1000
        samples.append({**a,"predictions":{COMPACT_RECIPE:compact,COMPACT_UNION:dict(boxes=merged,
            views=base["views"]+compact["views"],ms=base["ms"]+compact["ms"]+extra)}})
    compared={}
    for name in (COMPACT_RECIPE,COMPACT_UNION):
        threshold,metrics,_=scan(samples,name)
        compared[name]=dict(recipe=name,threshold=threshold,metrics=metrics)
    best=max(compared.values(),key=lambda row:rank(row["metrics"]))
    passes=rank(best["metrics"])>rank(case["metrics"])
    evidence=dict(development=compared,compared_to=case["metrics"],advance=passes,
        criterion="Improve the existing 30-frame development ranking before running additional regression.",
        scope="Same 1280-pixel effective image, change tile edge from 640 to 480 with the weight frozen.")
    if passes:
        selection=dict(**best,weight=str(weights),weight_sha256=sha(weights),previous_freeze_sha=sha(work/"freeze.json"))
        write_json(work/"compact_freeze.json",selection)
        selected=predict(work,"compact_followup",weights,"evaluation",(),recipes=(best["recipe"],))
        evidence["regression"]=measure_choice(selected,best["recipe"],best["threshold"])
    write_json(work/"compact_trial.json",evidence)
    print("COMPACT_TILES",[(k,row["metrics"]["tp"],row["metrics"]["fp"]) for k,row in compared.items()],
          "advanced",passes,flush=True)


def main(options):
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    {"probe":probe,"freeze":select_configuration,"regression":regression,
     "board_content":check_board_content,"miss_trace":review_frozen_misses,
     "compact":compare_compact_tiles}[options.stage](options.work)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("probe","freeze","regression","board_content","miss_trace","compact"),
                        default="probe")
    main(parser.parse_args())
