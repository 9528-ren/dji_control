"""Run the frozen flight detector on the authors' public TriCross-D2D archive."""

import argparse
from collections import Counter
import csv
import hashlib
import json
import math
import os
from pathlib import Path
from time import perf_counter
from zipfile import ZipFile

os.environ["YOLO_AUTOINSTALL"] = "false"

import cv2
import numpy as np
import torch

from scripts.compare_small_eval import positions
from scripts.field_adapt_data import ROOT, pixel_sha, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_edge import CandidateDetector, MICROBATCH, R1, R2, WORK as R3
from scripts.field_adapt_edge_report import OnnxViews, rect_checks
from scripts.field_adapt_eval import measure
from scripts.field_adapt_guard import guarded_inference
from scripts.public_joint_eval import match

WORK=Path("/media/stafff/data2/UDTA_validation/field_external_20261209")
TRAINING=R3.parent
REPO="https://github.com/vv0930/TriCross-D2D"
PAPER="https://www.mdpi.com/2504-446X/10/6/459"
WEIGHT_PUBLIC=TRAINING/"public_refine_20261209/runs/balanced_p2/weights/best.pt"
TRICROSS_IMAGES="TriCross-D2D/images/target_val"
TRICROSS_LABELS="TriCross-D2D/labels/target_val"
PROJECT_FIELD_CLIPS={"DJI_20261208103428_0006_V.MP4","DJI_20261208103456_0007_V.MP4"}
SIZE_BINS=("<8","8–16","16–32","≥32","no_complete_tile")


def frozen_configuration():
    freeze=R3/"guard_border_freeze.json"
    archive=read_json(R3/"guard_border_regression.json")
    deployment=read_json(R3/"export/guard_verification.json")
    expected=read_json(freeze)["choice"]["configuration"]
    assert deployment["configuration"]==expected
    assert archive["guard_sha256"]==sha(freeze)
    assert sha(Path(expected["primary_weight"]))==expected["primary_sha256"]
    assert expected["primary_sha256"]==expected["aux_sha256"]
    for role in ("primary","secondary"):
        assert sha(Path(deployment[f"{role}_onnx"]))==deployment[f"{role}_onnx_sha256"]
    return freeze,expected,deployment


def training_audit(work):
    freeze,config,_=frozen_configuration()
    report={}
    eval_frames={row["id"] for row in read_jsonl(R3/"guard_border_predictions.jsonl")}
    for directory in (R1,R2,R3):
        path=directory/"training_manifest.jsonl"
        rows=read_jsonl(path)
        dataset=[r for r in rows if r["split"]=="train"]
        flight=[r for r in dataset if r["source"] in PROJECT_FIELD_CLIPS]
        parents={row["parent"] for row in flight}
        report[directory.name]=dict(path=str(path),manifest_sha256=sha(path),
            train_images=len(dataset),field_images=len(flight),field_source_frames=len(parents),
            field_crop_types=Counter(row["kind"] for row in flight),
            field_clips=sorted({row["source"] for row in flight}),
            field_validation_rows=sum(row["split"]=="val" and row["source"] in PROJECT_FIELD_CLIPS for row in rows),
            locked_eval_parent_overlap=sorted(parents&eval_frames))
    assert not any(stage["locked_eval_parent_overlap"] for stage in report.values())
    r1=read_json(R1/"training_parameters.json")
    r2=read_json(R2/"training_parameters.json")
    r3=read_json(R3/"training_complete.json")
    assert Path(r1["initial"])==WEIGHT_PUBLIC and sha(WEIGHT_PUBLIC)==r1["sha256"]
    assert Path(r2["weights"]).parent.parent.parent.parent==R1
    r2_weights=read_json(R2/"training_complete.json")["weights"]
    assert r2_weights[config["primary_weight"]]==config["primary_sha256"]
    assert config["primary_sha256"] not in r3["weights"].values()
    public_records={}
    for name in ("field_p2_20261208","public_refine_20261209"):
        path=TRAINING/name/"manifest.jsonl"
        rows=read_jsonl(path)
        assert not any(row.get("source") in PROJECT_FIELD_CLIPS or "/UDTA_field/" in row["image"]
                       for row in rows)
        public_records[name]=dict(path=str(path),sha256=sha(path),
            train_sources=Counter(row["source"] for row in rows if row["split"]=="train"))
    init_public=read_json(TRAINING/"public_refine_20261209/training_parameters.json")
    assert sha(Path(init_public["initial"]))==init_public["initial_sha256"]
    assert init_public["manifest_sha256"]==public_records["public_refine_20261209"]["sha256"]
    write_json(work/"training_lineage.json",dict(current_freeze_path=str(freeze),
        current_weight=config["primary_weight"],current_weight_sha256=config["primary_sha256"],
        current_weight_used_project_flight=True,regression_frames=len(eval_frames),stages=report,
        previous_public_weights=str(WEIGHT_PUBLIC),previous_public_sha256=sha(WEIGHT_PUBLIC),
        prior_project_training_stages=public_records,field_split=read_json(R1/"split_lock.json")["segments"],
        scope="Training lists and files used by this project are auditable. Complete third-party pretraining manifests are unavailable. "
              "The latest thresholds and fallback rules were developed with project flight frames."))


