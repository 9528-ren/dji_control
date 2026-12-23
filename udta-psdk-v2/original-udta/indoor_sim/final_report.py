"""Aggregate success, false alarms, recovery, distance coverage and frame latency."""
import csv
import json
from pathlib import Path

import numpy as np

from .benchmark import RUNS
from .evaluate import iou
from .final_model import OUT,TARGETS


def pct(n,d):
    return f"{100*n/d:.1f}%" if d else "—"


def main():
    lines=["# 室内感知仿真交付版验收记录","",
           "覆盖目标检测与连续定位、障碍实例和轮廓、距离、相机输入异常。现场无人机、外部相机和妙算 3 的测量属于下一阶段。","",
           "同一原始矩阵回归对比使用完全相同的视频。障碍模型使用 1600 张随机训练图，运动目标使用第一轮的 720 张训练图，各自的组件筛选另外使用 420 张随机图，训练与测试共享渲染器、外形和材质族。检测只读取 RGB，测距还使用相机参数。逐帧真值只在评分阶段读取。",""]
    lines += ["## 与原三种跟踪器的同视频对照","","|目标|LETrack|SGLATrack|AVTrack|当前交付版|","|---|---:|---:|---:|---:|"]
    with (RUNS/"tracking.csv").open() as f:
        baseline=list(csv.DictReader(f))
    for target in TARGETS:
        values=[]
        for tracker in ("LETrack","SGLATrack","AVTrack"):
            group=[v for v in baseline if v["target"]==target and v["tracker"]==tracker]
            values.append(pct(sum(int(v["correct"]) for v in group),sum(int(v["visible"]) for v in group)))
        subset=[json.loads(p.read_text())["tracking"] for p in (OUT/"delivery_matrix").glob(target+"_*/metrics.json")]
        values.append(pct(sum(v["correctly_localized_frames"] for v in subset),sum(v["visible_target_frames"] for v in subset)))
        lines.append("|"+"|".join([target,*values])+"|")
    lines+=["","旧版使用 YOLO 与单目标跟踪器，交付版采用双模型语义分割、组件筛选、跨帧关联及检测补偿，小车和假人增加最多 0.25 秒的稀疏光流补跟。此表比较整条链路。",""]
    details=[]
    for split,expected in (("delivery_matrix",70),("delivery_rooms",36),("delivery_challenge",6)):
        paths=sorted((OUT/split).glob("*/metrics.json"))
        if len(paths)!=expected:
            raise ValueError(f"{split}: expected {expected}, found {len(paths)}")
        data={p.parent.name:json.loads(p.read_text()) for p in paths}
        titles={"delivery_matrix":"原 70 段矩阵","delivery_rooms":"12 个不同布局的 36 段测试（含最终留出布局）","delivery_challenge":"近障碍、低机位和透明板专项"}
        lines += [f"## {titles[split]}","","|目标|正确 / 可见帧|召回率|负样本输出框 / 空场帧|稳定重捕获 / 机会|桌面延迟 P95|","|---|---:|---:|---:|---:|---:|"]
        for target in TARGETS:
            subset={k:v for k,v in data.items() if k.startswith(target+"_")}
            t=[v["tracking"] for v in subset.values()]
            correct=sum(x["correctly_localized_frames"] for x in t)
            total=sum(x["visible_target_frames"] for x in t)
            fp=sum(x["by_visibility"]["absent"]["box_outputs"] for x in t)
            neg=sum(x["by_visibility"]["absent"]["frames"] for x in t)
            events=sum(x["reappearance"]["eligible_events"] for x in t)
            recovered=sum(x["reappearance"]["confirmed_events"] for x in t)
            delays=[]
            for name,metric in subset.items():
                with (OUT/split/name/"frames.csv").open() as f:
                    delays += [float(r["pipeline_ms"]) for r in csv.DictReader(f) if int(r["frame"])>=2]
                details.append(dict(split=split,sequence=name,recall=metric["tracking"]["correct_frame_recall"],
                                    p95_ms=metric["tracking"]["pipeline_timing"]["p95_ms"],
                                    depth_coverage=metric["perception"]["obstacle_depth"]["coverage"],
                                    depth_mae_m=metric["perception"]["obstacle_depth"]["mae_m"]))
            lines.append(f"|{target}|{correct} / {total}|{pct(correct,total)}|{fp} / {neg}|{recovered} / {events}|{np.percentile(delays,95):.1f} ms|")
        lines+=["","|障碍|实例精确率|实例召回率|平均轮廓 F1¹|","|---|---:|---:|---:|"]
        for cls,label in (("4","柱体"),("5","箱体"),("8","横栏及专项板")):
            objs=[v["objects"]["per_class"][cls] for v in data.values()]
            tp,fp,fn=(sum(x[k] for x in objs) for k in ("tp","fp","fn"))
            f1=[v["perception"]["class_masks"]["per_class"][cls]["contour_f1"] for v in data.values()]
            lines.append(f"|{label}|{pct(tp,tp+fp)}|{pct(tp,tp+fn)}|{np.mean([n for n in f1 if n is not None]):.3f}|")
        depths=[v["perception"] for v in data.values()]
        n=sum(v["obstacle_depth"]["valid_pixels"] for v in depths)
        mae=sum((v["obstacle_depth"]["mae_m"] or 0)*v["obstacle_depth"]["valid_pixels"] for v in depths)/n
        lines+=["",f"单目障碍深度覆盖率 {pct(n,sum(v['obstacle_pixels'] for v in depths))}，有效像素平均绝对误差 {mae:.2f} m。",""]
    lines += ["## 最终留出的 9401、9402、9403 布局","",
              "这 9 段在最后一轮模型结构和训练参数确定后生成。按目标统计可见帧命中与空场误报。",""]
    for target in TARGETS:
        subset=[json.loads(p.read_text())["tracking"] for p in (OUT/"delivery_rooms").glob(target+"_room94*/metrics.json")]
        n=sum(t["visible_target_frames"] for t in subset)
        hits=sum(t["correctly_localized_frames"] for t in subset)
        fp=sum(t["by_visibility"]["absent"]["box_outputs"] for t in subset)
        lines.append(f"- {target} 定位 {hits}/{n}（{pct(hits,n)}），空场误报 {fp}/48 帧。")
    lines+=["","¹ 逐序列计算轮廓 F1，取有定义序列的算术平均值。目标框按可见及部分遮挡帧的完整投影 IoU ≥ 0.5 计为命中。实例框按同类 IoU ≥ 0.5 做一对一匹配。重捕获从重新出现后连续命中 3 帧确认。延迟包含解码、预处理、推理、关联，不含显示、SDK 传输和文件写入。","",
            "## 近距离专项","", "仅统计新增约 1.85 m 处面板。每帧以同类预测框 IoU ≥ 0.5 判为定位成功。透明板以 88% 后景透射近似，无法复现镜面多径和真实玻璃光学。",""]
    for kind in ("near_obstacles","glass_empty"):
        hits=frames=0
        for t in TARGETS:
            seq=f"{t}_{kind}"
            src=OUT/"challenge_inputs"/seq/"truth.jsonl"
            if not src.is_file():
                src=OUT.parent/"indoor_final"/"challenge_inputs"/seq/"truth.jsonl"
            truth=src.read_text().splitlines()
            pred=(OUT/"delivery_challenge"/seq/"objects.jsonl").read_text().splitlines()
            for a,b in zip(truth,pred):
                gt=next((x for x in json.loads(a)["obstacles"] if x["instance_id"]==41),None)
                if gt:
                    frames+=1
                    hits+=any(x["class_id"]==8 and iou(x["bbox_xywh"],gt["bbox_xywh"])>=.5 for x in json.loads(b)["obstacles"])
        lines.append(f"- {kind} 面板定位 {hits}/{frames} 帧。")
    lines+=["","## 可选双目深度专项","","理想同步、已校正的双目对，假定基线 0.12 m；视差通过左右一致性过滤。表中只统计近面板。","",
            "|环境|有效覆盖率|有效像素 MAE|距离高估超过 1 m 的有效像素比例|","|---|---:|---:|---:|"]
    stereo_file=OUT/"stereo.csv"
    if not stereo_file.is_file():
        stereo_file=OUT.parent/"indoor_final"/"stereo.csv"
    with stereo_file.open() as f:
        stereo=list(csv.DictReader(f))
    for mode in ("normal","plain","dim","glass"):
        samples=[s for s in stereo if s["region"]=="panel" and s["mode"]==mode]
        count=sum(int(s["valid"]) for s in samples)
        lines.append(f"|{mode}|{pct(count,sum(int(s['pixels']) for s in samples))}|{sum(float(s['abs_error_sum_m']) for s in samples)/max(count,1):.2f} m|{pct(sum(int(s['overestimate_gt_1m']) for s in samples),count)}|")
    lines+=["","## 现场前置条件","",
            "- 用计划安装的相机和镜头采集已标注的室内视频，包括空场、遮挡重现、同类干扰、贴边近障和玻璃。以独立连续视频分组复核召回、误跟、障碍漏检、距离高估和无有效深度的比例。",
            "- 对实际分辨率完成相机内参、畸变和安装姿态标定，实测距离基准。双目还需测基线、双相机外参、帧同步偏差及有效视差范围。单目接地点估距假设平地和已知姿态，离地高度变化会引入偏差。",
            "- 用妙算 3 在实际输入频率下连续回放并测量从采集到输出的延迟、掉帧、温度和内存，单独验证断连恢复。模拟的帧状态包括重复时间戳、缺帧、画面冻结、黑场及过曝。",
            "- 当前类别覆盖柱、箱和横栏。墙体、天花板、悬线、反光面等需要单独标注验证。通过指标须按现场允许的最近距离、漏检容忍度和决策时限与控制负责人确定。",""]
    (OUT/"验收报告.md").write_text("\n".join(lines))
    with (OUT/"per_sequence.csv").open("w",newline="") as f:
        w=csv.DictWriter(f,fieldnames=details[0])
        w.writeheader()
        w.writerows(details)


if __name__=="__main__":
    main()
