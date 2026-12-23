"""Aggregate recorded predictions, visualize results, and write a reproducible report."""
import argparse
import json
from pathlib import Path

from validate_complex_uav import ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--work", type=Path, default=Path("/media/stafff/data2/UDTA_validation/complex_20261207"))
    args = parser.parse_args()
    import cv2
    import matplotlib
    matplotlib.use("Agg")
    import matplotlib.pyplot as plt
    import numpy as np
    from deployment.rc_plus2.board.field_server import overlap

    work = args.work
    halmstad = work / "runs/deployment_rgb_v1"
    midgard = work / "runs/midgard_detection_v1"
    summaries = json.loads((halmstad / "summary.json").read_text())
    image_rows = json.loads((midgard / "images.json").read_text())
    mid_summary = json.loads((midgard / "summary.json").read_text())
    assert len(summaries) == 32 and len(image_rows) == 160
    aggregates = []
    for variant in ["clean", "low_light", "motion_blur", "haze", "occlusion"]:
        source = [r for r in summaries if r["variant"] == variant and "DRONE" in r["sequence"]]
        paths = [halmstad / r["sequence"] / variant / "frames.jsonl" for r in source]
        rows = [json.loads(line) for path in paths for line in path.read_text().splitlines()]
        visible = [r for r in rows if r["target_visible"]]
        sot = [r for r in visible if not r["sot_initialized_now"]]
        aggregates.append(dict(variant=variant, frames=len(rows), visible=len(visible),
            raw_recall=sum(r["raw_tp"] for r in rows) / sum(r["raw_tp"] + r["raw_fn"] for r in rows),
            confirmed_recall=sum(r["confirmed_tp"] for r in rows)/len(visible),
            pipeline_iou50=sum(r["track_iou"] >= .5 for r in visible)/len(visible),
            pipeline_center_hit=sum(r["center_hit"] for r in visible)/len(visible),
            sot_iou50=sum(r["sot_iou"] >= .5 for r in sot)/len(sot),
            sot_iou25=sum(r["sot_iou"] >= .25 for r in sot)/len(sot)))
    diagnostics = []
    for scene in sorted({r["scene"] for r in image_rows}):
        rows = [r for r in image_rows if r["scene"] == scene and not r["excluded"]]
        for mode in ("full", "tiled"):
            hits, ious, area_ratios = [], [], []
            for row in rows:
                for gt in row["truths"]:
                    gx, gy, gw, gh = gt
                    predictions = row[mode]
                    hits.append(any(gx <= b[0]+b[2]/2 <= gx+gw and gy <= b[1]+b[3]/2 <= gy+gh
                                    for _, b, _ in predictions))
                    ious.append(max((overlap(gt, b) for _, b, _ in predictions), default=0))
                    area_ratios.append(gw*gh/(752*480))
            diagnostics.append(dict(scene=scene, mode=mode, targets=len(hits),
                center_covered_ratio=float(np.mean(hits)), iou25_recall=float(np.mean(np.array(ious) >= .25)),
                median_gt_area_fraction=float(np.median(area_ratios))))
    result = dict(halmstad=aggregates, midgard=mid_summary, midgard_diagnostics=diagnostics)
    (work / "aggregate_metrics.json").write_text(json.dumps(result, indent=2))

    fig, axes = plt.subplots(1, 2, figsize=(12, 4.4), layout="constrained")
    x = np.arange(5)
    for i, (key, name, color) in enumerate([
            ("raw_recall", "Full-frame detector recall", "#4178be"),
            ("pipeline_iou50", "Detection + identity + tracking", "#d88040"),
            ("sot_iou50", "LETrack: one GT init", "#38875c")]):
        values = [r[key]*100 for r in aggregates]
        bars = axes[0].bar(x + (i-1)*.25, values, width=.24, label=name, color=color)
        axes[0].bar_label(bars, fmt="%.1f", fontsize=7)
    axes[0].set_xticks(x, ["Original", "Low light", "Blur", "Haze", "Mask"])
    axes[0].set_ylabel("Percent at IoU >= 0.5")
    axes[0].set_title("Halmstad: 6 sequences, 1,859 original frames")
    axes[0].legend(fontsize=7)
    axes[0].set_ylim(0, 55)
    labels = ["Forest", "Glass building", "Warehouse transition", "Apartments"]
    rows = [r for r in mid_summary if r["mode"] == "full"]
    values = [r["recall"]*100 for r in rows]
    bars = axes[1].bar(labels, values, color="#4178be")
    axes[1].bar_label(bars, fmt="%.1f%%")
    axes[1].set_ylim(0, 15)
    axes[1].tick_params(axis="x", labelsize=8)
    axes[1].set_ylabel("Detector recall at IoU >= 0.5 (%)")
    axes[1].set_title("MIDGARD: 142 valid images / 164 targets")
    axes[1].text(.5, .72, "Automatic GT boxes can be oversized.\nStrict localization score, not recognition probability.",
                 transform=axes[1].transAxes, ha="center", fontsize=9)
    fig.savefig(work / "results.png", dpi=180)
    plt.close(fig)

    contact = []
    for prefix in ["countryside", "indoor-modern_glass", "indoor-modern_warehouse", "urban"]:
        files = [p for p in sorted(midgard.glob("*.jpg")) if p.name.startswith(prefix)]
        contact.append(np.hstack([cv2.resize(cv2.imread(str(p)), (376, 240)) for p in files]))
    cv2.imwrite(str(work / "midgard_samples.jpg"), np.vstack(contact))
    birds = [r for r in summaries if "BIRD" in r["sequence"]]
    n_frames = sum(r["frames"] for r in summaries)
    variant_names = dict(clean="原始录像", low_light="弱光 ×0.35", motion_blur="11像素水平模糊",
                         haze="薄雾：透射率0.45", occlusion="遮挡15帧后恢复")
    def pct(value):
        return f"{value*100:.2f}%"
    table = "\n".join(f"| {variant_names[r['variant']]} | {r['visible']} | {pct(r['raw_recall'])} | {pct(r['pipeline_iou50'])} | {pct(r['sot_iou50'])} | {pct(r['sot_iou25'])} |" for r in aggregates)
    mid_names = {"countryside-natural/south-narrow":"森林、草地、双机", "indoor-modern/glass-cube":"玻璃、钢结构建筑",
                 "indoor-modern/warehouse-transition":"仓库内外明暗切换", "urban/appartment-buildings":"住宅楼、车辆背景"}
    mid_table = "\n".join(f"| {mid_names[r['scene']]} | {r['evaluated_images']} / {r['excluded_images']} | {r['targets']} | {r['tp']} | {pct(r['recall'])} | {r['fp']} |"
                          for r in mid_summary if r["mode"] == "full")
    diagnostic_table = "\n".join(f"| {mid_names[r['scene']]} | {pct(r['iou25_recall'])} | {pct(r['center_covered_ratio'])} |"
                                 for r in diagnostics if r["mode"] == "full")
    per_seq = "\n".join(f"| {r['sequence']} | {r['frames']} | {pct(r['raw_recall'])} | {pct(r['end_to_end_iou50'])} | {pct(r['sot_iou50'])} |"
                         for r in summaries if r["variant"] == "clean" and "DRONE" in r["sequence"])
    report = f"""# 复杂环境开源数据与检测跟踪验证

日期：2026-12-07。已完成两套公开数据的离线验证。**当前部署模型在所选外部数据上未达到可靠定位和持续跟踪要求。** 这是固定模型、固定样本和明确评分口径下的结果，不是全部无人机环境的性能结论。

## 1. 数据集筛选与适配

| 数据集及官方入口 | 复杂环境与任务适配 | 本次状态 |
|---|---|---|
| [MIDGARD](https://mrs.fel.cvut.cz/midgard) | 真实空对空；森林、建筑、室内、明暗切换、双机；CSV含目标ID和距离估计 | 已下载四场景各40张，完成检测评分 |
| [Det-Fly](https://github.com/Jake-WU/Det-Fly) | 真实空对空，13,000余图像；城市、山地、田野、天空及多视角 | 已核验，建议下一批独立检测验证；数据入口为作者OneDrive/百度盘，未下载 |
| [Halmstad](https://github.com/DroneDetectionThesis/Drone-detection-dataset) | 可见光/红外无人机视频，含鸟、飞机等干扰；可测试真实运动和背景切换 | 已下载114段可见光无人机及2段鸟视频，选6+2段完成验证 |
| [Anti-UAV](https://github.com/ucas-vg/Anti-UAV) | RGB/红外及目标存在性标注，适合遮挡、消失、重捕获评估 | 已核验，未下载；现有RGB链路应先使用可见光 |
| [DUT Anti-UAV](https://github.com/wangdongdut/DUT-Anti-UAV) | 无人机检测与视频跟踪，复杂背景和小目标 | 项目已有，且已有检测权重使用该来源训练；不当作新增独立外测 |
| [SynDroneVision](https://zenodo.org/records/13360116) | UE5/Colosseum合成数据，背景、光照、机型变化，YOLO标注 | 已核验，未下载；测试图像包26.5GB、全量约900GB，适合后续选子集仿真 |
| [UAVTrack112](https://github.com/vision4robotics/SiamAPN/tree/master/UAVTrack112) / [VisDrone](https://github.com/VisDrone/VisDrone-Dataset) | 航拍目标跟踪、遮挡、相似目标；VisDrone检测类别主要为人员、车辆 | 作为人员/车辆分支扩展；不可直接替代空对空无人机类别评估 |

Halmstad仓库标为CC0；SynDroneVision为CC BY 4.0。其他数据保留官方入口和说明，仓库代码许可证与下载数据使用条款应分别查看。

## 2. 验证对象与边界

使用 `output/deployment/field_vision_models/` 的 **uav_field.onnx + letrack_cold.onnx + letrack_warm.onnx**，保持部署的one-to-one检测头与预处理，复用 `field_server.py` 中候选搜索、身份确认及恢复逻辑。没有重新训练或修改线上算法。

录像 → 实际ONNX检测 → 搜索确认 → 一次模拟点选 → LETrack与身份门限 → 逐帧预测及评分。模拟点选选择首个唯一已确认候选，**不用真值决定选谁**，可能误选，也不会在失跟后自动点选新目标。鸟视频不模拟点击，用于统计候选误报。

另用独立LETrack实例进行标准首帧真值框初始化实验；该实例不向检测、关联提供状态，初始化帧不计跟踪分。这样可区分检测获取问题和跟踪器自身表现。

硬件执行采用工作站CPU / ONNX Runtime 1.23.2。时间按录像时间推进、逐帧处理，未模拟运算积压或板端丢帧。UAV分支未运行辅助COCO静态物体抑制。**不是妙算3实时性测试，也不是含飞控动力学的跟飞闭环。**

## 3. Halmstad录像与可控扰动

已下载116段，共36,118帧。四段背景复杂序列047、033、078、036按照目标周边边缘密度选取，并人工核验树线/地面背景；017、100用于补充较简单背景对照。选样不依据算法得分。2段鸟负样本为001、010。选择规则属于本次工程筛查，不能当作完整数据集的官方成绩。

共32组、**{n_frames:,}帧**；其中6段无人机原始录像共1,859帧，每段运行原始、弱光、模糊、薄雾、遮挡五种工况。遮挡为中段连续15帧用灰色覆盖真值区域（30FPS下0.5秒），恢复后继续原视频，不提供真值重初始化。弱光、薄雾、模糊是图像扰动，不等价于真实天气或传感器物理模型。

严格成功条件：预测框与真值框IoU≥0.5。Halmstad沿用部署候选置信度0.18、显示0.25、获取0.32门限；检测召回率只统计全图候选。完整链路统计所有目标可见帧，包括尚未获取目标的帧。SOT为独立首帧给框实验。遮挡帧不计入可见目标定位分；分母已在表中列出。

| 工况 | 可见目标帧 | 全图检测召回@0.5 | 完整链路成功帧@0.5 | 独立LETrack@0.5 | 独立LETrack@0.25 |
|---|---:|---:|---:|---:|---:|
{table}

IoU≥0.25为辅助宽松指标，不可与≥0.5混用。原始录像中，独立LETrack宽松分明显高于严格分，说明部分帧仍在目标附近但框尺度或位置不准确，不能把所有严格失败都解释成完全没看见目标。完整链路预测中心落入真值框的帧比例为{pct(aggregates[0]['pipeline_center_hit'])}。扰动偶尔改善得分也不代表真实模糊或弱光有益，尚无多种子显著性验证。

| 原始序列 | 帧数 | 全图检测召回@0.5 | 完整链路@0.5 | 独立LETrack@0.5 |
|---|---:|---:|---:|---:|
{per_seq}

鸟负样本共{sum(r['frames'] for r in birds)}帧，已确认UAV候选出现在{sum(r['negative_frames_with_confirmed_uav'] for r in birds)}帧。它证明这两段中的误报情况，不能作为总体误报率估计。

## 4. MIDGARD真实复杂空对空

各场景按原始编号等间隔抽40张，合计160张。森林场景18张含无效或完全出画标注，为避免把未正确标注目标计为误报，整张排除。剩余142张、164个目标。

| 场景 | 计分图 / 排除图 | 目标数 | 检中数 | 全图召回@0.5 | 未匹配框数 |
|---|---:|---:|---:|---:|---:|
{mid_table}

补充穷举现有10个搜索ROI后，严格检中数仍为1/164，未匹配框由57增加到90。该实验每图运行全图加10个裁剪，是覆盖能力检查，**不同于部署逐帧轮换搜索策略**。本批抽样不连续，不做跟踪、重捕获和身份切换统计。

MIDGARD由UVDAR自动生成标注，官方说明框大小受定位精度影响，部分框超出画面。已裁剪到图像范围并保留原始CSV。样例可见部分真值框很宽大，因此此表只表示与其自动标注的一致性。附加中心覆盖和IoU≥0.25诊断见 `aggregate_metrics.json`；宽大框会让中心覆盖偏乐观，也不替代人工逐帧复核。

辅助全图诊断（置信度≥0.25）：中心覆盖表示真值框内存在至少一个预测中心，可能因框过大而高估；以下两列不能当作严格召回率。

| 场景 | IoU≥0.25目标覆盖 | 预测中心覆盖 |
|---|---:|---:|
{diagnostic_table}

## 5. 结论和下一轮顺序

1. 当前部署模型在这批跨来源数据上严格定位表现不足，现有证据不支持宣称复杂环境稳定跟飞。
2. 优先人工复核失败帧，区分漏检、鸟类/背景误检、目标机型域差异、框尺度不一致及身份门限拒绝。先保持当前验证集冻结，不能直接训练后再把同一批分数当独立外测。
3. 再接Det-Fly的城市、山地、俯视小目标；训练、验证、测试按原始拍摄序列隔离。若需增强，另建开发集并用未见过的序列复验。
4. 通过真实图像验证后，再把测得的漏检持续时间、恢复时间和实际板端延迟接入现有Gazebo闭环，最后独立验证跟随误差；录像像素框本身不能推出真实跟飞成功率。

## 6. 文件、证据与复现

本次数据和输出位于 `{work}`；项目内 `output/complex_validation_20261207` 是指向新盘的符号链接。现有数据、权重与部署文件保持原位。新盘当前只新增本次数据与输出，未做全工程搬迁。

- `raw/halmstad/download_manifest.json`、`raw/midgard/download_manifest.json`：来源、大小、SHA256。
- `raw/midgard/selection.json`：固定抽样索引。
- `runs/deployment_rgb_v1/metadata.json`：模型、代码哈希与范围；每工况有 `frames.jsonl`、`summary.json`、带框视频。
- `runs/midgard_detection_v1/images.json`：逐图全部预测、真值及排除原因。
- `aggregate_metrics.json`、`results.png`、`midgard_samples.jpg`：汇总指标、图、复杂场景样例。
- `annotation_checks.json`：116视频帧数严格对齐检查；双鸟标注被保留，重复预测的一对一匹配检查通过。

Halmstad的MCOS读取器按字节数识别框会混入文件名、丢掉双框；本次按数值矩阵类型和维度解析，保留每帧四类别空单元、MATLAB列序和全部框，再与实际视频帧数逐个断言。MATLAB框的x/y减1转换成零基坐标；联系图人工检查过位置。未使用MATLAB工具箱重新导出全部标注，此点仍是解析验证边界。

```bash
cd /home/stafff/my_work/UDTA
python3 scripts/download_halmstad_validation.py
python3 scripts/download_midgard_validation.py
bash scripts/run_env.sh scripts/validate_complex_uav.py --run-name deployment_rgb_repeat \\
  --sequences V_DRONE_047 V_DRONE_033 V_DRONE_078 V_DRONE_036 V_DRONE_017 V_DRONE_100 V_BIRD_001 V_BIRD_010 --video
bash scripts/run_env.sh scripts/validate_midgard_detection.py --run-name midgard_detection_repeat
```

推理运行名必须新建，脚本拒绝覆盖。依赖放在新盘 `vendor/`：`mcos_decoder-0.1.0` wheel及解包的 `onnxruntime-1.23.2`；未修改原虚拟环境。新机器需先把这两个包放入相同布局（或修改 `configure_vendor`）。故障先查 `runs/*.log`，再查标注帧数断言和输入/模型哈希。移除本次工程扩展只需移除新增脚本、本文及输出符号链接；新盘成果可独立保留。
"""
    (ROOT / "docs/complex_dataset_validation.md").write_text(report)
    (work / "验证报告.md").write_text(report)
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