def parse_label(payload,width,height):
    targets=[]
    for line in payload.decode("utf-8-sig").splitlines():
        if not line.strip():
            continue
        cls,cx,cy,w,h=map(float,line.split())
        if cls!=0 or not all(math.isfinite(v) for v in (cx,cy,w,h)) or min(w,h)<=0:
            raise ValueError(f"Invalid YOLO UAV label {line!r}")
        box=[(cx-w/2)*width,(cy-h/2)*height,(cx+w/2)*width,(cy+h/2)*height]
        if not (-.01<=box[0]<box[2]<=width+.01 and -.01<=box[1]<box[3]<=height+.01):
            raise ValueError(f"YOLO label lies outside source frame {line!r}")
        targets.append([max(0.,box[0]),max(0.,box[1]),min(width,box[2]),min(height,box[3])])
    return targets


def prior_image_fingerprints():
    cache=set()
    prior_paths=[TRAINING/"public_joint_20261208/prepared/trainval_manifest.jsonl",
                 TRAINING/"public_joint_20261208/prepared/test_manifest.jsonl",
                 TRAINING/"small_hardneg_20261208_r2/prepared/base_manifest.jsonl",
                 TRAINING/"small_hardneg_20261208_r2/prepared/test_manifest.jsonl",
                 TRAINING/"public_refine_20261209/manifest.jsonl",
                 TRAINING/"field_p2_20261208/manifest.jsonl",R1/"batch.json"]
    prior_paths.extend(directory/"training_manifest.jsonl" for directory in (R1,R2,R3))
    counts={}
    for path in prior_paths:
        values=read_json(path) if path.suffix==".json" else read_jsonl(path)
        digests={str(row[entry]) for row in values for entry in ("decoded_sha256","pixel_sha256","image_sha256")
                 if row.get(entry)}
        cache.update(digests)
        counts[str(path)]=len(digests)
    return cache,counts


