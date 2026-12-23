"""Loop annotated indoor benchmark clips in a local desktop window."""
import tkinter as tk
from pathlib import Path
from tkinter import ttk

import cv2
from PIL import Image, ImageTk

from .prepare import read_cases

RESULTS = Path(__file__).resolve().parents[1] / "output/indoor_benchmark"


def main():
    cases = read_cases()["cases"]
    targets = {"无人机": "drone", "地面小车": "cart", "假人": "mannequin"}
    root = tk.Tk()
    root.title("室内感知仿真 · 结果回放")
    controls = ttk.Frame(root, padding=8)
    controls.pack(fill="x")

    def selector(title, values, initial):
        ttk.Label(controls, text=title).pack(side="left")
        combo = ttk.Combobox(controls, values=values, state="readonly", width=18)
        combo.set(initial)
        combo.pack(side="left", padx=(2, 10))
        return combo

    target = selector("目标", list(targets), "无人机")
    scene = selector("场景", [], cases["occlusion"]["title"])
    tracker = selector("结果", ["室内感知交付版", "Gazebo 复测", "Gazebo 避障跟踪闭环", "AVTrack", "LETrack", "SGLATrack"], "室内感知交付版")
    picture = ttk.Label(root, anchor="center")
    picture.pack(fill="both", expand=True)
    status = ttk.Label(root, padding=6)
    status.pack()
    stream = None
    timer = None

    def stop():
        nonlocal stream, timer
        if timer is not None:
            root.after_cancel(timer)
            timer = None
        if stream is not None:
            stream.release()
            stream = None

    def start(event=None):
        nonlocal stream, timer
        stop()
        target_id = targets[target.get()]
        clips = {spec["title"]: RESULTS / tracker.get() / f"{target_id}_{name}" / "preview.mp4"
                 for name, spec in cases.items()}
        if tracker.get()=="室内感知交付版":
            base=RESULTS.parent/"indoor_release"
            clips={spec["title"]:base/"delivery_matrix"/f"{target_id}_{name}"/"preview.mp4"
                   for name,spec in cases.items()}
            for p in sorted((base/"delivery_rooms").glob(f"{target_id}_room*/preview.mp4")):
                clips["新布局 "+p.parent.name.split("_room")[-1]]=p
            for case_name,title in (("near_obstacles","低机位近障"),("glass_empty","透明板空场")):
                clips[title]=base/"delivery_challenge"/f"{target_id}_{case_name}"/"preview.mp4"
        if tracker.get() == "Gazebo 复测":
            base = RESULTS.parent / "indoor_release" / "gazebo_harmonic"
            titles = {"occlusion": "柱体遮挡", "low_light": "低照", "smear": "拖影",
                      "near": "低机位近障", "empty": "空场"}
            clips = {title: base / f"{target_id}_{name}" / "preview.mp4"
                     for name, title in titles.items()}
        if tracker.get() == "Gazebo 避障跟踪闭环":
            base = RESULTS.parent / "gazebo_closed"
            titles = {"normal": "正常照明", "dim": "低照", "turn": "目标转弯",
                      "box": "箱体阻挡", "rail": "横栏阻挡"}
            clips = {f"{run.name} · {title}": run / f"{target_id}_{name}" / "closed_loop.mp4"
                     for run in sorted(base.iterdir(), reverse=True) if run.is_dir()
                     for name, title in titles.items()} if base.is_dir() else {}
        clips = {label: path for label, path in clips.items() if path.is_file()}
        scene.configure(values=list(clips))
        if scene.get() not in clips:
            scene.set(next(iter(clips), ""))
        picture.configure(image="")
        if not clips:
            status.configure(text="这个目标和算法还没有可播放的结果")
            return
        stream = cv2.VideoCapture(str(clips[scene.get()]))
        delay = round(1000 / max(1, stream.get(cv2.CAP_PROP_FPS)))
        status.configure(text=("闭环回放   ·   左侧机载相机，右侧俯视轨迹与障碍"
                               if tracker.get() == "Gazebo 避障跟踪闭环"
                               else "循环回放已完成的仿真   ·   绿色框为观测输出，交付版橙框为短时补跟"))

        def show():
            nonlocal timer
            timer = None
            ok, frame = stream.read()
            if not ok:
                stream.set(cv2.CAP_PROP_POS_FRAMES, 0)
                ok, frame = stream.read()
            if not ok:
                status.configure(text=f"无法解码视频  {clips[scene.get()]}")
                stop()
                return
            rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            image = Image.fromarray(rgb).resize((768, round(768*rgb.shape[0]/rgb.shape[1])))
            picture.photo = ImageTk.PhotoImage(image)
            picture.configure(image=picture.photo)
            timer = root.after(delay, show)

        show()

    for choice in (target, scene, tracker):
        choice.bind("<<ComboboxSelected>>", start)
    root.protocol("WM_DELETE_WINDOW", lambda: (stop(), root.destroy()))
    start()
    root.mainloop()


if __name__ == "__main__":
    main()
