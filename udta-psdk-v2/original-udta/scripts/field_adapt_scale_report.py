"""Export and document the second small-target iteration."""

import argparse
import csv
import math
from pathlib import Path
import shutil
import subprocess

import cv2
import imageio_ffmpeg
import numpy as np

from scripts.field_adapt_audit import best_box
from scripts.field_adapt_data import ROOT, read_json, read_jsonl, sha, write_json
from scripts.field_adapt_deliver import draw
from scripts.field_adapt_eval import count_frame
from scripts.field_adapt_scale import PREVIOUS, WORK, detect_policy, measure_choice, verify_plan
from scripts.public_joint_eval import box_iou

RECIPES = {
    "tiles1280":"1280 宽切片", "tiles1920":"1920 宽切片", "tiles2560":"2560 宽切片",
    "board1280":"模拟 1280×960 图传", "weak_roi1920":"1920 切片＋低分候选局部复核",
    "union1280_1920":"1280 与 1920 合并", "agree1280_1920":"1280 与 1920 跨尺度一致性",
}
NAMES = {"previous":"上一轮冻结", "iteration":"本轮开发最优", "board_emulation":"板端尺寸模拟"}


def load(work):
    verify_plan(work)
    frozen = read_json(work/"freeze.json")
    result = read_json(work/"regression.json")
    assert result["frozen_sha256"] == sha(work/"freeze.json")
    assert result["labels_sha256"] == sha(PREVIOUS/"review/evaluation.json")
    assert frozen["extra_review_sha256"] == sha(work/"review/extra_reviews.json")
    return frozen,result


def draw_replay(work):
    _,result = load(work)
    cases = result["results"]
    previous = read_jsonl(PREVIOUS/"predictions/evaluation_candidate.jsonl")
    banks = [previous]+[read_jsonl(work/"predictions"/f"evaluation_{name}.jsonl")
                       for name in ("iteration","board_emulation")]
    output = work/"regression_replay.mp4"
    temporary = output.with_suffix(".partial.mp4")
    ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
    command = [ffmpeg,"-v","error","-y","-f","rawvideo","-pixel_format","bgr24","-video_size","1920x528",
               "-framerate","2","-i","-","-r","24","-c:v","libx264","-threads","4","-preset","fast",
               "-crf","20","-pix_fmt","yuv420p","-movflags","+faststart",str(temporary)]
    summary,diagnosis = [],[]
    examples=work/"examples"
    examples.mkdir(exist_ok=True)
    with subprocess.Popen(command,stdin=subprocess.PIPE) as stream:
        for number,group in enumerate(zip(*banks,strict=True)):
            row=group[1]
            assert all(p["id"]==row["id"] and p["truth"]==row["truth"] for p in group)
            image=cv2.imread(row["image"])
            info=dict(id=row["id"],source=row["source"],frame=row["frame"],time_s=row["time_s"])
            tiles=[]
            for (name,case),sample in zip(cases.items(),group,strict=True):
                recipe,threshold=case["recipe"],case["threshold"]
                boxes=sample["predictions"][recipe]["boxes"]
                matches,fp,ignored=count_frame(row["truth"],row["review"]["ignore"],boxes,threshold)
                fn=len(row["truth"])-len(matches)
                info.update({f"{name}_tp":len(matches),f"{name}_fp":fp,f"{name}_fn":fn})
                tiles.append(draw(image,sample,recipe,name.upper(),threshold))
                if name=="iteration" and (fn or fp):
                    data = [{"truth":target, "matched":i in matches, "nearest":best_box(target,boxes)}
                            for i,target in enumerate(row["truth"])]
                    diagnosis.append({**info,"tp":len(matches),"fp":fp,"fn":fn,"ignored":ignored,"targets":data})
            panel=np.hstack(tiles)
            stream.stdin.write(panel.tobytes())
            if info["iteration_fn"] or info["iteration_fp"] or info["iteration_tp"]>info["previous_tp"] or number in (0,27):
                assert cv2.imwrite(str(examples/f"{row['frame']:06d}.jpg"),panel)
            summary.append(info)
        stream.stdin.close()
        if stream.wait():
            raise RuntimeError("Video encoding failed.")
    temporary.replace(output)
    subprocess.run([ffmpeg,"-v","error","-xerror","-i",str(output),"-f","null","-"],check=True)
    with (work/"regression_by_frame.csv").open("w",newline="") as stream:
        writer=csv.DictWriter(stream,fieldnames=list(summary[0]))
        writer.writeheader()
        writer.writerows(summary)
    write_json(work/"regression_diagnosis.json",diagnosis)
    print("REPLAY_EXPORTED",len(summary),flush=True)