def prepare(work):
    directory=work/"target_val"
    directory.mkdir(parents=True,exist_ok=True)
    upstream=read_json(work/"source/upstream_commit.json")
    archive_path=work/"source/TriCross-D2D.zip"
    license_path=work/"source/LICENSE"
    assert "MIT License" in license_path.read_text()
    prior_hashes,prior_counts=prior_image_fingerprints()
    rows=[]
    pixels=[]
    lookup=set()
    overlaps=[]
    with ZipFile(archive_path) as archive:
        images=sorted(info for info in archive.namelist()
                      if info.startswith(TRICROSS_IMAGES+"/") and info.endswith(".jpg"))
        labels={info for info in archive.namelist()
                if info.startswith(TRICROSS_LABELS+"/") and info.endswith(".txt")}
        assert len(images)==len(labels)>0
        for member in images:
            name=Path(member).name
            assert member==f"{TRICROSS_IMAGES}/{name}" and name not in lookup
            lookup.add(name)
            label=f"{TRICROSS_LABELS}/{Path(name).stem}.txt"
            labels.remove(label)
            contents=archive.read(member)
            image=cv2.imdecode(np.frombuffer(contents,dtype=np.uint8),cv2.IMREAD_COLOR)
            if image is None:
                raise ValueError(member)
            height,width=image.shape[:2]
            truth=parse_label(archive.read(label),width,height)
            encoded_hash=hashlib.sha256(contents).hexdigest()
            pixel_hash=pixel_sha(image)
            if encoded_hash in prior_hashes or pixel_hash in prior_hashes:
                overlaps.append(name)
            destination=directory/name
            destination.write_bytes(contents)
            rows.append(dict(id=Path(name).stem,image=str(destination),width=width,height=height,
                truth=truth,review={"ignore":[]},source="TriCross-D2D",split="target_val_preview",
                weather="fog" if "_fog" in name else "other",image_member=member,label_member=label,
                image_sha256=encoded_hash,pixel_sha256=pixel_hash))
            gray=cv2.cvtColor(image,cv2.COLOR_BGR2GRAY)
            pixels.append(cv2.resize(gray,(64,36),interpolation=cv2.INTER_AREA).astype(np.float32))
    assert not labels and not overlaps
    groups=[]
    for left,gray in enumerate(pixels):
        for right,other in enumerate(pixels[:left]):
            if np.abs(gray-other).mean()<2.5:
                groups.append([rows[right]["id"],rows[left]["id"]])
    write_json(work/"manifest.json",rows)
    write_json(work/"source_audit.json",dict(dataset="TriCross-D2D",repository=REPO,paper=PAPER,
        change=upstream["sha"],license="MIT repository license",license_sha256=sha(license_path),
        archive_sha256=sha(archive_path),frames=len(rows),targets=sum(len(r["truth"]) for r in rows),
        archive_members=len(rows)*2,image_shapes=sorted({f"{r['width']}x{r['height']}" for r in rows}),
        actual_split=TRICROSS_IMAGES,weather=Counter(row["weather"] for row in rows),
        no_target_frames=sum(not r["truth"] for r in rows),
        duplicate_decoded_frames=len(rows)-len({r["pixel_sha256"] for r in rows}),
        scene_similarity_pairs_mae_below_2_5=groups,prior_manifest_fingerprint_counts=prior_counts,
        exact_overlap_with_available_prior_fingerprints=overlaps,
        limitations="This is every image in the public GitHub archive, not the complete paper benchmark. "
                    "The archive does not identify original recording groups. Third-party pretrained image lists are unavailable."))
    training_audit(work)
    print("PREPARED",len(rows),sum(len(r["truth"]) for r in rows),len(groups),flush=True)


def score_predictions(rows):
    targets=tp=fp=0
    bins={key:dict(targets=0,tp=0) for key in SIZE_BINS}
    for row in rows:
        predictions=row["predictions"]["guarded"]["boxes"]
        matched,used=match(row["truth"],predictions)
        targets+=len(row["truth"])
        tp+=len(matched)
        fp+=len(predictions)-len(used)
        gain=min(1.,1280/row["width"])
        w,h=round(gain*row["width"]),round(gain*row["height"])
        for i,(a,b,c,d) in enumerate(row["truth"]):
            fits=any(a*gain>=x and c*gain<=min(w,x+640) and b*gain>=y and d*gain<=min(h,y+640)
                     for x in positions(w,640) for y in positions(h,640))
            size=gain*min(c-a,d-b)
            group=SIZE_BINS[4] if not fits else SIZE_BINS[0] if size<8 else SIZE_BINS[1] if size<16 else SIZE_BINS[2] if size<32 else SIZE_BINS[3]
            bins[group]["targets"]+=1
            bins[group]["tp"]+=int(i in matched)
    times=[r["predictions"]["guarded"]["ms"] for r in rows]
    return dict(frames=len(rows),targets=targets,tp=tp,fp=fp,fn=targets-tp,
        precision=tp/(tp+fp) if tp+fp else 0.,recall=tp/targets if targets else 0.,
        bins=bins,activated=sum(r["used_rescue"] for r in rows),
        median_ms=float(np.median(times)),p95_ms=float(np.percentile(times,95)))


