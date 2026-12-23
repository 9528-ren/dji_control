"""Reproduce the historical scores and trace each detection stage back to the source frame."""

import argparse
from collections import Counter
import csv
import json
from pathlib import Path

import cv2
import numpy as np
import torch
from ultralytics import YOLO

from deployment.manifold3.tensorrt_detect import decode, prepare
from scripts.compare_small_eval import infer, positions
from scripts.field_adapt_data import HISTORICAL, NEW, OLD, PREVIOUS, ROOT, WORK, read_json, read_jsonl, sha, write_json
from scripts.field_p2_evaluate import Detector
from scripts.field_p2_verify_roi import refine
from scripts.public_joint_eval import box_iou, match

FLOOR = .05
CONF = .55
HISTORICAL_MANIFEST = HISTORICAL / "exports/field_test_20261208_120306/manifest.json"


def best_box(truth, boxes):
    if not boxes:
        return dict(iou=0., score=None, box=None)
    overlaps = box_iou([truth], [p[:4] for p in boxes])[0]
    index = max(range(len(boxes)), key=lambda i: (overlaps[i], boxes[i][4]))
    return dict(iou=float(overlaps[index]), score=boxes[index][4], box=boxes[index][:4])


def hit(truth, boxes, threshold):
    return best_box(truth, [p for p in boxes if p[4] >= threshold])["iou"] >= .5


def cause(truth, record, trace=None):
    final = record["refined_predictions"]
    merged = record["first_predictions"]
    if hit(truth, final, CONF):
        return "hit"
    if hit(truth, final, 0.):
        return "score_below_threshold"
    if hit(truth, merged, CONF):
        return "local_refinement_discard_or_shift"
    if trace is None:
        return "unknown_before_logged_stages"
    local = [box for crop in trace["crops"] for box in crop["local_predictions"]]
    if hit(truth, local, CONF) or hit(truth, merged, 0.):
        return "local_refinement_discard_or_shift"
    rejected = [box for view in trace["views"] for box in view["border_rejected"]]
    if hit(truth, trace["before_merge"] + rejected, 0.):
        return "border_or_merge_removed"
    if best_box(truth, trace["before_merge"] + rejected + local)["iou"] >= .1:
        return "localization_iou_below_half"
    return "no_nearby_candidate_at_floor"


def network_wh(box, width, height):
    a, b, c, d = box
    full_gain = min(640/width, 480/height)
    tile_gain = min(1., 1920/width)
    tw, th = round(width*tile_gain), round(height*tile_gain)
    fits = any(a*tile_gain >= x and c*tile_gain <= min(tw, x+640)
               and b*tile_gain >= y and d*tile_gain <= min(th, y+640)
               for x in positions(tw,640) for y in positions(th,640))
    return ([full_gain*(c-a), full_gain*(d-b)],
            [tile_gain*(c-a), tile_gain*(d-b)] if fits else None)


def overlay(image, truth, record, variant):
    preview = cv2.resize(image, (1280,720), interpolation=cv2.INTER_AREA)
    for category, boxes, color in (("proposal", record["first_predictions"], (230,160,40)),
                                    ("final", record["refined_predictions"], (45,210,245))):
        for a,b,c,d,s in boxes:
            if s < CONF:
                continue
            x,y = round(a/3),round(b/3)
            cv2.rectangle(preview,(x,y),(round(c/3),round(d/3)),color,1 if category=="proposal" else 2)
            if category=="final":
                cv2.putText(preview,f"{s:.2f}",(x,y-3),cv2.FONT_HERSHEY_SIMPLEX,.39,color,1)
    for a,b,c,d in truth:
        cv2.rectangle(preview,(round(a/3),round(b/3)),(round(c/3),round(d/3)),(110,255,120),2)
    cv2.putText(preview,variant,(12,26),cv2.FONT_HERSHEY_SIMPLEX,.68,(250,250,250),2)
    return preview


def tally(records):
    tp=unmatched=gt=0
    for record in records:
        predictions=[p for p in record["refined_predictions"] if p[4]>=CONF]
        hits, assigned=match(record["truth"],predictions)
        tp+=len(hits)
        gt+=len(record["truth"])
        unmatched+=len(predictions)-len(assigned)
    return dict(tp=tp,targets=gt,fn=gt-tp,unmatched=unmatched)