def export_detector(work):
    import torch
    from ultralytics import YOLO
    from scripts.field_p2_export import OnnxCpu, decode, prepare

    frozen,_=load(work)
    folder=work/"export"
    folder.mkdir(exist_ok=True)
    torch.set_num_threads(4)
    exported={}
    for key in ("choice","board_compatible_choice"):
        case=frozen[key]
        source=Path(case["weight"])
        assert sha(source)==case["weight_sha256"]
        if case["weight_sha256"] not in exported:
            path=folder/("detector.pt" if key=="choice" else "detector_board.pt")
            shutil.copy2(source,path)
            network=YOLO(str(path))
            onnx=Path(network.export(format="onnx",imgsz=640,opset=13,device="cpu",nms=False,
                                     dynamic=False,simplify=False))
            exported[case["weight_sha256"]]=(path,onnx)
        path,onnx=exported[case["weight_sha256"]]
        runtime=OnnxCpu(str(onnx))
        assert runtime.session.get_inputs()[0].shape==[1,3,640,640]
        assert runtime.session.get_outputs()[0].shape==[1,300,6]

        class OnnxDetector:
            def predict(self,image):
                rgb,gain,left,top=prepare(image,640,640)
                return [row[:5] for row in decode(runtime.infer(rgb),.05,gain,left,top,image.shape)
                        if row[5]==0]

        name="iteration" if key=="choice" else "board_emulation"
        rows=read_jsonl(work/"predictions"/f"evaluation_{name}.jsonl")[::5]
        checks=[]
        recipe,threshold=case["recipe"],case["threshold"]
        for row in rows:
            image=cv2.imread(row["image"])
            boxes,_=detect_policy(OnnxDetector(),image,recipe)
            actual=[b for b in boxes if b[4]>=threshold]
            expected=[b for b in row["predictions"][recipe]["boxes"] if b[4]>=threshold]
            same=len(actual)==len(expected)
            iou,error=(1.,0.) if same else (0.,None)
            if actual and expected:
                overlap=box_iou([b[:4] for b in expected],[b[:4] for b in actual])
                nearest=overlap.argmax(axis=1)
                same=same and len(set(nearest))==len(expected)
                iou=float(overlap[np.arange(len(expected)),nearest].min())
                error=float(max(abs(a[4]-actual[j][4]) for a,j in zip(expected,nearest,strict=True)))
            checks.append(dict(id=row["id"],passing=bool(same and iou>=.99 and error is not None and error<=.01),
                               expected=len(expected),actual=len(actual),minimum_iou=iou,score_error=error))
        write_json(folder/f"{name}.json",dict(torch_path=str(path),onnx_path=str(onnx),recipe=recipe,threshold=threshold,
            sha256=sha(onnx),pytorch_sha256=sha(path),checks=checks,shape=[1,3,640,640],
            mark="Desktop ONNX parity for detector and selected recipe. No hardware measurement."))
        print("EXPORTED",name,sum(row["passing"] for row in checks),len(checks),flush=True)