def infer_rows(work, name, backend, pair, configuration, weight_sha256):
    detectors=pair
    rows=read_json(work/"manifest.json")
    data=[]
    path=work/f"{name}.jsonl"
    partial=path.with_suffix(".partial")
    with partial.open("w") as stream:
        for row in rows:
            image=cv2.imread(row["image"])
            assert pixel_sha(image)==row["pixel_sha256"]
            if backend=="GPU":
                (boxes,views,used),elapsed=measure(lambda:guarded_inference(*detectors,image,configuration))
            else:
                started=perf_counter()
                boxes,views,used=guarded_inference(*detectors,image,configuration)
                elapsed=(perf_counter()-started)*1000
            saved={**row,"used_rescue":used,"weight_sha256":weight_sha256,
                   "predictions":{"guarded":dict(boxes=boxes,views=views,ms=elapsed)}}
            stream.write(json.dumps(saved)+"\n")
            data.append(saved)
            if len(data)%8==0:
                print("EVALUATED",name,len(data),len(rows),flush=True)
    partial.replace(path)
    metrics=score_predictions(data)
    write_json(work/f"{name}_metrics.json",metrics)
    print("METRICS",name,{k:metrics[k] for k in ("tp","fp","fn","precision","recall")},flush=True)
    return data


def exported(work):
    _,configuration,assets=frozen_configuration()
    primary=OnnxViews(Path(assets["primary_onnx"]))
    secondary=OnnxViews(Path(assets["secondary_onnx"]))
    warm=np.zeros((640,640,3),dtype=np.uint8)
    primary.predict_batch([warm])
    secondary.predict_batch([warm])
    infer_rows(work,"latest_onnx","CPU",(primary,secondary),configuration,configuration["primary_sha256"])


def cuda_control(work):
    _,configuration,_=frozen_configuration()
    models={"latest_cuda":Path(configuration["primary_weight"]),"public_only_cuda":WEIGHT_PUBLIC}
    for name,weights in models.items():
        pair=CandidateDetector(weights,"one"),CandidateDetector(weights,"many")
        zeros=[np.zeros((640,640,3),dtype=np.uint8)]*MICROBATCH
        for detector in pair:
            detector.predict_batch(zeros)
        infer_rows(work,name,"GPU",pair,configuration,sha(weights))
        del pair
        torch.cuda.empty_cache()


def evidence_panels(work, rows):
    panels=[]
    cases=work/"examples"
    cases.mkdir(exist_ok=True)
    for row in rows:
        frame=cv2.imread(row["image"])
        predictions=row["predictions"]["guarded"]["boxes"]
        matched,used=match(row["truth"],predictions)
        colors=[(15,144,255) if i not in used else (235,200,45) for i in range(len(predictions))]
        colors_and_boxes=list(zip(colors,predictions))
        colors_and_boxes.extend(((78,243,108),b) for b in row["truth"])
        height,width=frame.shape[:2]
        overview=cv2.resize(frame,(512,288),interpolation=cv2.INTER_AREA)
        for color,(x,y,u,v,*_) in colors_and_boxes:
            cv2.rectangle(overview,(round(x*512/width),round(y*288/height)),
                          (round(u*512/width),round(v*288/height)),color,2)
        detail=np.zeros((136,512,3),dtype=np.uint8)
        if row["truth"]:
            a,b,c,d=row["truth"][0]
            w=max(138,round((c-a)*2.2))
            h=max(92,round(w*.56))
            x=max(0,min(width-w,round((a+c-w)/2)))
            y=max(0,min(height-h,round((b+d-h)/2)))
            zoom=cv2.resize(frame[y:y+h,x:x+w],(222,126),interpolation=cv2.INTER_LINEAR)
            for color,(u,v,s,t,*_) in colors_and_boxes:
                if min(x+w,s)>max(x,u) and min(y+h,t)>max(y,v):
                    cv2.rectangle(zoom,(round((u-x)*222/w),round((v-y)*126/h)),
                                  (round((s-x)*222/w),round((t-y)*126/h)),color,1)
            detail[5:131,5:227]=zoom
        for text,y in ((row["id"],24),(f"TP {len(matched)}   FP {len(predictions)-len(used)}   FN {len(row['truth'])-len(matched)}",60),
                       ("Label | Match | Unmatched",94)):
            cv2.putText(detail,text,(238,y),cv2.FONT_HERSHEY_SIMPLEX,.50,(230,235,245),1,cv2.LINE_AA)
        pane=np.vstack((overview,detail))
        assert cv2.imwrite(str(cases/f"{row['id']}.jpg"),pane)
        panels.append(pane)
    for start in range(0,len(panels),8):
        group=panels[start:start+8]
        group.extend([np.zeros_like(group[0])]*(-len(group)%2))
        sheet=np.vstack([np.hstack(group[i:i+2]) for i in range(0,len(group),2)])
        assert cv2.imwrite(str(work/f"contact_{start//8}.jpg"),sheet)


