"""Summarize Gazebo matrix without changing measurements or model files."""
import argparse
from collections import Counter
import csv
import json

from indoor_sim.evaluate import iou
from indoor_sim.final_model import OUT
from .run import DATA, SPLIT
from .world import CASES, KINDS


def ratio(num, den):
    return f"{100*num/den:.1f}%" if den else "—"


def summarize(data, results):
    rows = []
    for case in CASES:
        for target in KINDS:
            name = f"{target}_{case}"
            metric = results/name/"metrics.json"
            if not metric.is_file():
                continue
            score = json.loads(metric.read_text())
            truth = [json.loads(line) for line in (data/name/"truth.jsonl").read_text().splitlines()]
            tracking = score["tracking"]
            counts = Counter(row["visibility"] for row in truth)
            recovery = tracking["reappearance"]
            row = dict(sequence=name, case=case, target=target, frames=len(truth),
                       correct=tracking["correctly_localized_frames"], visible=tracking["visible_target_frames"],
                       fully_occluded=counts["occluded"], recovered=recovery["confirmed_events"],
                       recovery_opportunities=recovery["eligible_events"], empty_frames=counts["absent"],
                       empty_with_box=tracking["by_visibility"]["absent"]["box_outputs"],
                       occluded_with_box=tracking["by_visibility"]["occluded"]["box_outputs"],
                       p95_ms=tracking["pipeline_timing"]["p95_ms"])
            for label in ("4", "5", "8"):
                obj = score["objects"]["per_class"][label]
                contour = score["perception"]["class_masks"]["per_class"][label]
                for key in ("tp","fp","fn","matched_distances","matched_distance_mae_m"):
                    row[f"{label}_{key}"] = obj[key]
                row[f"{label}_contour_f1"] = contour["contour_f1"]
            row.update(near_obstacle_hits=0, near_obstacle_frames=0)
            if case == "near":
                with (results/name/"objects.jsonl").open() as handle:
                    for actual, predicted in zip(truth, map(json.loads, handle), strict=True):
                        near = next((obj for obj in actual["obstacles"] if obj["instance_id"] == 15), None)
                        if near is None:
                            continue
                        row["near_obstacle_frames"] += 1
                        row["near_obstacle_hits"] += int(any(
                            obj["class_id"] == near["class_id"] and
                            iou(obj["bbox_xywh"], near["bbox_xywh"]) >= .5
                            for obj in predicted["obstacles"]
                        ))
            depth = score["perception"]["obstacle_depth"]
            row.update(depth_coverage=depth["coverage"], depth_mae_m=depth["mae_m"])
            rows.append(row)
    return rows


def write_report(data, results):
    rows = summarize(data, results)
    if not rows:
        raise RuntimeError("No completed Gazebo evaluations")
    path = results/"逐场景结果.csv"
    with path.open("w", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    lines = ["# Gazebo 室内感知复测", "",
             f"已完成 {len(rows)}/{len(CASES)*len(KINDS)} 组，共 {sum(r['frames'] for r in rows)} 帧。",
             "感知模型保持既有交付版权重，读取 Gazebo RGB 视频。近障组提供预设的相机安装高度。",
             "分割和深度只在评分阶段读取。完整目标真值来自同轨迹下去除遮挡物的第二次渲染。",
             "安装高度、轨迹、目标外形和灯光见每个序列保存的 SDF 和配套代码。", "",
             "|场景|目标|可见帧命中率|完全遮挡帧|重捕获|空场误报|单目深度覆盖率|有效像素距离 MAE|P95|",
             "|---|---|---:|---:|---:|---:|---:|---:|---:|"]
    def fmt(v, unit=""):
        return f"{v:.2f}{unit}" if v is not None else "—"
    for row in rows:
        hit = ratio(row["correct"],row["visible"])
        depth = ratio(row["depth_coverage"],1) if row["depth_coverage"] is not None else "—"
        lines.append(f"|{row['case']}|{row['target']}|{hit}|{row['fully_occluded']}|"
                     f"{row['recovered']}/{row['recovery_opportunities']}|{row['empty_with_box']}/{row['empty_frames']}|"
                     f"{depth}|{fmt(row['depth_mae_m'],' m')}|{fmt(row['p95_ms'],' ms')}|")
    lines += ["", "|静态障碍|实例精确率|实例召回率|轮廓 F1（序列均值）|",
              "|---|---:|---:|---:|"]
    for label, name in (("4","柱体"),("5","箱体"),("8","横栏")):
        tp,fp,fn = [sum(row[f"{label}_{key}"] for row in rows) for key in ("tp","fp","fn")]
        f1 = [row[f"{label}_contour_f1"] for row in rows if row[f"{label}_contour_f1"] is not None]
        lines.append(f"|{name}|{ratio(tp,tp+fp)}|{ratio(tp,tp+fn)}|{fmt(sum(f1)/len(f1) if f1 else None)}|")
    close_hits = sum(row["near_obstacle_hits"] for row in rows)
    close_frames = sum(row["near_obstacle_frames"] for row in rows)
    if close_frames:
        lines += ["", f"低机位组的新增近箱体独立计分，命中 {close_hits}/{close_frames} 帧。"]
    lines += ["", "可见帧命中要求预测框与完整投影框 IoU ≥ 0.5。重捕获要求目标重新出现后连续命中 3 帧。",
              "表中的延迟是桌面离线解码和感知处理耗时。MAE 只统计有距离预测的真实障碍像素。",
              "低照由 Gazebo 灯光调整产生，拖影由 Gazebo RGB 后处理模拟。",
              "Gazebo 的几何模型和相机成像均为近似。现阶段评估范围为室内视觉感知，实际相机、妙算 3 和现场任务表现需另有实测证据。"]
    (results/"Gazebo复测报告.md").write_text("\n".join(lines)+"\n")
    print(f"Summarized {len(rows)} Gazebo sequences",flush=True)


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run-id")
    args=parser.parse_args()
    name=SPLIT if args.run_id is None else f"{SPLIT}_{args.run_id}"
    write_report(DATA if args.run_id is None else DATA.parent/name,OUT/name)