def write_report(work):
    frozen,result=load(work)
    cases=result["results"]
    probe=read_json(work/"source_width_probe.json")
    training=read_json(work/"training_audit.json")
    best=cases["iteration"]["metrics"]
    needed=max(0,math.ceil(.90*best["targets"])-best["tp"])
    reduced=max(0,best["fp"]-(best["tp"]+needed)//9)
    goal=(f"距双 90% 还差 {needed} 个命中，补足后需少 {reduced} 个误检。"
          if needed or reduced else "在这批回归画面上通过双 90%。")
    lines=["# 无人机小目标检测第二轮回归","",
           f"本轮在同一批 28 帧取得精确率 {best['precision']:.1%}、召回率 {best['recall']:.1%}。"
           f"{goal}", "",
           "| 方案 | 处理 | 置信度 | TP | FP | FN | 精确率 | 召回率 | 中位和 P95 耗时 |",
           "|---|---|---:|---:|---:|---:|---:|---:|---:|"]
    for name,case in cases.items():
        m=case["metrics"]
        lines.append(f"| {NAMES[name]} | {RECIPES[case['recipe']]} | {case['threshold']:.6f} | {m['tp']} | {m['fp']} | {m['fn']} | "
                     f"{m['precision']:.1%} | {m['recall']:.1%} | {m['median_ms']:.1f} / {m['p95_ms']:.1f} ms |")
    control=result["starting_at_iteration_settings"]["metrics"]
    lines+=["",f"上轮权重在本轮同一工作点上得到 TP {control['tp']}、FP {control['fp']}、FN {control['fn']}。"
             "耗时来自 RTX 4060，含预处理、前向及合并。上一轮为串行推理，本轮以最多 4 张切片成批推理。", "",
             "## 目标尺寸和开发实验","",
             "| 1920 宽切片参考下的目标短边 | 上轮命中 | 本轮命中 | 1280×960 模拟命中 |",
             "|---|---:|---:|---:|"]
    for size in ("<8","8–16","16–32","≥32"):
        values=[case["metrics"]["bins"].get(size) for case in cases.values()]
        lines.append(f"| {size} | "+" | ".join(f"{v['tp']}/{v['targets']}" if v else "无样本" for v in values)+" |")
    lines+=["","第一步固定旧权重与阈值，在原 16 张开发帧上只改源图切片宽度。","",
             "| 切片宽度 | TP / FP / FN | 中位耗时 |",
             "|---:|---:|---:|"]
    for row in probe["results"]:
        m=row["fixed_threshold_metrics"]
        lines.append(f"| {row['width']} | {m['tp']} / {m['fp']} / {m['fn']} | {m['median_ms']:.1f} ms |")
    lines+=["", f"补标 {training['extra_train']} 张训练帧、{training['extra_validation']} 张开发验证帧。"
             f"从 {training['focused_source_frames']} 张确认的训练源帧提取 {training['kinds']['flight_small_context']} 张小目标上下文裁剪，"
             f"其中 {training['focused_edge_bins']['8–16']} 张将短边控制在 8–16 像素。"
             f"使用 {training['kinds']['small_public']} 张已有公开小目标训练图补尺度覆盖，保留上一轮的实飞困难背景样本。"
             "训练 8 轮，一张边界受运动模糊影响的开发帧留待确认。", "",
             f"冻结工作点依据 {frozen['development_frames']} 张开发验证帧。"
             "候选包括不同切片宽度、跨尺度合并、保留原提议坐标的低分候选局部复核、1280×960 尺寸模拟。"
             "评估复用上一轮已查看过的 28 帧，因此各项为同一录像的回归表现。评估没有抽到整帧无目标画面。", "",
             "## 复现和设备",""]
    for name in ("iteration","board_emulation"):
        export=read_json(work/"export"/f"{name}.json")
        checks=export["checks"]
        lines.append(f"- {NAMES[name]}导出桌面一致性通过 {sum(x['passing'] for x in checks)}/{len(checks)} 帧。"
                     f" [导出记录](export/{name}.json)")
    lines+=["","妙算 3 广角实际图传、板端时延、持续跟踪和实机跟飞待测。"
             "1280×960 模拟覆盖了尺寸和补边。", "",
             "[逐帧计数](regression_by_frame.csv) · [同画面对照回放](regression_replay.mp4) · [新增复核标签](review/extra_reviews.json) "
             "· [冻结配置](freeze.json) · [训练清单](training_manifest.jsonl) · [复现命令](commands.txt)"]
    unpad=work/"board_unpad_check.json"
    if unpad.exists():
        data=read_json(unpad)
        hits=sum(row["same_candidates"] for row in data["checks"])
        metrics=data["metrics"]
        lines+=["",f"先取有效画面再切片的候选结果一致性为 {hits}/{len(data['checks'])} 帧。"
                 f"计数为 TP {metrics['tp']}、FP {metrics['fp']}、FN {metrics['fn']}。"
                 "实验在理想 16:9 内容和已知补边坐标下完成，实际图传的压缩和画幅需要测量。"
                 " [去补边验证](board_unpad_check.json)"]
        padded=read_jsonl(work/"predictions/evaluation_board_emulation.jsonl")
        same=measure_choice(padded,"board1280",data["threshold"])
        lines.append(f"保持同一个置信度 {data['threshold']:.6f}，直接在补边画面切片的计数为 "
                     f"TP {same['tp']}、FP {same['fp']}、FN {same['fn']}。")
    miss_path=work/"regression_miss_traces.json"
    if miss_path.exists() and read_json(miss_path):
        traces=read_json(miss_path)
        empty=sum(row["observed_candidates"]==0 for row in traces)
        stamps="、".join(f"{row['time_s']:.3f}" for row in traces)
        lines+=["",f"剩余漏检位于 {stamps} 秒。{empty}/{len(traces)} 个漏检帧在 TopK 和 0.05 分数下限之后"
                 "未记录到候选，包括切片边缘剔除前。"
                 " [候选阶段记录](regression_miss_traces.json)"]
        for row in traces:
            nearest=row["misses"][0]["closest_observed"]
            if nearest["iou"]>=.5 and row["misses"][0]["closest_final"]["iou"]<.5:
                border=[b for view in row["trace"]["views"] for b in view["border_rejected"]]
                stage="切片边缘筛选" if nearest["box"]+[nearest["score"]] in border else "合并"
                low="该分数也低于冻结阈值。" if nearest["score"]<cases["iteration"]["threshold"] else ""
                lines.append(f"{row['time_s']:.3f} 秒有 IoU {nearest['iou']:.3f}、分数 {nearest['score']:.3f} 的候选，"
                             f"在{stage}中被剔除。{low}")
    fp_images=work/"examples/unmatched.jpg"
    if fp_images.exists():
        lines+=["","35.002 秒的未匹配框叠在真机附近，IoU 约为 0.406。"
                 "39.506 秒和 40.007 秒的两个框都落在同一座输电塔上，按逐帧口径计为两个误检。"
                 " [三个未匹配框](examples/unmatched.jpg)"]
    compact_path=work/"compact_trial.json"
    if compact_path.exists():
        compact=read_json(compact_path)
        trial=compact["development"]["compact1280"]["metrics"]
        plus=compact["development"]["compact_union1280"]["metrics"]
        lines+=["",f"相同 1280 宽源图上改用 480 像素切片，开发段得到 TP {trial['tp']}、FP {trial['fp']}、FN {trial['fn']}。"
                 f"两种切片结果合并后为 TP {plus['tp']}、FP {plus['fp']}、FN {plus['fn']}。"
                 " [480 切片试验](compact_trial.json)"]
        if "regression" in compact:
            followup=compact["regression"]
            lines.append(f"另行冻结的补充方案回归为 TP {followup['tp']}、FP {followup['fp']}、FN {followup['fn']}。")
    (work/"report.md").write_text("\n".join(lines)+"\n")
    commands=[
        f"cd {ROOT}", f'work="{work}"', "",
        "# Replay, export and report the frozen configuration.",
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$work" --stage regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$work" --stage board_content',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$work" --stage miss_trace',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$work" --stage compact',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale_report --work "$work" --stage all',
        "",
        "# Repeat predictions in an empty output directory.",
        'replay="$(mktemp -d "${work%/*}/field_small_replay.XXXXXX")"',
        'mkdir "$replay/review"',
        'cp "$work"/{plan,freeze}.json "$replay/"',
        'cp "$work/review/extra_reviews.json" "$replay/review/"',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$replay" --stage regression',
        "",
        "# Repeat training from the same initial checkpoint and reviewed frame labels.",
        'retrain="$(mktemp -d "${work%/*}/field_small_retrain.XXXXXX")"',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$retrain" --stage probe',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale_data --work "$retrain" --stage extract',
        'cp "$work/review/extra_reviews.json" "$retrain/review/"',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale_data --work "$retrain" --stage prepare',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale_data --work "$retrain" --stage train',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$retrain" --stage freeze',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$retrain" --stage regression',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$retrain" --stage board_content',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$retrain" --stage miss_trace',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale --work "$retrain" --stage compact',
        'bash scripts/run_env.sh -m scripts.field_adapt_scale_report --work "$retrain" --stage all',
    ]
    (work/"commands.txt").write_text("\n".join(commands)+"\n")
    print("REPORT",work/"report.md",flush=True)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work",type=Path,default=WORK)
    parser.add_argument("--stage",choices=("replay","export","report","all"),default="all")
    args=parser.parse_args()
    cv2.setNumThreads(2)
    stages={"replay":draw_replay,"export":export_detector,"report":write_report}
    for step in (tuple(stages) if args.stage=="all" else (args.stage,)):
        stages[step](args.work)
