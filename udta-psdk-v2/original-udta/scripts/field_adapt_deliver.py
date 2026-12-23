"""Package the frozen comparison, sampled replay and fixed-shape detector export."""

import argparse
import csv
import json
from pathlib import Path
import shutil
import subprocess
from time import perf_counter

import cv2
import imageio_ffmpeg
import numpy as np

from scripts.field_adapt_data import ROOT, WORK, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_eval import count_frame, reviewed_rows, select_boxes
from scripts.public_joint_eval import box_iou, match

NAMES = {"old":"原基线权重","public":"上一轮公开微调权重","candidate":"本轮冻结候选"}
RECIPE_NAMES = {"legacy_refine":"切片＋局部复核","tiles1920":"1920 宽源图切片","tiles1280":"1280 宽源图切片",
                "full640":"整帧 640 输入","retain_proposal":"保留原候选再合并"}
MISS_REASONS = {
    "below_confidence": "框已达到 IoU 0.5，置信度低于阈值",
    "no_nearby_candidate_at_floor": "记录的候选中未出现 IoU ≥0.1 的框",
    "postprocess_removed_or_shifted": "符合 IoU 的候选被后处理剔除或移位",
    "localization_iou_below_half": "观察到近邻框，定位偏差导致 IoU 低于 0.5",
    "one_to_one_conflict": "未获得一对一匹配",
    "hit": "命中",
}


def load_case(work):
    results=read_json(work/"evaluation.json")
    assert results["configuration_sha256"]==sha(work/"freeze.json")
    assert results["label_sha256"]==sha(work/"review/evaluation.json")
    return results["results"]


def draw(frame, row, level, name, threshold, *, caption=None):
    image=cv2.resize(frame,(640,360),interpolation=cv2.INTER_AREA)
    truth=row["truth"]
    predictions=[b for b in row["predictions"][level]["boxes"] if b[4]>=threshold]
    hits,used=match(truth,predictions)

    def draw_boxes(canvas, boxes, bounds, color):
        a,b,c,d=bounds
        hx,wy=canvas.shape[:2]
        def project(x,y):
            return round((x-a)*wy/(c-a)),round((y-b)*hx/(d-b))
        for item in boxes:
            x,y,u,v=item[:4]
            if min(c,u)>max(a,x) and min(d,v)>max(b,y):
                cv2.rectangle(canvas,project(x,y),project(u,v),color,2)

    tp=[box for i,box in enumerate(predictions) if i in used]
    fp=[box for i,box in enumerate(predictions) if i not in used]
    bounds=(0,0,frame.shape[1],frame.shape[0])
    for part,col in ((fp,(35,105,255)),(tp,(200,210,30)),(truth,(65,250,100))):
        draw_boxes(image,part,bounds,col)
    inset=np.zeros((168,640,3),dtype=np.uint8)
    if truth:
        a,b,c,d=truth[0]
        zoom_width=max(210,min(640,round((c-a)*2.1)))
        zoom_height=max(118,round(zoom_width*.56))
        left=max(0,min(row["width"]-zoom_width,round((a+c-zoom_width)/2)))
        top=max(0,min(row["height"]-zoom_height,round((b+d-zoom_height)/2)))
        right,bottom=left+zoom_width,top+zoom_height
        patch=cv2.resize(frame[top:bottom,left:right],(280,156),interpolation=cv2.INTER_LINEAR)
        for part,col in ((fp,(35,105,255)),(tp,(200,210,30)),(truth,(65,250,100))):
            draw_boxes(patch,part,(left,top,right,bottom),col)
        inset[6:162,8:288]=patch
    for text,y in ((caption or f"{name} | conf {threshold:.4f}",30),(f"{row['time_s']:.3f}s  |  frame {row['frame']}",65),
                   (f"TP {len(hits)}  FP {len(fp)}  FN {len(truth)-len(hits)}",99),
                   ("Green: label  Cyan: match  Orange: unmatched",137)):
        cv2.putText(inset,text,(302,y),cv2.FONT_HERSHEY_SIMPLEX,.44,(220,230,238),1,cv2.LINE_AA)
    return np.vstack((image,inset))