def export_report(work):
    freeze,configuration,deployed=frozen_configuration()
    names=("latest_onnx","latest_cuda","public_only_cuda")
    banks=[read_jsonl(work/f"{name}.jsonl") for name in names]
    stats={name:score_predictions(rows) for name,rows in zip(names,banks,strict=True)}
    latest,reference,alternative=banks
    assert all(a["id"]==b["id"]==c["id"] and a["truth"]==b["truth"]==c["truth"]
               for a,b,c in zip(latest,reference,alternative,strict=True))
    comparisons=[]
    per_frame=[]
    for group in zip(*banks,strict=True):
        cpu,gpu,_=group
        check=rect_checks(gpu["predictions"]["guarded"]["boxes"],cpu["predictions"]["guarded"]["boxes"])
        comparisons.append(dict(id=cpu["id"],**check,same_trigger=cpu["used_rescue"]==gpu["used_rescue"]))
        row=dict(id=cpu["id"],annotated=len(cpu["truth"]))
        for name,tagged in zip(names,group,strict=True):
            predictions=tagged["predictions"]["guarded"]["boxes"]
            hits,assigned=match(tagged["truth"],predictions)
            row.update({f"{name}_tp":len(hits),f"{name}_fp":len(predictions)-len(assigned),
                        f"{name}_fn":len(tagged["truth"])-len(hits),f"{name}_aux":tagged["used_rescue"]})
        per_frame.append(row)
    with (work/"per_frame.csv").open("w",newline="") as stream:
        writer=csv.DictWriter(stream,fieldnames=list(per_frame[0]))
        writer.writeheader()
        writer.writerows(per_frame)
    evidence_panels(work,latest)
    provenance=read_json(work/"training_lineage.json")
    sources=read_json(work/"source_audit.json")
    write_json(work/"summary.json",dict(results=stats,onnx_cuda_parity=comparisons,
        config_sha256=sha(freeze),manifest_sha256=sha(work/"manifest.json"),
        primary_onnx_sha256=deployed["primary_onnx_sha256"],secondary_onnx_sha256=deployed["secondary_onnx_sha256"],
        current_checkpoint_sha256=configuration["primary_sha256"],public_checkpoint_sha256=sha(WEIGHT_PUBLIC),
        evidence_only=True,thresholds_fitted_on_this_dataset=False,training_jobs_this_round=0))
    current=stats["latest_onnx"]
    labels={"latest_onnx":"当前双 ONNX，桌面 CPU","latest_cuda":"当前权重，同算法 GPU 复算",
            "public_only_cuda":"公开训练对照，同算法 GPU"}
    lines=["# TriCross-D2D 独立外测与权重审计","",
           f"冻结方案在作者直接公开的 {sources['frames']} 帧中命中 {current['tp']} 个目标，"
           f"精确率 {current['precision']:.1%}，召回率 {current['recall']:.1%}。"
           "本轮仅做推理，权重、切片和所有阈值沿用冻结版本。以 IoU ≥0.5 做一对一匹配。","",
           "| 方案 | 命中 | 误检框 | 漏检 | 精确率 | 召回率 |",
           "|---|---:|---:|---:|---:|---:|"]
    for name,case in stats.items():
        lines.append(f"| {labels[name]} | {case['tp']} | {case['fp']} | {case['fn']} | "
                     f"{case['precision']:.1%} | {case['recall']:.1%} |")
    matched=sum(r["passed"] and r["same_trigger"] for r in comparisons)
    lines+=["",f"目前权重的 CPU ONNX 与 GPU PyTorch 在 {matched}/{len(comparisons)} 帧上通过检测框、分数和补检触发一致性检查。"
             f"ONNX 端补检触发 {current['activated']}/{current['frames']} 帧。"
             f"CPU 离线推理中位耗时 {current['median_ms']:.1f} ms，P95 {current['p95_ms']:.1f} ms。"
             "GPU 对照表的精度结果使用同一份后处理。","",
             "| 1280 宽切片中目标短边 | 当前命中 / 总数 | 公开训练对照命中 / 总数 |",
             "|---|---:|---:|"]
    for name in SIZE_BINS:
        a,b=current["bins"][name],stats["public_only_cuda"]["bins"][name]
        if a["targets"]:
            display="切片中无完整视图" if name=="no_complete_tile" else f"{name} 像素"
            lines.append(f"| {display} | {a['tp']}/{a['targets']} | {b['tp']}/{b['targets']} |")
    lines+=["","## 数据来源与独立性","",
             "TriCross-D2D 由 Mavic 3T 广角从空中拍摄其他无人机。"
             "本次使用作者仓库 ZIP 中全部 target_val 样本，32 张图均为真实飞行图像上的合成雾版本。"
             "仓库附 MIT 许可证。样本均为完整 1920×1080 画面，每张 1 个官方无人机目标，含 0 张无目标图。"
             "论文完整 Target_val 为 1,000 张。作者仓库的这份 ZIP 未附原始录像序列映射。"
             f" [原始论文]({PAPER}) · [作者仓库]({REPO}) · [许可证]({REPO}/blob/{sources['change']}/LICENSE)","",
             "与既有项目训练、验证清单里可取到的图像哈希比对，发现 0 张完全一致的图像。"
             "公开基座的已披露训练来源包括 DUT Anti-UAV、Det-Fly、AOT、AOD-4 和 Seraphim。"
             "第三方权重的完整逐图训练记录无法由本机验证。"
             " [基座作者的训练记录](https://github.com/lkw-k/yolo26-drone-detection)","",
             "## 训练来源审计","",
             "| 训练阶段 | 项目实飞原帧 | 实飞派生训练图 |",
             "|---|---:|---:|"]
    for position,(name,stage) in enumerate(provenance["stages"].items(),1):
        lines.append(f"| 第 {position} 轮实飞适配 | {stage['field_source_frames']} | {stage['field_images']} |")
    lines+=["","当前冻结的两个检测头共用第二轮权重。第三轮输电塔对照也使用了项目录像，"
             "但最终冻结配置的权重哈希对应第二轮检查点。两段项目实飞录像的训练截取区间和清单见审计文件。"
             "28 张历史回归帧按原帧 ID 与训练清单的父帧 ID 比对，交集为 0；同一录像的开发段参与了权重训练和工作点选择。","",
             "公开权重对照使用实飞适配前的 balanced_p2 权重。其可审计的项目训练阶段的输入来自公开数据，"
             "本轮保持与当前算法相同的工作点。该工作点曾使用项目开发帧选择。","",
             "[样本清单](manifest.json) · [权重谱系与训练用帧审计](training_lineage.json) · [逐帧计数](per_frame.csv) "
             "· [对照叠图](contact_0.jpg) · [结果和模型哈希](summary.json) · [复现命令](commands.txt)"]
    (work/"report.md").write_text("\n".join(lines)+"\n")
    commands=[f"cd {ROOT}",f'work="{work}"',""]
    for stage in ("prepare","onnx","control","report"):
        commands.append(f'bash scripts/run_env.sh -m scripts.field_external_validation --work "$work" --stage {stage}')
    (work/"commands.txt").write_text("\n".join(commands)+"\n")
    print("REPORT",work/"report.md",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("prepare","onnx","control","report"),required=True)
    args=parser.parse_args()
    cv2.setNumThreads(2)
    torch.set_num_threads(4)
    {"prepare":prepare,"onnx":exported,"control":cuda_control,"report":export_report}[args.stage](args.work)
