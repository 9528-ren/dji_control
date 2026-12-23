"""Build the optimization report from fixed-threshold replay evidence."""
import hashlib
import json
from pathlib import Path
import numpy as np
from scripts.field_candidate_consensus import OUTPUT


def read(name):
    return json.loads((OUTPUT/name).read_text())


def row(name,result):
    return (f"| {name} | {result['tp']}/{result['targets']} | {result['fp']} | "
            f"{result['precision']:.1%} | {result['recall']:.1%} |")


def main():
    field=read("field.json")
    fred=read("fred.json")
    verifier=read("consensus.json")
    temporal=read("temporal.json")
    precision=read("mixed_precision.json")
    serial=read("guarded_serial.json")
    pruning=read("prune.json")
    batch, old, guarded=(field["metrics"][key] for key in ("fixed","afod","guarded"))
    matches=field["parity"]
    parity=sum(check["passed"] for check in matches)
    times=np.array([(r["single_ms"],r["batch_ms"]) for r in matches[1:]])
    timings=dict(sample_count=len(times),one_by_one_median_ms=float(np.median(times[:,0])),
                 batched_median_ms=float(np.median(times[:,1])),
                 one_by_one_p95_ms=float(np.percentile(times[:,0],95)),
                 batched_p95_ms=float(np.percentile(times[:,1],95)))
    table=["| 实飞方案 | 命中/真值 | 未匹配预测 | 精确率 | 召回率 |","|---|---:|---:|---:|---:|",
           row("上一轮 AFOD，逐块推理",old),row("固定切片，批量推理",batch),
           row("局部检测带全局回退，批量推理",guarded),
           row("局部检测带全局回退，逐块 FP32",serial),
           row("双权重复核",verifier["field"]["verification"]),
           row("过去帧确认",temporal["results"]["field"]["confirmed"])]
    fred_rows=["| FRED 室外 | 命中/真值 | 未匹配预测 | 精确率 | 召回率 |","|---|---:|---:|---:|---:|"]
    for key,label in [("fixed","固定切片"),("afod","原 AFOD 状态机"),("guarded","带回退的 AFOD")]:
        fred_rows.append(row(label,fred[key]))
    precision_rows=["| 逐块模式 | 素材 | 命中/真值 | 未匹配预测 | 中位耗时 ms | P95 ms |",
                    "|---|---|---:|---:|---:|---:|"]
    for group,label in (("field","实飞"),("fred","FRED"),("nps","NPS")):
        for mode,r in precision["results"][group].items():
            precision_rows.append(f"| {mode.upper()} | {label} | {r['tp']}/{r['targets']} | {r['fp']} | "
                                  f"{r['full_sample_median_ms']:.1f} | {r['full_sample_p95_ms']:.1f} |")
    fp16_parity=sum(r["passed"] for r in precision["parity"])
    safe_batch=parity==len(matches)
    parity_summary = f"{parity}/{len(matches)}"
    guarded_gain = guarded['tp']-old['tp']
    verification_diagnostics=["| FRED 其余序列 | 命中/真值 | 未匹配预测 | 精确率 | 召回率 |","|---|---:|---:|---:|---:|",
      row("固定切片",verifier["fred_other_sequences"]["baseline"]),
      row("双权重复核",verifier["fred_other_sequences"]["verification"]),
      row("过去帧确认",temporal["results"]["fred_other_sequences"]["confirmed"])]
    escaped_commands = "\n".join([
        "cd /home/stafff/my_work/UDTA",
        ".venv/bin/python -m scripts.field_candidate_consensus",
        ".venv/bin/python -m scripts.field_temporal_confirmation",
        "bash scripts/run_env.sh -m scripts.field_focus_benchmark",
        "bash scripts/run_env.sh -m scripts.field_precision_benchmark",
        "bash scripts/run_env.sh -m scripts.field_prune_benchmark",
        ".venv/bin/python -m scripts.field_focus_report",
    ])
    result_lines=[
        "# 实飞小目标检测与局部搜索优化",
        "沿用同一个上一版权重、同一 0.55 检测阈值、相同切片覆盖与坐标回映，比较批量推理和局部回退。"
        "独立性有限的实飞回归仍只有 39 个已确认目标，没有已确认的无目标片段。",
        "\n".join(table),
        "批量试验把整帧与相邻切片分组送入同一次推理，再批量复核局部候选。单组最多 6 张。"
        "阈值、检测分支、坐标回映和重叠合并逻辑沿用现有实现。",
        f"逐块与批量的实飞采样通过 {parity_summary} 一致性检查，门槛为相同框数、一对一 IoU ≥0.99、置信度差 ≤0.01。"
        f"在 {timings['sample_count']} 张配对计时帧上，桌面固定切片中位耗时从 {timings['one_by_one_median_ms']:.1f} ms "
        f"变为 {timings['batched_median_ms']:.1f} ms，P95 从 {timings['one_by_one_p95_ms']:.1f} ms 变为 {timings['batched_p95_ms']:.1f} ms。",
        "局部框置信度不足、无法关联或中心明显跳变时，本帧立即执行固定切片。局部检测期间每三分之一秒刷新一次全局。"
        "全局刷新期间无法确认相同空间候选时重新进入确认，视频回放使用真实帧时间推进状态。",
        f"带回退配置在 871 帧实飞回放中执行了 {guarded['states']['fallback']} 次即时回退，"
        f"与上一轮 AFOD 的命中差为 {guarded_gain:+d}，未匹配预测差为 {guarded['fp']-old['fp']:+d}。"
        f"当前批量固定切片和回退版分别平均调用 {batch['video_mean_calls']:.2f}、{guarded['video_mean_calls']:.2f} 个输入视图／帧，"
        f"P95 分别为 {batch['video_p95_ms']:.1f}、{guarded['video_p95_ms']:.1f} ms。",
        f"为去掉批处理这个变量，另用逐块 FP32 Replay 复测局部回退。它执行 {serial['states']['fallback']} 次即时回退，"
        f"平均 {serial['video_mean_calls']:.2f} 个输入视图／帧，P95 为 {serial['video_p95_ms']:.1f} ms。"
        "上一轮 AFOD 时延来自上一轮相同电脑的回放记录。两轮回放的真值帧、源录像和阈值一致。",
        "\n".join(fred_rows),
        "双权重复核与过去帧确认使用四段 FRED 序列选择参数，另三段作复用素材的对照。双权重实验使用已有逐帧缓存，"
        "尚无机载速度数据。过去帧确认读取同一视频过去 0.25 秒的检测，不推断未检出的目标框。",
        "\n".join(verification_diagnostics),
        "逐块 FP16 对照在同一批帧上交替运行 FP32 和 FP16，网络大小、权重以及置信度阈值固定。"
        "实飞耗时还包含间隔抽出的未标注帧，命中与未匹配预测只统计已标注帧。公开集为分散抽样。",
        "\n".join(precision_rows),
        f"FP16 的框数、坐标、分数严格一致性通过 {fp16_parity}/{len(precision['parity'])} 张。"
        "速度收益和相同召回计数来自本轮抽样。框的数值变化与妙算 3 实测需要分别复核。",
        f"合并前提前过滤在 {pruning['exact']}/{pruning['frames']} 张上得到完全相同的最终预测和复核调用数。"
        f"中位耗时从 {pruning['median_ms']['normal']:.1f} ms 变为 {pruning['median_ms']['pruned']:.1f} ms。"
        "提前过滤依赖局部复核置信度上界 1 和几何平均打分公式，先按当前冻结阈值计算全局置信度下限。",
        "现场主线继续使用逐块固定切片，单独保留 FP16 推理候选。局部回退、双权重复核和时间确认的取舍详见上表。",
        "批量性能来自 RTX 4060，计时涵盖预处理、推理、后处理与候选回映，排除解码、传输、标注绘制和跟踪。"
        "当前工程的固定单张 ONNX 与批量运行是不同接口。硬件实测、端到端时延、误报事件和航空目标身份仍待验收。",
        "## 复现",
        f"```bash\n{escaped_commands}\n```",
    ]
    (OUTPUT/"report.md").write_text("\n\n".join(result_lines)+"\n")
    (OUTPUT/"commands.txt").write_text(escaped_commands+"\n")
    artifacts=["report.md","commands.txt","settings.json","field.json","fred.json","consensus.json","consensus_policy.json",
               "temporal.json","mixed_precision.json","guarded_serial.json","prune.json"]
    videos=sorted((OUTPUT/"replay").glob("*.mp4"))
    assert len(videos)==2
    for video in videos:
        metadata=video.with_suffix(".json")
        results=json.loads(metadata.read_text())
        assert [r["frame_index"] for r in results["guarded"]]==[r["frame_index"] for r in results["fixed"]]
        artifacts.extend([str(video.relative_to(OUTPUT)),str(metadata.relative_to(OUTPUT))])
    completion=dict(status="Offline comparisons, video replay and summaries completed",batch_passed=bool(safe_batch),timings=timings,
                    field_precision_recall_goal_met=bool(any(r["precision"]>=.9 and r["recall"]>=.9 for r in (old,batch,guarded))),
                    field_annotated_frames=39,field_confirmed_negative_frames=0,manifold3_measured=False,
                    sha256={name:hashlib.sha256((OUTPUT/name).read_bytes()).hexdigest() for name in artifacts})
    (OUTPUT/"completion.json").write_text(json.dumps(completion,indent=2))
    print(json.dumps(dict(parity=parity_summary,timings=timings,field={k:(v["tp"],v["fp"]) for k,v in field["metrics"].items()})))


if __name__=="__main__":
    main()