def replay(work):
    cases=load_case(work)
    comparisons={name:read_jsonl(work/"predictions"/f"evaluation_{name}.jsonl") for name in cases}
    output=work/"evaluation_replay.mp4"
    temp=output.with_suffix(".partial.mp4")
    ffmpeg=imageio_ffmpeg.get_ffmpeg_exe()
    cmd=[ffmpeg,"-v","error","-y","-f","rawvideo","-pixel_format","bgr24","-video_size","1920x528",
         "-framerate","2","-i","-","-r","24","-c:v","libx264","-threads","4","-preset","fast",
         "-crf","20","-pix_fmt","yuv420p","-movflags","+faststart",str(temp)]
    comparisons_rows=[]
    shots=work/"examples"
    shots.mkdir(exist_ok=True)
    with subprocess.Popen(cmd,stdin=subprocess.PIPE) as encoder:
        try:
            for index, group in enumerate(zip(*comparisons.values(),strict=True)):
                anchor=group[0]
                assert all(r["id"]==anchor["id"] and r["truth"]==anchor["truth"] for r in group)
                frame=cv2.imread(str(work/anchor["image"]))
                panels=[]
                record=dict(id=anchor["id"],frame=anchor["frame"],time_s=anchor["time_s"],
                            source=anchor["source"],boxes=len(anchor["truth"]))
                for row,(name,case) in zip(group,cases.items(),strict=True):
                    panels.append(draw(frame,row,case["recipe"],name.upper(),case["threshold"]))
                    boxes=row["predictions"][case["recipe"]]["boxes"]
                    hits,fp,ignored=count_frame(row["truth"],row["review"]["ignore"],boxes,case["threshold"])
                    record.update({f"{name}_tp":len(hits),f"{name}_fp":fp,f"{name}_fn":len(row["truth"])-len(hits),
                                   f"{name}_ignored":ignored})
                result=np.hstack(panels)
                encoder.stdin.write(result.tobytes())
                if record["candidate_fn"] or record["candidate_fp"] or index in (0,15,24):
                    cv2.imwrite(str(shots/f"{anchor['frame']:06d}.jpg"),result)
                comparisons_rows.append(record)
        finally:
            encoder.stdin.close()
        if encoder.wait():
            raise RuntimeError("Replay encoder failed")
    temp.replace(output)
    subprocess.run([ffmpeg,"-v","error","-xerror","-i",str(output),"-f","null","-"],check=True)
    with (work/"evaluation_by_frame.csv").open("w",newline="") as stream:
        writer=csv.DictWriter(stream,fieldnames=comparisons_rows[0].keys())
        writer.writeheader()
        writer.writerows(comparisons_rows)
    write_json(work/"evaluation_by_frame.json",comparisons_rows)
    print("REPLAY_VERIFIED",len(comparisons_rows),flush=True)