def main(work, run_trace):
    torch.set_num_threads(4)
    cv2.setNumThreads(2)
    audit = work/"audit"
    audit.mkdir(parents=True, exist_ok=True)
    manifest = read_json(HISTORICAL_MANIFEST)
    prior_freeze = read_json(PREVIOUS/"freeze.json")
    cache = {}
    weights = {}
    variant_paths = {"prior":OLD, "trained":NEW}
    expected = {"prior":(21,55), "trained":(15,10)}
    for name, path in variant_paths.items():
        rows = read_jsonl(PREVIOUS/"evaluation"/f"field_{name}.jsonl")
        cache[name] = {row["id"]: row for row in rows}
        counts = tally(rows)
        assert (counts["tp"], counts["unmatched"]) == expected[name]
        checkpoint = YOLO(str(path)).model
        head = checkpoint.model[-1]
        checksum = sha(path)
        assert any(c["sha256"]==checksum for c in prior_freeze["candidates"])
        assert getattr(head, "one2one_cv2", None) is not None
        weights[name] = dict(path=str(path.resolve()), sha256=checksum, scale=checkpoint.yaml.get("scale"),
                             parameters=sum(p.numel() for p in checkpoint.parameters()), names=checkpoint.names,
                             strides=checkpoint.stride.tolist(), inference_head="one-to-one via nms=False", **counts)
        del checkpoint
    nano_path = ROOT/"output/public_joint_20261208/baseline/train_init.pt"
    nano = YOLO(str(nano_path)).model
    weights["historical_n"] = dict(path=str(nano_path.resolve()),sha256=sha(nano_path),scale=nano.yaml.get("scale"),
                                   parameters=sum(p.numel() for p in nano.parameters()),strides=nano.stride.tolist())
    del nano
    # The 39-row cache uses one box per frame. Check original labels and both transformations.
    checks=[]
    trace_records={}
    images = audit/"overlays"
    images.mkdir(exist_ok=True)
    board_probe=ROOT/"output/deployment/field_vision_models/uav_field.onnx"
    for item in manifest:
        identity=item["id"]
        truth=item["review"]["boxes"]
        image_path=HISTORICAL/item["image"]
        img=cv2.imread(str(image_path))
        assert img.shape[:2]==(item["height"],item["width"]) and sha(image_path)==item["image_sha256"]
        for rows in cache.values():
            record=rows[identity]
            assert record["truth"]==truth and record["sequence"]==item["source_id"]
            assert abs(record["timestamp_s"]-item["time_s"])<1e-8
        # Earlier export wrote a literal backslash-n after each YOLO record.
        label=(HISTORICAL_MANIFEST.parent/"labels/test"/(Path(item["image"]).stem+".txt")).read_text()
        restored=[]
        for line in label.replace("\\n","\n").splitlines():
            cls,cx,cy,w,h=map(float,line.split())
            assert cls==0
            restored.append([(cx-w/2)*item["width"],(cy-h/2)*item["height"],
                             (cx+w/2)*item["width"],(cy+h/2)*item["height"]])
        assert np.max(np.abs(np.asarray(restored)-truth)) < .00001
        _, factor, left, top=prepare(img,640,640)
        transformed=np.asarray([[a*factor+left,b*factor+top,c*factor+left,d*factor+top,1.,0.]
                                for a,b,c,d in truth])
        decoded=decode(transformed,CONF,factor,left,top,img.shape)
        error=float(np.max(np.abs(np.asarray(decoded)[:,:4]-truth)))
        assert error<1e-8
        checks.append(dict(id=identity,board_letterbox_pixel_error=error,legacy_literal_newline="\\n" in label))
        left_panel=overlay(img,truth,cache["prior"][identity],"OLD  |  green: recorded truth")
        right_panel=overlay(img,truth,cache["trained"][identity],"PUBLIC UPDATE  |  blue: proposals  yellow: final")
        assert cv2.imwrite(str(images/f"{identity}.jpg"),np.hstack([left_panel,right_panel]))
    if run_trace:
        for name, path in variant_paths.items():
            detector=Detector(path,640)
            traces=[]
            for item in manifest:
                image=cv2.imread(str(HISTORICAL/item["image"]))
                trace={}
                proposals,_=infer(detector,image,"tiles640_border",trace=trace)
                final,crops=refine(detector,image,proposals)
                record=cache[name][item["id"]]
                # Replaying on exact original pixels should preserve stage outputs.
                equal=lambda a,b:len(a)==len(b) and np.allclose(a,b,atol=.01,rtol=0)
                trace.update(id=item["id"],crops=crops,refined=final,
                             at_threshold=[p for p in final if p[4]>=CONF],
                             proposal_parity=bool(equal(proposals,record["first_predictions"])),
                             final_parity=bool(equal(final,record["refined_predictions"])))
                traces.append(trace)
            trace_records[name]={r["id"]:r for r in traces}
            with (audit/f"{name}_stage_predictions.jsonl").open("w") as stream:
                for row in traces:
                    stream.write(json.dumps(row)+"\n")
            weights[name]["replay_backend_end2end"] = bool(detector.model.predictor.model.end2end)
            weights[name]["replay_stage_parity"] = sum(t["proposal_parity"] and t["final_parity"] for t in traces)
            del detector
            torch.cuda.empty_cache()
    details=[]
    partitions=Counter()
    reasons={key:Counter() for key in cache}
    for item in manifest:
        identity=item["id"]
        for number,truth in enumerate(item["review"]["boxes"],1):
            full,tile=network_wh(truth,item["width"],item["height"])
            line=dict(id=identity,source=item["source_id"],frame=item["frame"],time_s=item["time_s"],
                      target=number,x1=truth[0],y1=truth[1],x2=truth[2],y2=truth[3],full640_w=full[0],
                      full640_h=full[1],best_complete_tile640_w=tile[0] if tile else None,
                      best_complete_tile640_h=tile[1] if tile else None)
            for name, rows in cache.items():
                record=rows[identity]
                trace=trace_records.get(name,{}).get(identity)
                if trace is not None and not (trace["proposal_parity"] and trace["final_parity"]):
                    trace=None
                line[f"{name}_hit"]=hit(truth,record["refined_predictions"],CONF)
                diagnosis=cause(truth,record,trace)
                line[f"{name}_cause"]=diagnosis
                reasons[name][diagnosis]+=1
                for key in ("first_predictions","refined_predictions"):
                    nearest=best_box(truth,record[key])
                    line[f"{name}_{key}_iou"]=nearest["iou"]
                    line[f"{name}_{key}_score"]=nearest["score"]
                if trace:
                    locals_=[p for crop in trace["crops"] for p in crop["local_predictions"]]
                    border=[p for view in trace["views"] for p in view["border_rejected"]]
                    for stage, boxes in (("local",locals_),("observed",trace["before_merge"]+border+locals_)):
                        closest=best_box(truth,boxes)
                        line[f"{name}_closest_{stage}_iou"]=closest["iou"]
                        line[f"{name}_closest_{stage}_score"]=closest["score"]
            both=line["prior_hit"],line["trained_hit"]
            group={(True,True):"both",(True,False):"old_only",(False,True):"new_only",(False,False):"neither"}[both]
            line["overlap_group"]=group
            partitions[group]+=1
            details.append(line)
    fields=list(dict.fromkeys(key for row in details for key in row))
    with (audit/"targets.csv").open("w", newline="") as stream:
        writer=csv.DictWriter(stream,fieldnames=fields)
        writer.writeheader()
        writer.writerows(details)
    write_json(audit/"reproduction.json", dict(model_records=weights, original_target_partitions=dict(partitions),
          diagnostics=reasons, coordinate_checks=checks, archived_board_artifact=dict(path=str(board_probe),sha256=sha(board_probe)),
          configuration=dict(network=640,first_stage="source_canvas1280x960 + 1920-wide-source overlap tiles",
              detector_floor=FLOOR,matching_iou=.5,border_guard_px=2,merge_iou=.45,crop_multiplier=4,
              local_association_iou=.1,confidence=CONF,score="sqrt(global*local)"),
          scope="Historical label reproduction. Unmatched predictions must be adjudicated against complete labels.",
          candidate_limit="The observed trace begins after model TopK and score floor .05. No-nearby means no observed box with IoU >= .1.",
          label_export_note="Historical YOLO text used literal backslash-n. This audit normalized it for validation; new exports write real newlines."))
    print("HISTORICAL", {name:{k:weights[name][k] for k in ("tp","fn","unmatched")} for name in cache},
          dict(partitions), {k:dict(v) for k,v in reasons.items()}, flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--trace",action="store_true")
    args=parser.parse_args()
    main(args.work,args.trace)
