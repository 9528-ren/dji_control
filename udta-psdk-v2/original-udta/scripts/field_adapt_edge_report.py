"""Package and verify the low-score, tile and tower experiments."""

import argparse
import csv
import math
import os
from pathlib import Path
import shutil
import subprocess

os.environ["YOLO_AUTOINSTALL"]="false"

import cv2
import imageio_ffmpeg
import numpy as np

from scripts.field_adapt_audit import best_box
from scripts.field_adapt_data import ROOT, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_deliver import draw
from scripts.field_adapt_edge import LOW, R1, R2, WORK, apply_profile, begin, capture
from scripts.field_adapt_eval import count_frame, rank
from scripts.field_adapt_guard import guarded_inference
from scripts.public_joint_eval import box_iou, source_canvas

NAMES = {"previous":"上轮冻结","selected":"整段一对多","tower_trained":"输电塔微调后整段一对多",
         "same_config_previous_weight":"同配置使用上轮权重","guard":"条件补检",
         "guard_refined":"加入跨头复核","guard_border":"跨头复核＋切片边缘补检"}


def load(work):
    begin(work)
    case=read_json(work/"freeze.json")
    results=read_json(work/"regression.json")
    assert results["frozen_sha256"]==sha(work/"freeze.json")
    assert results["labels_sha256"]==sha(R1/"review/evaluation.json")
    return case,results


def rect_checks(expected, actual):
    if len(expected)!=len(actual):
        return dict(passed=False,expected=len(expected),actual=len(actual),min_iou=None,max_score_error=None)
    if not expected:
        return dict(passed=True,expected=0,actual=0,min_iou=1.,max_score_error=0.)
    overlaps=box_iou([row[:4] for row in expected],[row[:4] for row in actual])
    closest=overlaps.argmax(axis=1)
    iou=float(overlaps[np.arange(len(expected)),closest].min())
    error=float(max(abs(a[4]-actual[j][4]) for a,j in zip(expected,closest,strict=True)))
    passed=len(set(closest))==len(expected) and iou>=.99 and error<=.01
    return dict(passed=passed,expected=len(expected),actual=len(actual),min_iou=iou,max_score_error=error)


class OnnxViews:
    def __init__(self,path):
        from scripts.field_p2_export import OnnxCpu, decode, prepare

        self.model=OnnxCpu(str(path))
        self.decode=decode
        self.prepare=prepare
        assert self.model.session.get_inputs()[0].shape==[1,3,640,640]
        assert self.model.session.get_outputs()[0].shape==[1,300,6]

    def predict_batch(self, images):
        result=[]
        for tile in images:
            ready,gain,left,top=self.prepare(tile,640,640)
            rows=self.decode(self.model.infer(ready),LOW,gain,left,top,tile.shape)
            result.append([row[:5] for row in rows if row[5]==0])
        return result


def export_model(work):
    import torch
    from scripts.field_p2_export import YOLO
    import onnx as onnx_runtime_dependency

    frozen,_=load(work)
    case=frozen["choice"]
    path=Path(case["weight"])
    assert sha(path)==case["weight_sha256"]
    folder=work/"export"
    folder.mkdir(exist_ok=True)
    destination=folder/"detector.pt"
    shutil.copy2(path,destination)
    torch.set_num_threads(4)
    head,layout,_,_=case["profile"]
    export_nms=head=="many"
    options=dict(format="onnx",imgsz=640,opset=13,device="cpu",dynamic=False,
                 simplify=False,nms=export_nms,conf=LOW,iou=.45,max_det=300)
    onnx=Path(YOLO(str(destination)).export(**options))
    adapter=OnnxViews(onnx)
    records=read_jsonl(work/"regression_selected.jsonl")[::5]
    comparisons=[]
    for row in records:
        image=cv2.imread(row["image"])
        expected=[b for b in row["predictions"][case["recipe"]]["boxes"] if b[4]>=case["threshold"]]
        direct=apply_profile(capture(adapter,image,layout),case["profile"])
        aligned=rect_checks(expected,[b for b in direct if b[4]>=case["threshold"]])
        canvas,_,(left,top,right,bottom)=source_canvas(image,[])
        h,w=image.shape[:2]
        sx,sy=w/(right-left),h/(bottom-top)
        inner=apply_profile(capture(adapter,canvas[top:bottom,left:right],layout),case["profile"])
        converted=[[a*sx,b*sy,c*sx,d*sy,s] for a,b,c,d,s in inner if s>=case["threshold"]]
        board=rect_checks(expected,converted)
        comparisons.append(dict(id=row["id"],desktop=aligned,board_content=board,
                                content_rectangle=[left,top,right,bottom]))
    metadata=dict(onnx=str(onnx),onnx_sha256=sha(onnx),torch=str(destination),torch_sha256=sha(destination),
                  export_library=onnx_runtime_dependency.__version__,
                  export_args=options,profile=case["profile"],threshold=case["threshold"],
                  board_scope="CPU ONNX test on ideal 1280x960 source geometry. TensorRT and actual live input require board verification.",
                  comparisons=comparisons)
    write_json(folder/"verification.json",metadata)
    print("EXPORTED",sum(r["desktop"]["passed"] for r in comparisons),
          sum(r["board_content"]["passed"] for r in comparisons),len(comparisons),flush=True)


