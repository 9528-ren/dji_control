"""Build the review report and verify the offline artifact set."""
import hashlib
import json
from pathlib import Path
from scripts.tiny_uav_prepare import ROOT, WORK
from scripts.tiny_uav_eval import load_lines
from scripts.public_joint_eval import match


def load(name):
    return json.loads((WORK/name).read_text())


def pct(value):
    return f"{100*value:.1f}%"


def row(name, label, result):
    return (f"| {name} | {label} | {pct(result['precision'])} | {pct(result['recall'])} | "
            f"{result['tp']}/{result['targets']} | {result['fp']} |")


def lost_local_targets(directory):
    failures=[]
    for path in sorted((WORK/directory).glob("*.json")):
        data=json.loads(path.read_text())
        threshold=data["policy"]["new_threshold"]
        for fixed,focus in zip(data["frames"]["fixed"],data["frames"]["focus"],strict=True):
            if fixed["truth"] is None or focus["roi"] is None:
                continue
            reference=match(fixed["truth"],[p for p in fixed["predictions"] if p[4]>=threshold])[0]
            local=match(focus["truth"],[p for p in focus["predictions"] if p[4]>=threshold])[0]
            x,y,z,t=focus["roi"]
            for index in sorted(reference-local):
                a,b,c,d=fixed["truth"][index]
                failures.append(dict(clip=Path(data["source"]).name,time_s=fixed["time_s"],
                                     target_center_inside_roi=x<=(a+c)/2<=z and y<=(b+d)/2<=t,
                                     local_predictions=len(focus["predictions"])))
    return failures


