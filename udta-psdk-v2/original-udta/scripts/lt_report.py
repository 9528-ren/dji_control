"""Build Chinese benchmark notes from the saved paired scores."""
from pathlib import Path
import json
out=Path('output/yolo_lt_compare')
s=json.loads((out/'summary.json').read_text())
def metric(m):
    return f"{m['hits']}/{m['positive']}（{100*m['hits']/m['positive']:.1f}%）"
def table(keys,names):
    lines=['|录像|现有方案|YOLO_LT · GDUT|YOLO_LT · GLAD|','|---|---:|---:|---:|']
    for n in names:
        label={'wide':'项目广角，每 5 帧','zoom':'项目 3×，每 5 帧','native':'同一广角，原帧率'}.get(n,n)
        lines.append('|'+label+'|'+'|'.join(metric(s[n][k]) for k in keys)+'|')
    return '\n'.join(lines)
clips=['wide','zoom','Clip_24','Clip_44']
text=f"""# UDTA 和 YOLO_LT 同帧回放　2026-12-15

建议继续使用现有 R3 + LETrack + Tracking 作为这批项目视频的基线。原帧率广角复测也支持这一选择。项目主检测权重曾接触同源开发帧，两段公开难例的结果需单独看。这组实验不能证明跨架次表现、身份一致性或实机跟飞能力。

[逐帧对照，含局部放大](review.html)　·　[完整统计](summary.json)　·　[文件指纹](sha256.txt)

## 给定相同首框后，跟踪输出有多少命中

{table(['ours','seed','glad_seed'],['wide','native','zoom','Clip_24','Clip_44'])}

以首次人工标注四角取整作为两边相同的起始框。初始化帧不计分，其余帧正常运行，允许程序自行重搜，未再次点选。只看有目标标注的时刻，IoU ≥ 0.5 算命中，无输出也记漏。原帧率的 406 帧回放与 82 帧版本在共同帧逐像素一致，同一批标注只做敏感性检查，不合并计数。

|3× 片段|重入后定位命中 ↑|无目标时仍有输出 ↓|有目标但输出位置不准 ↓|
|---|---:|---:|---:|
"""
for label,k in [('现有方案','ours'),('YOLO_LT · GDUT','seed'),('YOLO_LT · GLAD','glad_seed')]:
    m=s['zoom'][k]
    text+=f"|{label}|{m['reentry']}/8|{m['empty_fp']}/22|{m['wrong']}/39|\n"
text+=f"""
现有方案重入时统计内部跟踪结果，不能据此确认同一架飞机或自动恢复跟随。3× 标注为人工估框。第 1050 至 1260 帧为重入段。空画面只按明确标为空的参考时刻统计。

## 不给首框，逐张独立检测

{table(['verified','detect','glad_detect'],clips)}

每个系统只取首个自动输出。现有方案运行 R3 搜索与复核，未计入未确认的候选。YOLO_LT 取自带检测头阈值后的最高分框。单帧检测没有时序历史，包含首帧。广角 R3 的首候选命中 {s['wide']['raw']['hits']}/28，复核后为 {s['wide']['verified']['hits']}/28。二者对应不同的人机流程。

## YOLO_LT 自主搜索并跟踪

按上游主程序把第一张作为前帧，从下一张开始搜索。现有方案依赖首次点选，故这一项只报告 YOLO_LT。

|录像|GDUT|GLAD|
|---|---:|---:|
"""
for n in clips:text+=f"|{n}|{metric(s[n]['auto'])}|{metric(s[n]['glad_auto'])}|\n"
text+="""
## 实验边界与复现

- 素材为 12 月 8 日 DJI 0007 广角第 839–1244 帧、12 月 11 日 camera-001.h264 变焦第 0–1830 帧，以及 NPS-Drones 验证片段 Clip 24 第 595–765 帧、Clip 44 第 520–585 帧。主测试每 5 帧取一帧，使用相同的 1280×960 工作图像。广角上下各 120 像素黑边。未标注时刻不算背景。
- 现有方案沿用 0247 清单、方案 A 回放接口和导出的 LETrack。YOLO_LT 使用 [上游 05d961e](https://github.com/Eaglewzw/YOLO_LT/tree/05d961e41d68397fdbb3c17b5f1036d98177cd7e) 的 C++ 状态机、LightTrack、运动检测和分类器。评测适配只替换图像读写、记录框并增加首框和单独检测模式，保留原阈值。GDUT 使用仓库的 GDUT_UAV.onnx。GLAD 使用 Python 主程序默认的 yolov5s_GLAD.pt，按上游网络导出固定尺寸 ONNX，沿用同一 C++ 流程。未复跑 Python TensorRT 整套流程或作者原始数据集。
- 工作站 CPU、ONNX Runtime 1.23.2。系统 C++ OpenCV 4.5.4，直接用 g++ 编译。多个任务并行，耗时受资源争用影响，不按 FPS 排名。没有训练或更新现有权重，没有连接飞行器。
- 从 UDTA 根目录执行 `bash scripts/lt_reproduce.sh` 可重建输入并重新评测，覆盖本次输出。依赖本机 /media/stafff/data2 素材、项目 .venv 和 tmp/ltbench/ort.tgz。独立查分可执行 `python3 scripts/lt_score.py score`。框坐标为左上和右下，空值代表未输出或该模式未测试。字段 seed / auto / detect 分别为同首框、自动搜索和单帧检测，glad_ 表示换用 GLAD。ours / verified / raw 分别为现有跟踪、自动复核、首候选。
"""
(out/'report.md').write_text(text)