def collect_guard_results(work):
    runs={}
    for name in ("guard","guard_refined","guard_border"):
        path=work/f"{name}_regression.json"
        if path.exists():
            result=read_json(path)
            assert result["guard_sha256"]==sha(work/f"{name}_freeze.json")
            assert result["labels_sha256"]==sha(R1/"review/evaluation.json")
            runs[name]=result
    return runs


def export_guard(work):
    _,results=load(work)
    runs=collect_guard_results(work)
    if not runs:
        return
    name=max(runs,key=lambda label:rank(runs[label]["metrics"]))
    configuration=read_json(work/f"{name}_freeze.json")["choice"]["configuration"]
    previous=read_json(R2/"export/iteration.json")
    auxiliary=read_json(work/"export/verification.json")
    assert previous["pytorch_sha256"]==configuration["primary_sha256"]
    assert auxiliary["torch_sha256"]==configuration["aux_sha256"] and auxiliary["export_args"]["nms"]
    primary_onnx=work/"export/primary_one_to_one.onnx"
    secondary_onnx=Path(auxiliary["onnx"])
    shutil.copy2(previous["onnx_path"],primary_onnx)
    p,q=OnnxViews(primary_onnx),OnnxViews(secondary_onnx)
    predictions=read_jsonl(work/f"{name}_predictions.jsonl")
    chosen_ids={r["id"] for r in predictions[::5]}
    chosen_ids.update(r["id"] for r in [r for r in predictions if r["used_rescue"]][:4])
    checks=[]
    for row in predictions:
        if row["id"] not in chosen_ids:
            continue
        image=cv2.imread(row["image"])
        box=row["predictions"]["guarded"]["boxes"]
        direct,views,called=guarded_inference(p,q,image,configuration)
        desktop=rect_checks(box,direct)
        canvas,_,(left,top,right,bottom)=source_canvas(image,[])
        w,h=image.shape[1],image.shape[0]
        sx,sy=w/(right-left),h/(bottom-top)
        board,_,called_on_board=guarded_inference(p,q,canvas[top:bottom,left:right],configuration)
        mapped=[[a*sx,b*sy,c*sx,d*sy,s] for a,b,c,d,s in board]
        emulated=rect_checks(box,mapped)
        checks.append(dict(id=row["id"],desktop=desktop,board_content=emulated,views=views,
                           fallback=called,agrees_when_called=called==called_on_board==row["used_rescue"]))
    write_json(work/"export/guard_verification.json",dict(name=name,configuration=configuration,
        primary_onnx=str(primary_onnx),primary_onnx_sha256=sha(primary_onnx),
        secondary_onnx=str(secondary_onnx),secondary_onnx_sha256=sha(secondary_onnx),comparisons=checks,
        baseline_metrics=results["results"]["previous"]["metrics"],regression_metrics=runs[name]["metrics"],
        scope="The edited pipeline was verified on desktop ONNX. Source crop and padding were modeled, not captured on the board."))
    print("GUARD_EXPORTED",name,sum(r["desktop"]["passed"] for r in checks),
          sum(r["board_content"]["passed"] for r in checks),len(checks),flush=True)


