"""Build the replay evidence bundle from the frozen engineering evaluation."""

import argparse
from collections import defaultdict
import csv
from pathlib import Path

import cv2
import matplotlib
import numpy as np

matplotlib.use("Agg")
from matplotlib import pyplot as plt

from scripts.field_engineering_eval import MODELS, WORK, read_json, read_jsonl, sha, views, write_json
from scripts.field_adapt_eval import count_frame
from scripts.public_joint_eval import box_iou


def loaded(work, split, model):
    suffix="archive_onnx" if model=="archive_full640" else model
    return {row["id"]:row for row in read_jsonl(work/f"{split}_{suffix}.jsonl")}


def evidence_tables(work, frozen, evaluation):
    assert evaluation["freeze_sha256"]==sha(work/"freeze.json") and frozen["match_iou"]==.5
    output=[]
    for model,detail in evaluation["results"].items():
        threshold=detail["threshold"]
        held=loaded(work,"public_test",model)|loaded(work,"project_regression",model)
        for domain in detail["datasets"]:
            for target in read_json(work/f"misses_{model}_{domain}.json")["targets"]:
                row=held[target["id"]]
                short=min(target["truth"][2]-target["truth"][0],target["truth"][3]-target["truth"][1])
                ref=min(1.,1280/row["width"],960/row["height"])*.5*short
                output.append(dict(model=model,domain=domain,source=row["source"],id=row["id"],
                    time_s=row.get("time_s",row.get("timestamp_s")),frozen_cutoff=threshold,
                    raw_short_px=round(short,3),reference_640_short_px=round(ref,3),
                    target_box=target["truth"],reason=target["reason"],max_iou=round(target["max_iou"],4),
                    best_candidate=target["nearest"],detector_ms=round(row["inference"]["ms"],3)))
    with (work/"targets_by_frame.csv").open("w",newline="",encoding="utf-8-sig") as stream:
        writer=csv.DictWriter(stream,fieldnames=output[0].keys())
        writer.writeheader()
        writer.writerows(output)


def plot_curves(work):
    curves=read_json(work/"development_curves.json")
    profiles={"stock_s_rect1280":"YOLO26s full frame", "stock_s_zoom1280":"YOLO26s cropped",
              "public_n_full1280":"YOLO26n-P2 full frame", "public_s_lowlight1280":"YOLO26s-P2 low light"}
    fig,axes=plt.subplots(1,2,figsize=(11.5,4.2),layout="constrained")
    for axis,domain,title in zip(axes,("development","fred_dev"),("Public development", "FRED development only"),strict=True):
        for name,label in profiles.items():
            points=[p[domain] for p in curves[name] if p[domain]["tp"]+p[domain]["fp"]]
            if points:
                axis.plot([p["recall"]*100 for p in points],[p["precision"]*100 for p in points],label=label)
        axis.set(title=title,xlabel="Recall (%)",ylabel="Precision (%)",ylim=(0,102))
        axis.grid(alpha=.24)
        axis.legend(loc="upper right",fontsize=8)
    fig.savefig(work/"development_pr.png",dpi=150)
    plt.close(fig)


def draw_boxes(image,boxes,color,scale):
    for box in boxes:
        a,b,c,d=map(lambda p:round(p*scale),box[:4])
        cv2.rectangle(image,(a,b),(c,d),color,2,cv2.LINE_AA)


def show_case(row,threshold):
    image=cv2.imread(row["image"])
    if image is None:
        raise FileNotFoundError(row["image"])
    resize=min(512/image.shape[1],320/image.shape[0])
    display=cv2.resize(image,(round(image.shape[1]*resize),round(image.shape[0]*resize)),interpolation=cv2.INTER_AREA)
    truth=row["truth"]
    pred=[p for p in row["inference"]["boxes"] if p[4]>=threshold]
    draw_boxes(display,truth,(88,225,37),resize)
    draw_boxes(display,pred,(80,61,250),resize)
    tile=np.full((350,512,3),25,np.uint8)
    tile[30:30+display.shape[0],:display.shape[1]]=display
    hits,fp,_=count_frame(truth,row.get("review",{}).get("ignore",[]),pred,threshold)
    time=row.get("time_s",row.get("timestamp_s"))
    source=row["domain"]+(f" {time:.2f}s" if time is not None else "")
    cv2.putText(tile,f"{source}  TP {len(hits)}  FP {fp}  GT {len(truth)}",(10,20),
                cv2.FONT_HERSHEY_SIMPLEX,.49,(230,230,230),1,cv2.LINE_AA)
    return tile