def export_model(work):
    import torch
    from scripts.field_p2_export import OnnxCpu, decode, prepare
    from ultralytics import YOLO

    case=load_case(work)["candidate"]
    location=work/"export"
    location.mkdir(exist_ok=True)
    path=location/"detector.pt"
    original=Path(case["weights"])
    assert sha(original)==case["sha256"]
    shutil.copy2(original,path)
    torch.set_num_threads(4)
    model=YOLO(str(path))
    onnx=Path(model.export(format="onnx",imgsz=640,opset=13,nms=False,device="cpu",
                           dynamic=False,simplify=False))
    runtime=OnnxCpu(str(onnx))
    assert runtime.session.get_inputs()[0].shape==[1,3,640,640]
    assert runtime.session.get_outputs()[0].shape==[1,300,6]

    class DesktopOrt:
        def predict(self, image):
            prepared,gain,left,top=prepare(image,640,640)
            rows=decode(runtime.infer(prepared),.05,gain,left,top,image.shape)
            return [r[:5] for r in rows if r[5]==0.]

    reference={row["id"]:row for row in read_jsonl(work/"predictions"/f"validation_{read_json(work/'freeze.json')['choice']['name']}.jsonl")}
    examples=reviewed_rows(work,"validation")
    samples=examples[::3] + [examples[-1]]
    checks=[]
    for row in {r["id"]:r for r in samples}.values():
        image=cv2.imread(str(work/row["image"]))
        started=perf_counter()
        result=select_boxes(image,DesktopOrt(),case["recipe"])
        elapsed=(perf_counter()-started)*1000
        actual=[b for b in result if b[4]>=case["threshold"]]
        expected=[b for b in reference[row["id"]]["predictions"][case["recipe"]]["boxes"]
                  if b[4]>=case["threshold"]]
        same_count=len(actual)==len(expected)
        overlap,error=(1.,0.) if same_count else (0.,None)
        if actual and expected:
            matrix=box_iou([b[:4] for b in expected],[b[:4] for b in actual])
            indices=matrix.argmax(1)
            same_count=same_count and len(set(indices.tolist()))==len(expected)
            overlap=float(matrix[np.arange(len(expected)),indices].min())
            error=float(max(abs(expected[i][4]-actual[j][4]) for i,j in enumerate(indices)))
        checks.append(dict(id=row["id"],expected_boxes=len(expected),actual_boxes=len(actual),iou=overlap,
                           score_error=error,passed=bool(same_count and overlap>=.99 and error is not None and error<=.01),
                           ort_cpu_ms=elapsed))
    write_json(location/"inference.json",dict(recipe=case["recipe"],threshold=case["threshold"],detector_floor=.05,
        match_iou=.5,input=[1,3,640,640],head="YOLO26s-P2 one-to-one",mapping={0:"UAV"},
        preprocessing="BGR capture to RGB, letterbox114, scale0..1; coordinates remapped to original source pixels",
        source_width=1280 if case["recipe"]=="tiles1280" else 1920 if case["recipe"]!="full640" else None,
        engine_shape=[1,300,6],onnx_sha256=sha(onnx),pytorch_sha256=sha(path),
        checks=checks,scope="Desktop ONNX Runtime versus GPU PyTorch under the frozen postprocessing. Board throughput still needs measurement."))
    print("ONNX",sum(r["passed"] for r in checks),len(checks),flush=True)