def replay(work):
    _,results=load(work)
    cases=results["results"]
    banks=[read_jsonl(R2/"predictions/evaluation_iteration.jsonl")]
    banks.extend(read_jsonl(work/f"regression_{name}.jsonl") for name in cases if name!="previous")
    runs=collect_guard_results(work)
    captions={}
    if runs:
        best=max(runs,key=lambda label:rank(runs[label]["metrics"]))
        cfg=read_json(work/f"{best}_freeze.json")["choice"]["configuration"]
        suffix=" | edge 0.050" if cfg.get("recover_border_pair") else ""
        captions[best]=f"Main {cfg['primary_threshold']:.4f} | auxiliary {cfg['rescue_threshold']:.3f}{suffix}"
        cases=dict((("previous",cases["previous"]),("selected",cases["selected"]),
                    (best,dict(recipe="guarded",threshold=0.,metrics=runs[best]["metrics"]))))
        banks=[banks[0],banks[1],read_jsonl(work/f"{best}_predictions.jsonl")]
    path=work/"regression_replay.mp4"
    pending=path.with_suffix(".partial.mp4")
    ffmpeg=imageio_ffmpeg.get_ffmpeg_exe()
    command=[ffmpeg,"-v","error","-y","-f","rawvideo","-pixel_format","bgr24","-video_size",f"{640*len(banks)}x528",
             "-framerate","2","-i","-","-r","24","-c:v","libx264","-threads","4","-preset","fast",
             "-crf","20","-pix_fmt","yuv420p","-movflags","+faststart",str(pending)]
    detail=[]
    errors=[]
    examples=work/"examples"
    examples.mkdir(exist_ok=True)
    with subprocess.Popen(command,stdin=subprocess.PIPE) as encoder:
        try:
            for group in zip(*banks,strict=True):
                row=group[1]
                assert all(sample["id"]==row["id"] and sample["truth"]==row["truth"] for sample in group)
                frame=cv2.imread(row["image"])
                record=dict(frame=row["frame"],time_s=row["time_s"],source=row["source"],id=row["id"])
                panels=[]
                for (name,case),sample in zip(cases.items(),group,strict=True):
                    recipe,threshold=case["recipe"],case["threshold"]
                    boxes=sample["predictions"][recipe]["boxes"]
                    matched,fp,_=count_frame(row["truth"],row["review"]["ignore"],boxes,threshold)
                    fn=len(row["truth"])-len(matched)
                    record.update({f"{name}_tp":len(matched),f"{name}_fp":fp,f"{name}_fn":fn})
                    panels.append(draw(frame,sample,recipe,name.upper(),threshold,caption=captions.get(name)))
                    if name=="selected" and (fn or fp):
                        head,layout,_,_=case["profile"]
                        views=row["raw"][f"{head}/{layout}"]["views"]
                        observed=[b for view in views for key in ("accepted","rejected") for b in view[key]]
                        errors.append({**record,"observed_candidates":len(observed),
                            "nearest_observed":[best_box(target,observed) for target in row["truth"]],
                            "nearest_after_merge":[best_box(target,boxes) for target in row["truth"]],
                            "boxes_at_threshold":[b for b in boxes if b[4]>=threshold]})
                    if name in runs and (fn or fp):
                        errors.append({**record,"scheme":name,"tp":len(matched),"fp":fp,"fn":fn,
                            "called_auxiliary":sample["used_rescue"],"boxes_at_threshold":boxes,
                            "nearest_after_merge":[best_box(target,boxes) for target in row["truth"]]})
                panel=np.hstack(panels)
                encoder.stdin.write(panel.tobytes())
                if any(record[f"{name}_fp"] or record[f"{name}_fn"] for name in cases):
                    assert cv2.imwrite(str(examples/f"{row['frame']:06d}.jpg"),panel)
                detail.append(record)
        finally:
            encoder.stdin.close()
        if encoder.wait():
            raise RuntimeError("Replay encoding failed")
    pending.replace(path)
    subprocess.run([ffmpeg,"-v","error","-xerror","-i",str(path),"-f","null","-"],check=True)
    with (work/"regression_by_frame.csv").open("w",newline="") as stream:
        writer=csv.DictWriter(stream,fieldnames=list(detail[0]))
        writer.writeheader()
        writer.writerows(detail)
    write_json(work/"regression_errors.json",errors)
    print("REPLAY",len(detail),flush=True)


