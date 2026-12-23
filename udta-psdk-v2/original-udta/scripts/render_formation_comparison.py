"""Render an intuitive, third-person comparison of the three tracker closed loops.

The animation replays recorded model outputs. It does not change, smooth, or
exaggerate the simulated positions or metrics. Three selected trials expose the
trade-offs that are difficult to see in the original onboard-camera videos.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import subprocess
from collections import defaultdict
from pathlib import Path

import cv2
import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[1]
RESULTS = ROOT / "results"
MODELS = ["LETrack", "SGLATrack", "AVTrack"]
WIDTH, HEIGHT, FPS = 1920, 1080, 10
FONT_PATH = Path("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc")

SCENES = [
    {
        "scenario": "turn",
        "seed": 0,
        "title": "常规转弯跟随",
        "subtitle": "比较正常条件下的跟踪精度、编队稳定性和推理速度",
    },
    {
        "scenario": "occlusion",
        "seed": 2,
        "title": "领航机短时遮挡",
        "subtitle": "第 5.0–6.5 秒相机中看不到领航机，比较失跟与恢复能力",
    },
    {
        "scenario": "distractor",
        "seed": 2,
        "title": "相似无人机干扰",
        "subtitle": "相机中加入相似目标，比较误跟风险与融合控制稳定性",
    },
]

COLORS = {
    "background": (240, 243, 247),
    "card": (255, 255, 255),
    "ink": (29, 39, 55),
    "muted": (99, 112, 130),
    "grid": (220, 226, 234),
    "leader": (245, 166, 35),
    "desired": (80, 91, 109),
    "follower": [(51, 111, 235), (14, 159, 110), (139, 92, 246)],
    "good": (22, 163, 74),
    "warn": (226, 139, 20),
    "bad": (220, 53, 69),
    "navy": (25, 48, 80),
}


def font(size: int) -> ImageFont.FreeTypeFont:
    if not FONT_PATH.exists():
        raise FileNotFoundError(f"Chinese font missing: {FONT_PATH}")
    return ImageFont.truetype(str(FONT_PATH), size)


FONTS = {size: font(size) for size in [18, 20, 22, 24, 26, 30, 34, 38, 44, 54]}


def load_trial(model: str, scenario: str, seed: int):
    trial = RESULTS / f"{model}_{scenario}_n3_s{seed}"
    if not trial.exists():
        raise FileNotFoundError(f"Missing trial: {trial}")
    with (trial / "frames.csv").open(newline="") as handle:
        raw = list(csv.DictReader(handle))
    frames = defaultdict(list)
    for row in raw:
        parsed = {}
        for key, value in row.items():
            if key in {"follower", "visible", "accepted", "target_switch", "detector_called", "reacquired"}:
                parsed[key] = int(value)
            elif key in {"state", "chosen_source"}:
                parsed[key] = value
            elif value == "":
                parsed[key] = None
            else:
                parsed[key] = float(value)
        frames[round(parsed["t"], 4)].append(parsed)
    ordered = []
    for t in sorted(frames):
        ordered.append(sorted(frames[t], key=lambda item: item["follower"]))
    summary = json.loads((trial / "summary.json").read_text())
    return ordered, summary


def load_aggregate():
    data = json.loads((RESULTS / "aggregate.json").read_text())
    return {row["model"]: row for row in data if row["followers"] == 3 and row["model"] in MODELS}


def rounded_rectangle(draw, box, radius=14, fill=None, outline=None, width=1):
    draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def text_center(draw, xy, text, face, fill):
    box = draw.textbbox((0, 0), text, font=face)
    draw.text((xy[0] - (box[2] - box[0]) / 2, xy[1] - (box[3] - box[1]) / 2),
              text, font=face, fill=fill)


def draw_drone(draw, center, color, label, leader=False):
    x, y = center
    if leader:
        draw.polygon([(x + 17, y), (x - 12, y - 12), (x - 7, y), (x - 12, y + 12)], fill=color)
        draw.ellipse((x - 5, y - 5, x + 5, y + 5), fill=COLORS["ink"])
    else:
        draw.line((x - 12, y - 9, x + 12, y + 9), fill=color, width=4)
        draw.line((x - 12, y + 9, x + 12, y - 9), fill=color, width=4)
        for dx, dy in [(-12, -9), (12, 9), (-12, 9), (12, -9)]:
            draw.ellipse((x + dx - 4, y + dy - 4, x + dx + 4, y + dy + 4), fill=color)
        draw.ellipse((x - 7, y - 7, x + 7, y + 7), fill=COLORS["ink"])
    text_center(draw, (x, y - 25), label, FONTS[18], COLORS["ink"])


def cumulative_metrics(frames, index):
    rows = [row for frame in frames[:index + 1] for row in frame if row["t"] >= 2.0]
    if not rows:
        return None
    errors = np.array([row["error_m"] for row in rows])
    visible_iou = [row["iou"] for row in rows if row["visible"]]
    latency = np.array([row["latency_ms"] for row in rows])
    return {
        "rmse": float(np.sqrt(np.mean(errors ** 2))),
        "iou": float(np.mean(visible_iou)) if visible_iou else 0.0,
        "within": float(np.mean(errors <= 3.0)),
        "clearance": float(min(row["clearance_m"] for row in rows)),
        "latency": float(np.percentile(latency, 95)),
        "detections": int(sum(row.get("detector_called", 0) for row in rows)),
        "reacquisitions": int(sum(row.get("reacquired", 0) for row in rows)),
        "switches": int(sum(row.get("target_switch", 0) for row in rows)),
    }


def trial_status(summary):
    return "最终通过" if summary["follow_success"] else "最终未通过"


def status_color(summary):
    return COLORS["good"] if summary["follow_success"] else COLORS["bad"]


def draw_header(draw, scene, t):
    draw.rectangle((0, 0, WIDTH, 104), fill=COLORS["navy"])
    draw.text((24, 14), f"一架领航机 + 三架跟随机｜{scene['title']}", font=FONTS[38], fill=(255, 255, 255))
    draw.text((25, 62), scene["subtitle"], font=FONTS[20], fill=(207, 220, 238))
    draw.text((1712, 24), f"t = {t:04.1f} s", font=FONTS[30], fill=(255, 255, 255))


def map_point(plot, rel_x, rel_y):
    left, top, right, bottom = plot
    px = left + (rel_x + 30.0) / 35.0 * (right - left)
    py = top + (15.0 - rel_y) / 30.0 * (bottom - top)
    return px, py


def draw_panel(draw, box, model, frames, summary, index, history, scene):
    left, top, right, bottom = box
    rounded_rectangle(draw, box, fill=COLORS["card"], outline=(212, 219, 228), width=2)
    draw.text((left + 20, top + 12), model, font=FONTS[34], fill=COLORS["ink"])
    badge = (right - 150, top + 14, right - 18, top + 54)
    rounded_rectangle(draw, badge, radius=12, fill=status_color(summary))
    text_center(draw, ((badge[0] + badge[2]) / 2, (badge[1] + badge[3]) / 2 - 1),
                trial_status(summary), FONTS[20], (255, 255, 255))

    plot = (left + 20, top + 70, right - 20, top + 575)
    draw.rectangle(plot, fill=(247, 249, 252), outline=(218, 224, 232), width=1)
    for x in range(-30, 6, 5):
        p1 = map_point(plot, x, -15)
        p2 = map_point(plot, x, 15)
        draw.line((*p1, *p2), fill=COLORS["grid"], width=1)
    for y in range(-15, 16, 5):
        p1 = map_point(plot, -30, y)
        p2 = map_point(plot, 5, y)
        draw.line((*p1, *p2), fill=COLORS["grid"], width=1)
    draw.text((plot[0] + 10, plot[1] + 8), "领航机坐标系（米）", font=FONTS[18], fill=COLORS["muted"])
    arrow_y = plot[1] + 35
    draw.line((plot[2] - 145, arrow_y, plot[2] - 35, arrow_y), fill=COLORS["muted"], width=3)
    draw.polygon([(plot[2] - 35, arrow_y), (plot[2] - 49, arrow_y - 7), (plot[2] - 49, arrow_y + 7)], fill=COLORS["muted"])
    draw.text((plot[2] - 148, arrow_y + 8), "飞行方向", font=FONTS[18], fill=COLORS["muted"])

    current = frames[index]
    leader_x, leader_y = current[0]["leader_x"], current[0]["leader_y"]
    desired = [(-20.0, -8.0), (-20.0, 0.0), (-20.0, 8.0)]
    for j, (dx, dy) in enumerate(desired):
        x, y = map_point(plot, dx, dy)
        draw.ellipse((x - 13, y - 13, x + 13, y + 13), outline=COLORS["desired"], width=3)
        draw.ellipse((x - 4, y - 4, x + 4, y + 4), fill=COLORS["desired"])
        draw.text((x + 15, y - 12), f"目标{j + 1}", font=FONTS[18], fill=COLORS["muted"])

    for j, row in enumerate(current):
        rel = (row["x"] - leader_x, row["y"] - leader_y)
        history[j].append(rel)
        history[j] = history[j][-35:]
        points = [map_point(plot, hx, hy) for hx, hy in history[j]]
        if len(points) > 1:
            draw.line(points, fill=COLORS["follower"][j], width=3)
        actual = map_point(plot, *rel)
        target = map_point(plot, *desired[j])
        line_color = COLORS["bad"] if row["error_m"] > 3 else (175, 184, 197)
        draw.line((*actual, *target), fill=line_color, width=3)
        vision_color = COLORS["good"] if row["visible"] and row["iou"] >= .5 else (
            COLORS["warn"] if row["visible"] and row["iou"] >= .3 else COLORS["bad"])
        draw.ellipse((actual[0] - 20, actual[1] - 20, actual[0] + 20, actual[1] + 20),
                     outline=vision_color, width=4)
        draw_drone(draw, actual, COLORS["follower"][j], str(j + 1))

    if "state" in current[0]:
        labels = []
        for j, row in enumerate(current):
            labels.append(f"{j+1}:{row['state']}")
        draw.text((plot[0] + 10, plot[3] - 33), "  ".join(labels), font=FONTS[18], fill=COLORS["navy"])

    leader = map_point(plot, 0.0, 0.0)
    draw_drone(draw, leader, COLORS["leader"], "领航", leader=True)

    t = current[0]["t"]
    if scene["scenario"] == "occlusion" and 5 <= t < 6.5:
        event = (plot[0] + 115, plot[1] + 62, plot[2] - 115, plot[1] + 108)
        rounded_rectangle(draw, event, radius=12, fill=COLORS["bad"])
        text_center(draw, ((event[0] + event[2]) / 2, (event[1] + event[3]) / 2 - 1),
                    "相机中领航机被遮挡", FONTS[22], (255, 255, 255))
    elif scene["scenario"] == "distractor":
        event = (plot[0] + 125, plot[1] + 62, plot[2] - 125, plot[1] + 108)
        rounded_rectangle(draw, event, radius=12, fill=COLORS["warn"])
        text_center(draw, ((event[0] + event[2]) / 2, (event[1] + event[3]) / 2 - 1),
                    "相机中存在相似干扰机", FONTS[22], (255, 255, 255))

    metrics = cumulative_metrics(frames, index)
    metric_top = top + 596
    draw.text((left + 22, metric_top), "实时累计指标（前 2 秒不计入）", font=FONTS[20], fill=COLORS["muted"])
    if metrics is None:
        draw.text((left + 22, metric_top + 44), "系统预热中……", font=FONTS[26], fill=COLORS["ink"])
    else:
        values = [
            ("编队 RMSE", f"{metrics['rmse']:.2f} m"),
            ("可见帧 IoU", f"{metrics['iou']:.3f}"),
            ("P95 推理", f"{metrics['latency']:.2f} ms"),
            ("误差≤3m", f"{metrics['within'] * 100:.1f}%  (要求≥95%)"),
            ("最小间距", f"{metrics['clearance']:.2f} m  (要求≥4m)"),
        ]
        if "state" in current[0]:
            values[2] = ("检测/重捕获/切换", f"{metrics['detections']} / {metrics['reacquisitions']} / {metrics['switches']}")
        for k, (label, value) in enumerate(values):
            y = metric_top + 38 + k * 48
            draw.text((left + 22, y), label, font=FONTS[20], fill=COLORS["muted"])
            value_color = COLORS["ink"]
            if label == "误差≤3m" and metrics["within"] < .95:
                value_color = COLORS["bad"]
            if label == "最小间距" and metrics["clearance"] < 4:
                value_color = COLORS["bad"]
            draw.text((left + 210, y - 3), value, font=FONTS[24], fill=value_color)


def intro_frame(scene, seconds_left):
    image = Image.new("RGB", (WIDTH, HEIGHT), COLORS["background"])
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, WIDTH, HEIGHT), fill=COLORS["navy"])
    text_center(draw, (WIDTH / 2, 245), scene["title"], FONTS[54], (255, 255, 255))
    text_center(draw, (WIDTH / 2, 330), scene["subtitle"], FONTS[30], (211, 223, 239))
    text_center(draw, (WIDTH / 2, 455), "同一检测器、同一身份关联器、同一工况；仅替换SOT跟踪核心", FONTS[26], (255, 255, 255))
    legend = [
        (COLORS["leader"], "领航机"),
        (COLORS["follower"][0], "跟随机实际位置"),
        (COLORS["desired"], "预定编队位置"),
        (COLORS["good"], "视觉跟踪正常"),
        (COLORS["bad"], "视觉不可用或误差超限"),
    ]
    start_x = 295
    for k, (color, label) in enumerate(legend):
        x = start_x + (k % 3) * 460
        y = 575 + (k // 3) * 80
        draw.ellipse((x, y, x + 24, y + 24), fill=color)
        draw.text((x + 38, y - 6), label, font=FONTS[24], fill=(230, 237, 247))
    text_center(draw, (WIDTH / 2, 855), f"即将开始 · seed={scene['seed']} · {seconds_left:.1f}s", FONTS[24], (180, 199, 225))
    return np.asarray(image)[:, :, ::-1]


def final_frame(aggregate, selected):
    image = Image.new("RGB", (WIDTH, HEIGHT), COLORS["background"])
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, WIDTH, 112), fill=COLORS["navy"])
    trial_count = sum(row["trials"] for row in aggregate.values())
    draw.text((35, 23), f"三种算法对比结论｜三跟随机共 {trial_count} 次试验", font=FONTS[44], fill=(255, 255, 255))
    columns = [35, 330, 500, 690, 880, 1070, 1270]
    widths = [285, 160, 180, 180, 180, 190, 610]
    headers = ["算法", "成功", "平均RMSE", "平均IoU", "平均P95", "最长不可用", "可见优缺点"]
    y0, row_h = 155, 130
    for x, w, label in zip(columns, widths, headers):
        draw.rectangle((x, y0, x + w, y0 + 62), fill=(220, 229, 240))
        draw.text((x + 12, y0 + 13), label, font=FONTS[22], fill=COLORS["ink"])
    notes = {}
    for model in MODELS:
        chosen = [selected[(model, scene["scenario"], scene["seed"])] for scene in SCENES]
        reacq = sum(x.get("reacquisitions", 0) for x in chosen)
        switches = sum(x.get("identity_switch_frames", 0) for x in chosen)
        verdict = {
            "LETrack": "短板：本轮耗时最高，且相似目标误跟最多",
            "SGLATrack": "优势：平均IoU最高、P95最低、误跟最少",
            "AVTrack": "优势：编队RMSE最低；短板：误跟多于SGLATrack",
        }[model]
        notes[model] = f"三段展示：重捕获 {reacq} 次，误跟帧 {switches} 帧\n{verdict}"
    for i, model in enumerate(MODELS):
        row = aggregate[model]
        y = y0 + 62 + i * row_h
        fill = (255, 255, 255) if i % 2 == 0 else (248, 250, 253)
        for x, w in zip(columns, widths):
            draw.rectangle((x, y, x + w, y + row_h), fill=fill, outline=(222, 227, 234), width=1)
        vals = [
            model,
            f"{row['successes']}/{row['trials']}",
            f"{row['rmse_mean_m']:.3f} m",
            f"{row['visible_iou_mean']:.3f}",
            f"{row['p95_latency_mean_ms']:.2f} ms",
            f"{row['worst_unavailable_s']:.1f} s",
        ]
        for x, value in zip(columns[:6], vals):
            draw.text((x + 12, y + 38), value, font=FONTS[24], fill=COLORS["ink"])
        note_x = columns[6] + 12
        for j, line in enumerate(notes[model].split("\n")):
            draw.text((note_x, y + 20 + j * 42), line, font=FONTS[20], fill=COLORS["ink"])

    draw.text((35, 655), "视频中三个代表性试验", font=FONTS[30], fill=COLORS["ink"])
    selected_headers = ["算法", "常规转弯 seed=0", "遮挡 seed=2", "相似目标 seed=2"]
    sx = [35, 330, 680, 1030]
    sw = [285, 340, 340, 340]
    for x, w, label in zip(sx, sw, selected_headers):
        draw.rectangle((x, 705, x + w, 760), fill=(220, 229, 240))
        draw.text((x + 12, 716), label, font=FONTS[22], fill=COLORS["ink"])
    for i, model in enumerate(MODELS):
        y = 760 + i * 72
        for x, w in zip(sx, sw):
            draw.rectangle((x, y, x + w, y + 72), fill=(255, 255, 255), outline=(222, 227, 234), width=1)
        draw.text((sx[0] + 12, y + 19), model, font=FONTS[24], fill=COLORS["ink"])
        for k, scene in enumerate(SCENES):
            summary = selected[(model, scene["scenario"], scene["seed"])]
            color = status_color(summary)
            label = f"{trial_status(summary)}  RMSE {summary['formation_rmse_m']:.2f}m"
            draw.text((sx[k + 1] + 12, y + 19), label, font=FONTS[22], fill=color)
    draw.text((35, 1000), "注：检测为DUT实测标定统计重放，SOT逐帧真实推理；几何闭环不代表大疆实机性能。",
              font=FONTS[20], fill=COLORS["muted"])
    return np.asarray(image)[:, :, ::-1]


def render(output: Path):
    trials = {}
    selected = {}
    for scene in SCENES:
        for model in MODELS:
            frames, summary = load_trial(model, scene["scenario"], scene["seed"])
            trials[(model, scene["scenario"], scene["seed"])] = frames
            selected[(model, scene["scenario"], scene["seed"])] = summary

    output.parent.mkdir(parents=True, exist_ok=True)
    temp = output.with_name(output.stem + ".mp4v.mp4")
    writer = cv2.VideoWriter(str(temp), cv2.VideoWriter_fourcc(*"mp4v"), FPS, (WIDTH, HEIGHT))
    if not writer.isOpened():
        raise RuntimeError("Unable to create comparison video")
    for scene in SCENES:
        for tick in range(20):
            writer.write(intro_frame(scene, (20 - tick) / FPS))
        histories = {model: [[], [], []] for model in MODELS}
        frame_sets = [trials[(model, scene["scenario"], scene["seed"])] for model in MODELS]
        count = min(len(frames) for frames in frame_sets)
        for index in range(count):
            image = Image.new("RGB", (WIDTH, HEIGHT), COLORS["background"])
            draw = ImageDraw.Draw(image)
            draw_header(draw, scene, frame_sets[0][index][0]["t"])
            for j, model in enumerate(MODELS):
                x = 15 + j * 635
                summary = selected[(model, scene["scenario"], scene["seed"])]
                draw_panel(draw, (x, 120, x + 620, 1060), model, frame_sets[j], summary,
                           index, histories[model], scene)
            writer.write(np.asarray(image)[:, :, ::-1])
    aggregate = load_aggregate()
    end = final_frame(aggregate, selected)
    for _ in range(100):
        writer.write(end)
    writer.release()

    ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
    subprocess.run([
        ffmpeg, "-y", "-v", "error", "-i", str(temp), "-c:v", "libx264",
        "-crf", "20", "-pix_fmt", "yuv420p", "-movflags", "+faststart", str(output)
    ], check=True)
    temp.unlink()
    cap = cv2.VideoCapture(str(output))
    total = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    fps = cap.get(cv2.CAP_PROP_FPS)
    ok_first, _ = cap.read()
    cap.set(cv2.CAP_PROP_POS_FRAMES, max(0, total - 1))
    ok_last, _ = cap.read()
    cap.release()
    if not ok_first or not ok_last or total == 0 or fps <= 0:
        raise RuntimeError("Encoded video validation failed")
    print(json.dumps({"output": str(output), "frames": total, "fps": fps,
                      "seconds": total / fps}, ensure_ascii=False))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path,
                        default=ROOT / "output/videos/three_algorithms_formation_comparison.mp4")
    parser.add_argument("--results-dir", type=Path, default=RESULTS)
    args = parser.parse_args()
    RESULTS = args.results_dir.resolve()
    render(args.output.resolve())