def sample_sheet(work, chosen):
    name,threshold=chosen["name"],chosen["threshold"]
    held=loaded(work,"public_test",name)
    project=list(loaded(work,"project_regression",name).values())
    selection=[]
    for domain in ("fred_holdout","fog_regression"):
        rows=[r for r in held.values() if r["domain"]==domain]
        hit=next(r for r in rows if count_frame(r["truth"],[],r["inference"]["boxes"],threshold)[0])
        miss=next(r for r in rows if r["truth"] and not count_frame(r["truth"],[],r["inference"]["boxes"],threshold)[0])
        selection.extend((hit,miss))
    selection.extend((project[0],project[-1]))
    views=[show_case(row,threshold) for row in selection]
    cv2.imwrite(str(work/"frozen_examples.jpg"),np.vstack([np.hstack(views[i:i+2]) for i in range(0,len(views),2)]))
    (work/"frozen_examples.txt").write_text("\n".join(row["id"] for row in selection)+"\n")


def inspect_classes(work, frozen):
    """Inspect the same frozen views at a lower capture floor for failure diagnosis."""
    import torch
    from ultralytics import YOLO

    choice=frozen["choices"][0]
    profile=choice["profile"]
    assert profile[0]=="stock_s" and sha(MODELS["stock_s"])==frozen["weights"]["stock_s"]["sha256"]
    model=YOLO(str(MODELS["stock_s"]))
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    sample=read_json(work/"locked_project_regression.json")
    sample.extend(r for r in read_json(work/"public_holdout.json") if r["domain"]=="fog_regression")
    findings=[]
    for row in sample:
        image=cv2.imread(row["image"])
        source,locations,sx,sy=views(image,profile)
        multilevel=[]
        for start in range(0,len(locations),4):
            tiles=locations[start:start+4]
            inputs=[source[b:d,a:c] for a,b,c,d in tiles]
            detections=model.predict(inputs,imgsz=list(profile[1:3]),rect=False,device=0,
                                     conf=.002,max_det=300,nms=False,verbose=False)
            for (a,b,_,_),result in zip(tiles,detections,strict=True):
                for x,y,u,v,score,class_id in result.boxes.data.cpu().tolist():
                    multilevel.append([(x+a)/sx,(y+b)/sy,(u+a)/sx,(v+b)/sy,score,int(class_id)])
        ious=box_iou(row["truth"],[p[:4] for p in multilevel])
        for scores,target in zip(ious,row["truth"],strict=True):
            by_label={}
            for j in np.flatnonzero(scores>=.5):
                box=multilevel[j]
                name=model.names[box[5]].lower()
                if name not in by_label or by_label[name]["score"]<box[4]:
                    by_label[name]=dict(score=box[4],iou=float(scores[j]),box=box[:4])
            findings.append(dict(id=row["id"],domain=row["domain"],time_s=row.get("time_s"),
                                 truth=target,classes_with_iou_ge_05=by_label))
    counts=defaultdict(dict)
    for domain in sorted({f["domain"] for f in findings}):
        group=[f["classes_with_iou_ge_05"] for f in findings if f["domain"]==domain]
        counts[domain]=dict(targets=len(group),any_class=sum(bool(x) for x in group),
            drone_at_002=sum("drone" in x for x in group),
            drone_at_02=sum(x.get("drone",{}).get("score",0.)>=.02 for x in group),
            other_class_only=sum(bool(x) and "drone" not in x for x in group))
    write_json(work/"frozen_class_diagnostics.json",dict(profile=profile,capture_floor=.002,
        scope="Post-freeze diagnostics only, before class selection, tile filtering and merge.",
        counts=counts,findings=findings))
    print("CLASS_DIAGNOSTICS",dict(counts),flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--class-diagnostics",action="store_true")
    args=parser.parse_args()
    frozen=read_json(args.work/"freeze.json")
    evaluation=read_json(args.work/"evaluation.json")
    evidence_tables(args.work,frozen,evaluation)
    plot_curves(args.work)
    sample_sheet(args.work,frozen["choices"][0])
    if args.class_diagnostics:
        inspect_classes(args.work,frozen)