def report(work):
    frozen,result=load(work)
    cases=result["results"]
    choice=frozen["choice"]
    runs=collect_guard_results(work)
    measured={name:case["metrics"] for name,case in cases.items()}
    measured.update({name:case["metrics"] for name,case in runs.items()})
    best_label=max(measured,key=lambda name:rank(measured[name]))
    best=measured[best_label]
    need=max(0,math.ceil(.9*best["targets"])-best["tp"])
    remove=max(0,best["fp"]-(best["tp"]+need)//9)
    success=best["precision"]>=.90 and best["recall"]>=.90
    training=read_json(work/"training_audit.json")
    onnx=read_json(work/"export/verification.json")
    target="在这批回归画面上达到双 90%。" if success else f"还差 {need} 个命中，补足后需少 {remove} 个误检。"
    lines=["# 无人机小目标检测第三轮回归","",
           f"{NAMES[best_label]}在同一 28 帧达到 {best['precision']:.1%} 精确率、{best['recall']:.1%} 召回率。{target}"
           "按 IoU ≥0.5 做一对一匹配，全部画面来自同一段已经使用过的录像。","",
           "| 方案 | 置信度 | TP / FP / FN | 精确率 | 召回率 | 中位 / P95 |",
           "|---|---:|---:|---:|---:|---:|"]
    for name,case in cases.items():
        m=case["metrics"]
        lines.append(f"| {NAMES[name]} | {case['threshold']:.6f} | {m['tp']} / {m['fp']} / {m['fn']} | "
                     f"{m['precision']:.1%} | {m['recall']:.1%} | {m['median_ms']:.1f} / {m['p95_ms']:.1f} ms |")
    for name,record in runs.items():
        m=record["metrics"]
        cfg=read_json(work/f"{name}_freeze.json")["choice"]["configuration"]
        lines.append(f"| {NAMES[name]} | 主检 {cfg['primary_threshold']:.6f}，补检 {cfg['rescue_threshold']:.3f} | "
                     f"{m['tp']} / {m['fp']} / {m['fn']} | {m['precision']:.1%} | {m['recall']:.1%} | "
                     f"{m['median_ms']:.1f} / {m['p95_ms']:.1f} ms |")
    head,geometry,floor,nms=choice["profile"]
    model_kind="上一轮权重" if choice["model"]=="starting" else "输电塔难负样本微调权重"
    lines+=["",f"整段切换对照采用{model_kind}。"
             f"整段切换的检测头为{'一对多' if head=='many' else '一对一'}，"
             f"使用{'均匀' if geometry=='balanced' else '原有'}切片位置、候选下限 {floor:g}、跨切片 NMS IoU {nms:g}。"
             "耗时为 RTX 4060 离线实测，含切片、前向与框合并。","",
             "## 开发段与困难背景",""]
    probe=read_json(work/"probe.json")["results"]
    lines.append("原权重的 30 张开发帧对照中，一对一方案为 "
                 f"{probe['reference']['metrics']['tp']} 命中、{probe['reference']['metrics']['fp']} 误检，"
                 f"一对多原切片方案为 {probe['many']['metrics']['tp']} 命中、{probe['many']['metrics']['fp']} 误检。")
    lines+=["",f"输电塔微调使用来自 {training['training_frames']} 张训练原帧的 {training['training_crops']} 张确认背景裁剪，"
             f"另在开发时段保留 {training['development_crops']} 张塔体背景裁剪。"
             "两组画面包含同一座输电塔的不同时间，反映场景内的抗误检能力。"
             f"冻结组合在 30 张实飞开发帧得到 TP {choice['field']['tp']}、FP {choice['field']['fp']}、FN {choice['field']['fn']}，"
             f"对塔体裁剪产生 {choice['tower']['fp']} 个误检。",""]
    public=frozen["public_selected"]
    multi=public["multiple_uav"]["nms45"]
    background=public["background"]["nms45"]
    tight=public["multiple_uav"]["nms35"]
    lines.append(f"在 {multi['frames']} 张本地公开多目标验证图上，同一权重与工作点的跨切片 NMS 0.45、0.35 分别"
                 f"命中 {multi['tp']}/{multi['targets']}、{tight['tp']}/{tight['targets']}。"
                 f"公开背景检查用 {background['frames']} 张无目标图片，NMS 0.45 有 {background['negative_frames_with_fp']} 张出现误检。")
    if runs:
        lines+=["","## 按需补检与边缘框","",
                 "主检使用上一轮的一对一检测头。主检为空时启动一对多补检，主检存在弱框时用另一检测头复核。"
                 "经公开背景检查后，对低分补检框进一步要求跨头位置一致。"
                 "最后一个版本仅允许同时观察到主检边缘框的候选使用 0.05 候选下限，沿用冻结的主检阈值。"]
        validation=work/"guard_border_validation.json"
        if validation.exists():
            document=read_json(validation)["experiments"]
            border=document["border_pair"]
            dev=border["development"]["combined"]
            checked=border["public"]["tower"]
            lines.append(f"切片边缘修复先在开发组合上验证，得到 {dev['tp']} 个命中和 {dev['fp']} 个误检。"
                         f"在固定 {checked['frames']} 张公开背景图上，边缘修复前后均为 {checked['fp']} 个误检框。")
        if best_label in runs:
            lines.append(f"回归中第二检测头触发 {runs[best_label]['activations']}/{best['frames']} 帧。"
                         "这一段录像已用于故障定位，因此验收数字用于衡量该录像的回归表现。")
    lines+=["","## 回放与板端准备",""]
    traced=read_json(work/"regression_errors.json")
    for row in traced:
        source=row.get("scheme","selected")
        if source==best_label:
            fn=row.get("fn",row["selected_fn"])
            fp=row.get("fp",row["selected_fp"])
            lines.append(f"- {row['time_s']:.3f} 秒，漏检 {fn}，误检 {fp}。 [对照帧](examples/{row['frame']:06d}.jpg)")
    config_link=f"{best_label}_freeze.json" if best_label in runs else "freeze.json"
    lines+=["",f"一对多 ONNX 桌面输出一致性为 {sum(r['desktop']['passed'] for r in onnx['comparisons'])}/{len(onnx['comparisons'])} 帧，"
             f"先去补边模拟妙算 3 有效画面的一致性为 {sum(r['board_content']['passed'] for r in onnx['comparisons'])}/{len(onnx['comparisons'])} 帧。"
             "实际图传、TensorRT 构建、板端吞吐及跟飞需要实机验证。",
             "本轮回归 28 帧均有无人机。无目标时段的实际误报率和不同架次的效果尚未测量。","",
             f"[训练清单](training_manifest.jsonl) · [输电塔复核](review/pylon_review.json) · [最终配置]({config_link}) "
             "· [逐帧回放](regression_replay.mp4) · [复现命令](commands.txt)"]
    if (work/"reproducibility.json").exists():
        lines+=["","最终组合在空目录重新推理时复现同一计数。 [复算记录](reproducibility.json)"]
    guard_export=work/"export/guard_verification.json"
    if guard_export.exists():
        profile=read_json(guard_export)
        checks=profile["comparisons"]
        lines+=["",f"双检测头组合的桌面 ONNX 一致性为 {sum(r['desktop']['passed'] for r in checks)}/{len(checks)} 帧，"
                 f"理想板端尺寸一致性为 {sum(r['board_content']['passed'] for r in checks)}/{len(checks)} 帧。"
                 " [双模型与运行参数](export/guard_verification.json)"]
    (work/"report.md").write_text("\n".join(lines)+"\n")
    commands=[
        f"cd {ROOT}",f'work="{work}"',"",
        'bash scripts/run_env.sh -m scripts.field_adapt_edge --work "$work" --stage regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$work" --stage regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$work" --stage refined',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$work" --stage border_regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge_report --work "$work" --stage all',"",
        "# Run inference with the frozen files in a clean directory.",
        'fresh="$(mktemp -d "${work%/*}/field_edge_replay.XXXXXX")"',
        'mkdir "$fresh/review"',
        'cp "$work"/{plan,freeze}.json "$fresh/"',
        'cp "$work"/{guard_border_freeze,guard_border_validation}.json "$fresh/"',
        'cp "$work/review/pylon_review.json" "$fresh/review/"',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge --work "$fresh" --stage regression',"",
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$fresh" --stage border_regression',"",
        "# Retrain with the original frame split and checked tower crops.",
        'redo="$(mktemp -d "${work%/*}/field_edge_train.XXXXXX")"',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge --work "$redo" --stage probe',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge_train --work "$redo" --stage prepare',
        'cp "$work/review/pylon_review.json" "$redo/review/"',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge_train --work "$redo" --stage train',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge --work "$redo" --stage freeze',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge --work "$redo" --stage regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$redo" --stage develop',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$redo" --stage regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$redo" --stage public',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$redo" --stage refined',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$redo" --stage border',
        'bash scripts/run_env.sh -m scripts.field_adapt_guard --work "$redo" --stage border_regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_edge_report --work "$redo" --stage all',
    ]
    (work/"commands.txt").write_text("\n".join(commands)+"\n")
    print("REPORT",work/"report.md",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("all","export","guard_export","replay","report"),default="all")
    options=parser.parse_args()
    cv2.setNumThreads(2)
    stages={"export":export_model,"guard_export":export_guard,"replay":replay,"report":report}
    for stage in (stages if options.stage=="all" else (options.stage,)):
        stages[stage](options.work)