def report(work):
    result=read_json(work/"evaluation.json")
    cases=load_case(work)
    audit=read_json(work/"audit/reproduction.json")
    counts=read_json(work/"audit/label_completeness.json")
    training=read_json(work/"training_data_audit.json")
    first=read_json(work/"first_experiment.json")["choice"]
    freeze_data=read_json(work/"freeze.json")
    freeze=freeze_data["choice"]
    controlled=read_json(work/"weight_control.json")
    diagnosis=read_json(work/"evaluation_diagnosis.json")
    onnx=read_json(work/"export/inference.json")
    compared=read_json(work/"evaluation_by_frame.json")
    run=read_json(work/"training_parameters.json")
    replay_check=work/"reproduction_check.json"
    dev_1280=next(c for c in freeze_data["candidates"]
                  if c["name"]==freeze["name"] and c["recipe"]=="tiles1280")["metrics"]
    passing=sum(r["passed"] for r in onnx["checks"])
    scenario=next(row for row in read_json(work/"split_lock.json")["segments"] if row["split"]=="evaluation")
    lines=["# DJI 实飞无人机检测回归", "",
           f"冻结候选在 {len(compared)} 帧上{'通过' if result['goal_reached'] else '未通过'} 90% 精确率与 90% 召回率要求。"
           f"评估来自长片 {scenario['start']:.0f}–{scenario['end']:.0f} 秒，按 2 Hz 固定抽样，"
           "覆盖树木背景中的远小目标、移动接近、裸地低对比度与运动模糊。使用单一置信度和 IoU ≥0.5 的一对一匹配。", "",
           "| 方案 | 阈值 | TP | FP | FN | 精确率 | 召回率 | RTX 4060 中位耗时 | P95 |",
           "|---|---:|---:|---:|---:|---:|---:|---:|---:|"]
    for name,case in cases.items():
        m=case["metrics"]
        lines.append(f"| {NAMES[name]} · {RECIPE_NAMES[case['recipe']]} | {case['threshold']:.6f} | {m['tp']} | {m['fp']} | {m['fn']} | {m['precision']:.1%} | {m['recall']:.1%} | {m['median_ms']:.1f} ms | {m['p95_ms']:.1f} ms |")
    gap=result["best_fixed_gap"]
    lines+=["",f"按冻结候选的计数，还需补 {gap['additional_hits_needed']} 个命中。"
             f"补足这些命中后，至少需减少 {gap['fp_reduction_needed_at_minimum_required_hits']} 个误检。"
             "计时含预处理、推理及合并，解码、绘制、传输和跟踪另计。", "",
             f"只换权重的对照采用相同的{RECIPE_NAMES[controlled['recipe']]}和 {controlled['threshold']:.6f} 置信度。", "",
             "| 权重 | TP | FP | FN | 精确率 | 召回率 |",
             "|---|---:|---:|---:|---:|---:|"]
    for name,case in controlled["results"].items():
        m=case["metrics"]
        lines.append(f"| {NAMES[name]} | {m['tp']} | {m['fp']} | {m['fn']} | {m['precision']:.1%} | {m['recall']:.1%} |")
    lines+=["", "按目标在可完整覆盖它的 640 输入视图中的短边分组。", "",
            "| 短边像素 | 旧版命中 | 公开微调版命中 | 本轮命中 |",
            "|---|---:|---:|---:|"]
    for group in ("<8","8–16","16–32","≥32"):
        bins=[case["metrics"]["bins"].get(group,{"tp":0,"targets":0}) for case in cases.values()]
        lines.append(f"| {group} | "+" | ".join(f"{value['tp']}/{value['targets']}" for value in bins)+" |")
    lines+=["",
             "## 标注和划分", "",
             "已固定同架次视频的时间段。短片全部用于开发。长片训练区间为 0–18 和 54.5–64.43 秒，"
             "开发验证区间为 20–23.5 和 48–52.5 秒，评估区间为 28–42 秒。其余区间作为间隔。"
             f"帧号、时间戳和来源见抽帧清单。实际评估首尾帧时间为 {compared[0]['time_s']:.3f}–{compared[-1]['time_s']:.3f} 秒。"
             "跨集合的解码哈希和 64×36 灰度近重复筛查均无冲突。两段原片在历史轮次已查看，本轮结果仅覆盖该录像回归。", "",
             f"训练使用 {training['confirmed_flight_train_frames']} 张实飞开发原帧、"
             f"{training['kinds']['flight_confirmed_hard_negative']} 张视觉复核背景裁剪和 "
             f"{training['kinds']['public_rehearsal']} 张已有公开训练图。验证使用 {training['validation_frames']} 帧。"
             "短片 0.40 秒处的失焦帧和 8 张身份难判的训练候选裁剪已在复核清单中标注为待确认。", "",
             f"评估帧完整复核后共标注 {counts['evaluation']['confirmed_visible_uav']} 个可见无人机，"
             f"纯负帧 {counts['evaluation']['confirmed_negative_full_frames']} 张。H20、H35 的紫黑色地面目标已由用户确认是背景。"
             "误检统计来自全画面中的非匹配框。无目标时段误报警率与跨架次效果待验证。", "",
             "## 诊断与处理", "",
             "历史复现得到旧版 21 TP、55 未匹配、新版 15 TP、10 未匹配。旧版仅命中 7 个，两版命中 14 个，新版仅命中 1 个，两版皆漏 17 个。"
             "两版各有 7 个漏检涉及局部复核丢框或回归偏移。视觉复核发现未匹配框中还有只框住同一机体局部的框，按 IoU 条件照常计数。", "",
             f"已读旧、新权重的架构与推理入口。两者均为 YOLO26s-P2，各 {audit['model_records']['prior']['parameters']:,} 参数，"
             "P2–P5 步长 4、8、16、32。更早项目配置的 YOLO26n-P2 有 "
             f"{audit['model_records']['historical_n']['parameters']:,} 参数。"
             "当前对照通过 nms=False 启用一对一分支，两级切片和局部复核仍有各自的合并步骤。", "",
             f"开发段第一轮最高同时表现为 {first['metrics']['precision']:.1%} 精确率、"
             f"{first['metrics']['recall']:.1%} 召回率，使用 {RECIPE_NAMES[first['recipe']]}。"
             f"之后以该权重为起点微调 {run['parameters']['epochs']} 轮。冻结配置在开发验证上得到 "
             f"TP {freeze['metrics']['tp']}、FP {freeze['metrics']['fp']}、FN {freeze['metrics']['fn']}。"
             "选择规则依次检查双 90%、两项中的较低值、F1 和桌面耗时。", "",
             f"导出为固定 640×640、单图输入、opset 13 的 ONNX。桌面验证的输出一致性检查通过 {passing}/{len(onnx['checks'])} 帧。"
             "检测器文件与切片后处理共同组成冻结方案。"
             f"同一权重以 1280 宽切片，在开发段得到 TP {dev_1280['tp']}、FP {dev_1280['fp']}、FN {dev_1280['fn']}，"
             f"中位耗时 {dev_1280['median_ms']:.1f} ms。历史板端解码入口为 1280×960。"
             "冻结的 1920 宽切片依赖解码入口提供相应源图细节。"
             "妙算 3 实测、首次发现延迟以及实际跟飞效果需要设备验证。", "",
             "## 逐帧回看", ""]
    if cases["candidate"]["metrics"]["fn"]:
        for reason,count in diagnosis["counts"].items():
            if reason!="hit":
                lines.append(f"- {count} 个漏检。{MISS_REASONS[reason]}。")
        lines += ["", "候选记录从模型 TopK 和 0.05 置信度下限之后开始，未记录的输出无法进一步分类。", ""]
    by_id={row["id"]:row for row in diagnosis["targets"]}
    failures=[r for r in compared if r["candidate_fn"] or r["candidate_fp"]]
    for row in failures:
        case=by_id[row["id"]]
        detail=MISS_REASONS[case["reason"]]+"。" if row["candidate_fn"] else ""
        lines.append(f"- {row['time_s']:.3f} 秒，第 {row['frame']} 帧。冻结候选漏检 {row['candidate_fn']}，误检 {row['candidate_fp']}。"
                     f"{detail} [对照图](examples/{row['frame']:06d}.jpg)")
    if not failures:
        lines.append("固定抽样帧均匹配，代表性画面见并排回放。")
    false_example=work/"examples/001214_background.jpg"
    if false_example.exists():
        lines+=["","40.507 秒的误检落在裸地上的蓝绿色小物体。配准后，该物体与周围地面纹理在前两帧位置一致。"
                " [地面配准对照](examples/001214_background.jpg)"]
    if not result["goal_reached"]:
        lines+=["","下一批优先围绕长片 28–35.5 秒出现的远小目标尺度和杂乱背景。"
                "在本轮可用开发素材内，可从 14.8–17.6 秒补独立确认的开发帧，"
                "仍使用 20–23.5 秒作开发验证。锁定段保留为回归记录。"]
    if replay_check.exists() and read_json(replay_check)["count_parity"]:
        lines+=["","同一配置在空目录重新推理，三组 TP、FP、FN 与本表一致。 [复算结果](reproduction_check.json)"]
    lines+=["","[历史逐目标诊断](audit/targets.csv) · [评估段候选诊断](evaluation_diagnosis.json) · [历史标签复核](audit/label_completeness.json) · [开发 PR 曲线](freeze_pr.png)",
            "[数据划分](split_lock.json) · [抽帧清单](batch.json) · [训练清单](training_manifest.jsonl) · [评估标签](review/evaluation.json) · [冻结配置](freeze.json)",
            "[源帧对齐复算](audit/frame_alignment.json) · [逐帧结果](evaluation_by_frame.csv) · [并排回放](evaluation_replay.mp4)",
            "[实验权重](export/detector.pt) · [ONNX](export/detector.onnx) · [复现命令](commands.txt)"]
    (work/"report.md").write_text("\n".join(lines)+"\n")
    commands=[
        f"cd {ROOT}",
        f'round_dir="{work}"',
        "",
        "# Read scores from recorded predictions and regenerate the review video.",
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$round_dir" --stage evaluation',
        'bash scripts/run_env.sh -m scripts.field_adapt_deliver --work "$round_dir" --stage replay',
        "",
        "# Re-run inference on the original frozen configuration in a fresh directory.",
        'replay_dir="$(mktemp -d "${round_dir%/*}/field_adapt_replay.XXXXXX")"',
        'ln -s "$round_dir"/{frames,review,batch.json,split_lock.json,freeze.json} "$replay_dir/"',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$replay_dir" --stage evaluation',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$replay_dir" --stage weight_control',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$replay_dir" --stage trace',
        'bash scripts/run_env.sh -m scripts.field_adapt_deliver --work "$replay_dir" --stage replay',
        "",
        "# Repeat training in a fresh directory using the reviewed labels and mined rectangles.",
        'repeat_dir="$(mktemp -d "${round_dir%/*}/field_adapt_reproduce.XXXXXX")"',
        'bash scripts/run_env.sh -m scripts.field_adapt_data --work "$repeat_dir"',
        'cp "$round_dir"/review/{train,validation,evaluation,label_lock,hard_negative_candidates,hard_negative_reviews}.json "$repeat_dir/review/"',
        'cp "$round_dir"/audit/{label_completeness,unmatched_adjudication}.json "$repeat_dir/audit/"',
        'bash scripts/run_env.sh -m scripts.field_adapt_audit --work "$repeat_dir" --trace',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$repeat_dir" --stage baseline',
        'bash scripts/run_env.sh -m scripts.field_adapt_train --work "$repeat_dir" --stage prepare',
        'bash scripts/run_env.sh -m scripts.field_adapt_train --work "$repeat_dir" --stage train',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$repeat_dir" --stage freeze',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$repeat_dir" --stage evaluation',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$repeat_dir" --stage weight_control',
        'bash scripts/run_env.sh -m scripts.field_adapt_eval --work "$repeat_dir" --stage trace',
        'bash scripts/run_env.sh -m scripts.field_adapt_deliver --work "$repeat_dir" --stage replay',
        'bash scripts/run_env.sh -m scripts.field_adapt_deliver --work "$repeat_dir" --stage export',
        'bash scripts/run_env.sh -m scripts.field_adapt_deliver --work "$repeat_dir" --stage report',
    ]
    (work/"commands.txt").write_text("\n".join(commands)+"\n")
    files=["audit/reproduction.json","audit/targets.csv","audit/label_completeness.json","split_lock.json","batch.json",
           "review/evaluation.json","training_manifest.jsonl","freeze.json","evaluation.json","weight_control.json",
           "evaluation_diagnosis.json","evaluation_replay.mp4",
           "export/detector.pt","export/detector.onnx","export/inference.json","report.md","commands.txt"]
    files.extend(str(path.relative_to(work)) for path in (replay_check,false_example) if path.is_file())
    write_json(work/"completion.json",dict(goal_reached=result["goal_reached"],
                   evidence={name:sha(work/name) for name in files},
                   pending_measurements=["Manifold 3 measured timing","independent flight","reviewed no-target footage"]))
    print("REPORT_COMPLETE",work/"report.md",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("replay","export","report"),required=True)
    args=parser.parse_args()
    cv2.setNumThreads(2)
    {"replay":replay,"export":export_model,"report":report}[args.stage](args.work)
