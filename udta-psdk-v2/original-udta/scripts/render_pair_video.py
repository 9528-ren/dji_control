"""Render three synchronized maneuver comparisons from the saved 3D logs."""
from functools import lru_cache

import imageio_ffmpeg
from PIL import Image, ImageDraw, ImageFont

from pair_motion import PHASES, SCENES, phase
from pair_view import scene_geometry
from simulation_app import MODELS, RESULTS, ROOT, STATES, load_trial

WIDTH, HEIGHT = 1440, 810
FONT = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
INK, MUTED = "#152a42", "#4b6077"


@lru_cache
def font(size):
    return ImageFont.truetype(FONT, size)


def render_frame(title, scenario, trials, times, index):
    t = times[index]
    frame = Image.new("RGB", (WIDTH, HEIGHT), "#eaf0f5")
    draw = ImageDraw.Draw(frame)
    draw.rectangle((0, 0, WIDTH, 115), fill="#132b43")
    draw.text((32, 15), f"一领航 · 一跟随   /   {title}", font=font(37), fill="white")
    draw.text((35, 75), f"{phase(scenario, t)}  ·  仿真时间 {t:04.1f} 秒", font=font(22), fill="#bfdae9")
    draw.text((1405, 38), "三算法同步对比", anchor="ra", font=font(25), fill="white")
    for column, (model, (rows, summary)) in enumerate(zip(MODELS, trials)):
        x = 24 + 468 * column
        draw.rounded_rectangle((x, 134, x+456, 697), 14, fill="white")
        draw.text((x+17, 145), model, font=font(27), fill=INK)
        row = rows[t][0]
        draw.text((x+439, 153), STATES[row["state"]], anchor="ra", font=font(18), fill="#086d69")
        view = Image.new("RGB", (426, 350), "#f1f6fa")
        scene = ImageDraw.Draw(view)
        segments, points = scene_geometry([rows[stamp][0] for stamp in times[max(0, index-45):index+1]],
                                            *view.size)
        for start, end, color, stroke in segments:
            scene.line([start, end], fill=color, width=stroke)
        for (px, py), color, label in points:
            if label:
                for sign in (-1, 1):
                    scene.line((px-12, py-6*sign, px+12, py+6*sign), fill=color, width=3)
                    for side in (-1, 1):
                        dx, dy = 12*side, 6*sign*side
                        scene.ellipse((px+dx-4, py+dy-3, px+dx+4, py+dy+3), fill=color)
                scene.ellipse((px-5, py-4, px+5, py+4), fill=color, outline=INK)
                scene.text((px, py+(-20 if label == "领航" else 21)), label, anchor="mm", font=font(16), fill=INK)
            else:
                scene.ellipse((px-3, py-3, px+3, py+3), fill=color)
        frame.paste(view, (x+15, 193))
        for y, key, alt, label, color in ((550, "leader_speed_mps", "leader_z", "领航", "#a45802"),
                                          (580, "follower_speed_mps", "z", "跟随", "#1e50ac")):
            draw.text((x+17, y), f"{label}  {row[key]:4.1f} m/s    高度 {row[alt]:4.1f} m", font=font(20), fill=color)
        iou = f'{row["iou"]:.2f}' if row["visible"] else "—"
        draw.text((x+17, 616), f'位置误差 {row["error_m"]:.2f} m    跟踪 IoU {iou}', font=font(19), fill=INK)
        draw.text((x+17, 652), f'整段 RMSE {summary["formation_rmse_m"]:.2f} m    P95 {summary["latency_p95_ms"]:.2f} ms',
                  font=font(17), fill=MUTED)
    for start, label in PHASES[scenario]:
        pos = int(30 + start/16 * 1380)
        draw.text((pos, 706), label, font=font(17), fill=INK)
    draw.rectangle((30, 736, 1410, 742), fill="#c1d3e0")
    draw.rectangle((30, 736, int(30 + t/16*1380), 742), fill="#2563eb")
    draw.text((30, 763), "地面网格 10 m / 格   ·   灰点为期望跟随位置   ·   检测统计重放 / 跟踪逐帧推理 / 点质量仿真",
              font=font(19), fill=MUTED)
    return frame


def main():
    target = ROOT / "output/videos/single_follower_3d.mp4"
    writer = imageio_ffmpeg.write_frames(str(target), (WIDTH, HEIGHT), fps=10, codec="libx264", quality=7,
                                         macro_block_size=2, output_params=["-movflags", "+faststart"])
    writer.send(None)
    try:
        for title, (scenario, seed) in SCENES.items():
            trials = [load_trial(RESULTS / "pair" / f"{model}_{scenario}_n1_s{seed}") for model in MODELS]
            times = list(trials[0][0])
            for index in range(len(times)):
                writer.send(render_frame(title, scenario, trials, times, index).tobytes())
    finally:
        writer.close()
    print(target)


if __name__ == "__main__":
    main()