def main():
    data=load("data_audit.json")
    policy=load("policy.json")
    results=load("results.json")
    replay=load("replay_summary.json")
    prior_replay=load("replay_prior_weight_summary.json")
    training=load("training_complete.json")
    tib_audit=load("tib_dataset_audit.json")
    comparison=load("field_weight_comparison.json")
    ort=load("export/verification.json")
    threshold=policy["new_threshold"]
    assert len(ort["checks"])==10
    assert all(check["min_iou"]>=.99 and check["max_score_error"]<=.01 for check in ort["checks"])
    table=[
        "| 素材 | 方案 | 精确率 | 召回率 | 命中/真值 | 未匹配预测 |",
        "|---|---|---:|---:|---:|---:|",
        row("NPS 验证","本轮阈值",policy["nps_validation"]),
    ]
    for name,key in [("NPS 留出序列","nps_test"),("FRED 室外","fred_outdoor"),("实飞复核帧","field")]:
        items=results[key]
        table.extend(row(name,label,items[metric]) for label,metric in [
            ("旧权重，0.55","prior_fixed"),("新权重，0.55","new_fixed"),(f"新权重，{threshold:.2f}","new_calibrated")
        ])
    table.append(row("实飞连续回放","固定切片",replay["fixed"]["annotated"]))
    table.append(row("实飞连续回放","AFOD 局部搜索",replay["focus"]["annotated"]))
    table.append(row("实飞连续回放","上一版权重，固定切片",prior_replay["fixed"]["annotated"]))
    table.append(row("实飞连续回放","上一版权重，AFOD 局部搜索",prior_replay["focus"]["annotated"]))
    table.append(row("FRED 室外","AFOD 局部搜索",results["fred_outdoor"]["focus_calibrated"]))
    size_rows=["| 素材 | 方案 | <8 px | 8–16 px | 16–32 px | ≥32 px |","|---|---|---:|---:|---:|---:|"]
    for name,key in [("NPS 留出序列","nps_test"),("FRED 室外","fred_outdoor"),("实飞复核帧","field")]:
        for label,metric in [("旧权重，0.55","prior_fixed"),("新权重，0.55","new_fixed"),
                             (f"新权重，{threshold:.2f}","new_calibrated")]:
            bins=results[key][metric]["fixed_full640_size_bins"]
            entries=[f"{bins[b]['hits']}/{bins[b]['targets']}" for b in ("<8","8-16","16-32",">=32")]
            size_rows.append(f"| {name} | {label} | "+" | ".join(entries)+" |")
    timing_rows=["| 实飞回放方案 | 局部帧／总帧 | 平均模型调用／帧 | 中位数 ms | P95 ms |",
                 "|---|---:|---:|---:|---:|"]
    for key,label in [("fixed","固定切片"),("focus","AFOD 局部搜索")]:
        m=replay[key]
        timing_rows.append(f"| {label} | {m['local_frames']}/{m['replayed_frames']} | {m['mean_model_calls']:.2f} | {m['median_ms']:.1f} | {m['p95_ms']:.1f} |")
        m=prior_replay[key]
        timing_rows.append(f"| 上一版权重，{label} | {m['local_frames']}/{m['replayed_frames']} | {m['mean_model_calls']:.2f} | {m['median_ms']:.1f} | {m['p95_ms']:.1f} |")
    fixed=replay["fixed"]["annotated"]
    focused=replay["focus"]["annotated"]
    deployment_pass=all(fixed[k]>=.9 for k in ("precision","recall"))
    use_focus=focused["tp"]>=fixed["tp"] and focused["precision"]>=fixed["precision"] and replay["focus"]["mean_model_calls"] < replay["fixed"]["mean_model_calls"]
    acceptance=dict(target=dict(precision=.9,recall=.9),field_reference_pass=deployment_pass,
                    field_afod_pass=all(focused[k]>=.9 for k in ("precision","recall")),
                    field_confirmed_negative_frames=0,independent_fred_test=results["fred_outdoor"]["new_calibrated"],
                    board_tested=False,afod_preserved_field_count_and_precision_with_fewer_calls=use_focus)
    (WORK/"acceptance.json").write_text(json.dumps(acceptance,indent=2))
    misses=[]
    for r in load_lines(WORK/"evaluation/new_field.jsonl"):
        boxes=[p for p in r["predictions"] if p[4]>=threshold]
        hits,used=match(r["truth"],boxes)
        if len(hits)<len(r["truth"]):
            misses.append(dict(clip=r["sequence"],time_s=r["time_s"],frame=r["frame_index"],unmatched_predictions=len(boxes)-len(used)))
    (WORK/"field_misses.json").write_text(json.dumps(misses,indent=2))
    local_losses={key:lost_local_targets(folder) for key,folder in
                  (("new_weight","replay"),("prior_weight","replay_prior_weight"))}
    (WORK/"afod_local_misses.json").write_text(json.dumps(local_losses,indent=2))
    tib_count=tib_audit["matched_file_pairs"]
    snippets=[
        "# 小无人机检测训练与局部搜索验证",
        f"沿用上一版 YOLO26s-P2 权重训练 6 轮，耗时 {training['elapsed_s']/60:.1f} 分钟。"
        f"现场检测在固定切片配置下{'达到' if deployment_pass else '仍未达到'}精确率和召回率均 90% 的门槛。"
        "实飞是同一个已经回看过的架次，仅有 39 张人工确认有目标帧，另 1 张待确认帧排除。"
        "对房屋和消防栓的持续误报需要经人工确认的无目标片段。",
        "## 数据来源与划分",
        f"- NPS-Drones 作者试验使用安装在固定翼机身上的 GoPro 拍摄其他飞行器。"
        f"本轮取得 16 段原视频与更新版逐帧框。原图框短边中位数 {data['nps_original_short_side_percentiles']['median']:.1f} 像素，"
        f"{data['nps_native_short_side_lt16']}/{data['nps_native_boxes']} 个原始全帧框短边小于 16 像素。"
        "采用作者明示的 BSD-3-Clause 数据许可。固定翼外观和拍摄地点与 M4E 现场有差异。"
        " [数据与许可](https://charlesbouman.org/UAV_Dataset/)",
        f"- 训练 3,743 张，由 1,398 张 NPS 原帧、695 张原像素裁剪和 1,650 张上轮训练样本组成，含 400 张背景样本。"
        f"NPS 验证 834 张、测试 848 张，分别来自 3 段完整留出序列。按原视频划分，解码像素精确哈希无跨组重复。"
        "原始资料未明确所有视频之间的架次边界，场地和背景相近。独立 FRED 及项目实飞素材仅参与回归。",
        f"- TIB-Net 发布者说明是约 500 米地面固定相机，提供逐图 VOC 标注。已取得 {tib_count} 对文件并检查尺寸和框边界，"
        f"实测目标短边中位数 {tib_audit['original_short_side_median']:.1f} 像素，另完成 24 张分散样本的目视抽查。"
        "抽查覆盖弱光、建筑和树线。发布仓库的 MIT 许可与论文的 CC BY 4.0 分别可查，数据包的独立授权未明示。"
        "本轮训练只使用上面列明的来源。 [作者数据入口](https://github.com/kyn0v/TIB-Net)",
        "- ARD-MAV 由机载相机拍摄，作者发布 60 段视频和 VOC 标注。Google Drive 报下载配额耗尽，SharePoint 链接已撤销。"
        "未取得全集，也未确认数据文件单独许可。 [作者发布页](https://github.com/WindyLab/Global-Local-MAV-Detection)",
        "## 检测结果",
        "各行使用 IoU ≥0.5 的一对一匹配。未匹配预测可能来自背景、定位不足或重复框。"
        f"0.55 沿用上一轮切片复核阈值。{threshold:.2f} 仅由 NPS 验证序列选择。",
        "\n".join(table),
        f"固定 0.55 阈值时，两权重同时命中 {comparison['old_1_new_1']} 帧，"
        f"旧权重独自命中 {comparison['old_1_new_0']} 帧，新权重独自命中 {comparison['old_0_new_1']} 帧。"
        f"共同漏检 {comparison['old_0_new_0']} 帧。现场示例见 field_examples.jpg，绿框来自人工标注，红框来自模型预测。",
        "NPS 片段存在插值框和视觉难以辨认的目标，作者将未出现框的采样帧保留在检测口径中。"
        "FRED 同样使用作者 RGB 标注，其中遮挡、弱光及同类目标多架共现会影响结果。",
        "按统一的整帧 640 输入缩放后短边统计命中和真值。切片和局部放大时实际输入目标像素会更大。",
        "\n".join(size_rows),
        "## SpireCV AFOD",
        "GitHub master 的默认参数包含 AFOD 名称，完整节点代码在 Gitee 作者镜像。节点使用独立全图与局部检测结果，"
        "默认连续 5 帧确认、5 帧丢失解锁，局部边长按目标长边 12 倍起步、稳定后收至 8 倍。"
        "AFOD 由底层检测器提供候选，权重属于配置的检测器。原节点通过 SpireMS 连接两个检测器。"
        "作者仓库列出 Apache-2.0，同时 README 声明个人用途限制，因此本次独立实现状态机并复用 UDTA 模型与推理。"
        " [AFOD 官方实现](https://gitee.com/amovlab/SpireCV/blob/c09e3c1533ae7b4765c64c3a525b1999fa5460b6/spirecv/algorithm/autofocus_det/AutoFocusDetCppNodes/sv2_autofocus_det.cpp)"
        " · [SpireCV README](https://gitee.com/amovlab/SpireCV)",
        "UDTA 实验采用 5 次一致候选进入局部检测，丢失约 0.42 秒退回自动切片，每秒再扫一次全局。"
        "局部候选依据中心和尺度关联，计数只来自实际推理框。该实验以单个局部区域为主，多目标 FRED 以所有真值统计。"
        "局部检测仅是画面裁剪，结果可以证明连续检测表现和计算量，原机身份与跟飞控制仍需独立验收。",
        "两种连续回放在全局搜索阶段都以全局和局部置信度的几何平均打分。凡全局置信度小于输出阈值的平方，其局部复核分数即使为 1 也无法通过，"
        "因此两种方案都省略了这类复核调用。",
        "\n".join(timing_rows),
        f"新权重的 AFOD 局部帧有 {len(local_losses['new_weight'])} 个目标由固定切片命中、局部检测漏掉，"
        f"其中 {sum(not r['target_center_inside_roi'] for r in local_losses['new_weight'])} 个目标中心落在裁剪区外。"
        "逐帧位置保存在 afod_local_misses.json。",
        "桌面数据来自 RTX 4060 FP32。计时包含缩放、推理、回映与复核，排除解码、图传、绘制、跟踪和控制。"
        "两种回放配置共享同一权重和置信度，包含全部人工复核原帧。实时秒数与帧号见逐帧记录。",
        "640 ONNX 已使用现有部署解码器在桌面 CPU 验证 10 张输入的框匹配和置信度一致性。妙算 3 的吞吐、广角解码分辨率和现场误报仍待独立验收。"
    ]
    (WORK/"report.md").write_text("\n\n".join(snippets)+"\n")
    full_commands=[
        f"cd {ROOT}",
        "# 本轮阶段命令。已有训练目录保护，重训应使用独立工作目录。",
        f"mkdir -p {WORK}/raw/nps",
        f"curl -fL -o {WORK}/raw/nps/Video_Annotation-v2.zip https://charlesbouman.org/UAV_Dataset/Video_Annotation-v2.zip",
        f"curl -fL -o {WORK}/raw/nps/LICENSE.txt https://charlesbouman.org/UAV_Dataset/pubs/LICENSE.txt",
        ".venv/bin/python -m scripts.tiny_uav_fetch",
        ".venv/bin/python -m scripts.tiny_uav_prepare",
        "bash scripts/run_env.sh -m scripts.tiny_uav_train",
        "bash scripts/run_env.sh -m scripts.tiny_uav_eval",
        f"UDTA_FIELD_P2_WORK={WORK} bash scripts/run_env.sh -m scripts.field_p2_export",
        "bash scripts/run_env.sh -m scripts.tiny_uav_replay",
        "bash scripts/run_env.sh -m scripts.tiny_uav_replay --prior-weight",
        ".venv/bin/python -m scripts.tiny_uav_examples",
        ".venv/bin/python -m scripts.tiny_uav_report",
    ]
    (WORK/"commands.txt").write_text("\n".join(full_commands)+"\n")
    files=["manifest.jsonl","data_audit.json","policy.json","results.json","acceptance.json","report.md",
           "commands.txt","export/uav_p2.pt","export/uav_p2.onnx","export/verification.json",
           "replay_summary.json","replay_prior_weight_summary.json","field_examples.jpg","field_weight_comparison.json",
           "afod_local_misses.json"]
    videos=sorted((WORK/"replay").glob("*.mp4"))+sorted((WORK/"replay_prior_weight").glob("*.mp4"))
    assert len(videos)==4
    for path in videos:
        meta=load(str(path.relative_to(WORK).with_suffix(".json")))
        assert len(meta["frames"]["fixed"]) in (98,773)
        assert [r["frame_index"] for r in meta["frames"]["fixed"]] == [r["frame_index"] for r in meta["frames"]["focus"]]
        files.append(str(path.relative_to(WORK)))
    hashes={name:hashlib.sha256((WORK/name).read_bytes()).hexdigest() for name in files}
    (WORK/"completion.json").write_text(json.dumps(dict(experiment_complete=True,acceptance=acceptance,sha256=hashes),indent=2))
    print("REPORT_COMPLETE",fixed["tp"],focused["tp"],flush=True)


if __name__=="__main__":
    main()
