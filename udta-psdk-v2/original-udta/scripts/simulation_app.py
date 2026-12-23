"""Desktop viewer and runner for the local closed-loop experiments."""
import csv
import json
import subprocess
import time
import tkinter as tk
from collections import defaultdict
from pathlib import Path
from tkinter import filedialog, messagebox, ttk
from tkinter.font import Font
from pair_motion import DEFAULT_SPEEDS, PHASES, SCENES, SECONDS, SPEED_LIMITS, phase
from pair_view import scene_geometry

ROOT = Path(__file__).resolve().parents[1]
RESULTS = ROOT / "results/full_chain"
MODELS = ("LETrack", "SGLATrack", "AVTrack")
STATES = {"SEARCH": "搜索", "TRACK": "跟踪", "COAST": "短时外推", "REACQUIRE": "重新搜索"}
BG, PANEL, MAP = "#091421", "#132337", "#0c1b2b"
INK, MUTED, BORDER = "#f1f6fd", "#a9bfd4", "#253d54"
ACCENT, AMBER, BLUE = "#61e1cc", "#ffc063", "#6aaeff"
SLOT = "#e9b2ff"
FONT = "Noto Sans CJK SC"
APP_SCENES = {"匀速直飞": ("straight_pair", 42), **SCENES}
SCENE_LABELS = {key: title for title, (key, _) in APP_SCENES.items()}
SPEED_LABELS = {"straight_pair": "领航速度", "fast_pair": "高速巡航速度", "turn_pair": "转弯速度", "vertical_pair": "水平速度"}
VIEWS = {(38, 25): "斜视", (8, 8): "侧视", (0, 88): "俯视"}


def stage_theme(root):
    style = ttk.Style(root)
    style.theme_use("clam")
    style.configure("TFrame", background=BG)
    style.configure("Card.TFrame", background=PANEL)
    style.configure("TLabel", background=BG, foreground=INK, font=(FONT, 12))
    style.configure("Muted.TLabel", foreground=MUTED, font=(FONT, 10))
    style.configure("Title.TLabel", font=(FONT, 28, "bold"))
    style.configure("Section.TLabel", foreground=ACCENT, font=(FONT, 12, "bold"))
    style.configure("TButton", background=PANEL, foreground=INK, bordercolor=BORDER,
                    lightcolor=PANEL, darkcolor=PANEL, padding=(11, 5), font=(FONT, 11))
    style.map("TButton", background=[("pressed", "#34516a"), ("active", "#213c53")],
              foreground=[("disabled", "#71879b")])
    style.configure("Selected.TButton", background="#174545", foreground=ACCENT, bordercolor="#3d8880")
    style.configure("Play.TButton", background=ACCENT, foreground=BG, bordercolor=ACCENT, font=(FONT, 12, "bold"))
    style.map("Play.TButton", background=[("active", "#a0f0e3")])
    style.configure("Horizontal.TScale", background=BG, troughcolor=BORDER, bordercolor=BG,
                    lightcolor=ACCENT, darkcolor="#29786f", sliderlength=18)
    style.configure("TEntry", fieldbackground=PANEL, foreground=INK, insertcolor=INK, bordercolor=BORDER)
    style.configure("TCombobox", foreground=INK, arrowcolor=INK, background=PANEL, bordercolor=BORDER)
    style.map("TCombobox", fieldbackground=[("readonly", PANEL)], foreground=[("readonly", INK)])


def load_trial(path):
    summary = json.loads((path / "summary.json").read_text())
    frames = defaultdict(list)
    with (path / "frames.csv").open(newline="") as handle:
        for row in csv.DictReader(handle):
            for key in ("t", "x", "y", "z", "leader_x", "leader_y", "leader_z", "error_m", "iou", "latency_ms",
                        "leader_speed_mps", "follower_speed_mps", "slot_x", "slot_y", "slot_z"):
                row[key] = float(row[key]) if row.get(key) else None
            for key in ("follower", "visible", "detector_called", "target_switch", "reacquired"):
                row[key] = int(row[key])
            frames[row["t"]].append(row)
    if not frames or any(len(rows) != summary["followers"] for rows in frames.values()):
        raise ValueError(f"逐帧日志不完整：{path}")
    return dict(sorted(frames.items())), summary


class SimulationApp:
    def __init__(self, root):
        self.root = root
        root.title("单机跟随三维仿真实验台")
        root.geometry("1440x830")
        root.minsize(960, 650)
        root.protocol("WM_DELETE_WINDOW", self.close)
        self.playing = False
        self.index = 0
        self.trials = []
        self.times = []
        self.process = None
        self.pending = []
        self.scene = tk.StringVar(value=next(iter(SCENES)))
        self.seed = tk.StringVar(value="42")
        self.leader_speed = tk.StringVar(value="14")
        self.speed_label = tk.StringVar(value=SPEED_LABELS["fast_pair"])
        self.azimuth = 38
        self.elevation = 25
        self.speed = tk.StringVar(value="1")
        self.status = tk.StringVar()
        self.context = tk.StringVar()
        self.timestamp = tk.StringVar()
        self.current_phase = tk.StringVar()
        self.view_name = tk.StringVar(value="视角 · 斜视")
        self.fullscreen = False
        stage_theme(root)
        self.title_font = Font(root=root, family=FONT, size=28, weight="bold")
        ttk.Style(root).configure("Title.TLabel", font=self.title_font)
        main = ttk.Frame(root, padding=(22, 14))
        main.pack(fill="both", expand=True)
        header = ttk.Frame(main)
        header.pack(fill="x")
        ttk.Button(header, text="全屏  F11", command=self.toggle_fullscreen).pack(side="right")
        ttk.Button(header, text="实验设置", command=self.toggle_settings).pack(side="right", padx=8)
        ttk.Label(header, text="无人机编队仿真实验台", style="Title.TLabel").pack(anchor="w")
        ttk.Label(main, text="一架领航 × 一架跟随   /   三种跟踪算法同步对照",
                  style="Muted.TLabel").pack(anchor="w", pady=(0, 10))
        inputs = ttk.Frame(main)
        self.inputs = inputs
        inputs.pack(fill="x")
        self.scenes = {}
        for title in APP_SCENES:
            button = ttk.Button(inputs, text=title, command=lambda choice=title: self.choose_scene(choice))
            button.pack(side="left", padx=(0, 8))
            self.scenes[title] = button
        ttk.Button(inputs, textvariable=self.view_name, command=self.change_view).pack(side="right")
        ttk.Label(inputs, textvariable=self.speed_label).pack(side="left", padx=(3, 5))
        self.speed_entry = ttk.Entry(inputs, textvariable=self.leader_speed, width=5)
        self.speed_entry.pack(side="left")
        ttk.Label(inputs, text="m/s").pack(side="left", padx=(4, 8))
        self.run_button = ttk.Button(inputs, text="开始仿真", style="Play.TButton", command=self.run)
        self.run_button.pack(side="left")
        self.settings = ttk.Frame(main)
        ttk.Label(self.settings, text="随机种子").pack(side="left")
        ttk.Entry(self.settings, textvariable=self.seed, width=10).pack(side="left", padx=(8, 12))
        self.reference = ttk.Button(self.settings, text="载入预置结果", command=self.load_reference)
        self.reference.pack(side="left", padx=8)
        ttk.Button(self.settings, text="打开历史重跑", command=self.open_batch).pack(side="left")
        legend = ttk.Frame(main)
        legend.pack(fill="x", pady=(10, 5))
        ttk.Label(legend, textvariable=self.current_phase, style="Section.TLabel").pack(side="left")
        for label, color in (("◇ 期望位置", SLOT), ("● 跟随机", BLUE), ("● 领航机", AMBER)):
            ttk.Label(legend, text=label, foreground=color).pack(side="right", padx=(10, 0))
        self.stage_bar = ttk.Frame(main)
        self.stage_bar.pack(fill="x", pady=(6, 0))
        self.panels = ttk.Frame(main)
        self.panels.pack(fill="both", expand=True)
        self.canvases = []
        for column in range(len(MODELS)):
            self.panels.columnconfigure(column, weight=1, uniform="panel")
            card = ttk.Frame(self.panels, style="Card.TFrame")
            card.grid(row=0, column=column, sticky="nsew", padx=(0, 10 if column < 2 else 0))
            canvas = tk.Canvas(card, background=PANEL, highlightbackground=BORDER, highlightthickness=1,
                               height=230, width=250)
            canvas.pack(fill="both", expand=True)
            canvas.bind("<Configure>", lambda _event: self.draw())
            self.canvases.append(canvas)
        self.panels.rowconfigure(0, weight=1)
        controls = ttk.Frame(main)
        controls.pack(fill="x", pady=(10, 4))
        self.play_button = ttk.Button(controls, text="播放", width=7, style="Play.TButton", command=self.toggle)
        self.play_button.pack(side="left")
        for label, delta in (("上一帧", -1), ("下一帧", 1)):
            ttk.Button(controls, text=label, width=7, command=lambda d=delta: self.seek(self.index + d)).pack(
                side="left", padx=3)
        ttk.Label(controls, text="倍率").pack(side="left", padx=(8, 3))
        ttk.Combobox(controls, values=("0.5", "1", "2"), textvariable=self.speed, width=4, state="readonly").pack(side="left")
        self.slider = ttk.Scale(controls, from_=0, to=1, command=self.scrub)
        self.slider.pack(side="left", fill="x", expand=True, padx=10)
        ttk.Label(controls, textvariable=self.timestamp, width=15, style="Section.TLabel").pack(side="right")
        ttk.Label(main, textvariable=self.context, style="Muted.TLabel").pack(anchor="w", pady=(7, 0))
        ttk.Label(main, textvariable=self.status, style="Muted.TLabel", wraplength=865).pack(anchor="w")
        root.bind("<F11>", lambda _event: self.toggle_fullscreen())
        root.bind("<Escape>", lambda _event: self.set_fullscreen(False))
        root.bind("<space>", lambda event: self.shortcut(event, self.toggle))
        root.bind("<Left>", lambda event: self.shortcut(event, lambda: self.seek(self.index-1)))
        root.bind("<Right>", lambda event: self.shortcut(event, lambda: self.seek(self.index+1)))
        self.timer = None
        self.load_reference()

    def toggle_settings(self):
        if self.settings.winfo_manager():
            self.settings.pack_forget()
        else:
            self.settings.pack(fill="x", after=self.inputs, pady=(8, 0))

    def shortcut(self, event, action):
        if event.widget.winfo_class() in ("TEntry", "TCombobox", "TButton", "TScale"):
            return None
        action()
        return "break"

    def set_fullscreen(self, value):
        self.fullscreen = value
        self.root.attributes("-fullscreen", value)
        self.root.focus_set()

    def toggle_fullscreen(self):
        self.set_fullscreen(not self.fullscreen)

    def choose_scene(self, choice):
        self.scene.set(choice)
        self.scene_changed(None)
        self.root.focus_set()

    def scene_changed(self, _event):
        self.seed.set(str(APP_SCENES[self.scene.get()][1]))
        if self.process is None:
            self.load_reference()

    def load_reference(self):
        scenario, seed = APP_SCENES[self.scene.get()]
        self.load([RESULTS / "pair" / f"{model}_{scenario}_n1_s{seed}" for model in MODELS], "预置回放")

    def change_view(self):
        self.azimuth, self.elevation = {(38, 25): (8, 8), (8, 8): (0, 88), (0, 88): (38, 25)}[
            self.azimuth, self.elevation]
        self.view_name.set(f"视角 · {VIEWS[self.azimuth, self.elevation]}")
        self.draw()

    def open_batch(self):
        directory = filedialog.askdirectory(parent=self.root, initialdir=RESULTS / "app_runs",
                                            title="选择包含三个算法结果的批次目录")
        if directory:
            self.load([Path(directory) / model for model in MODELS], Path(directory).name)

    def load(self, paths, source):
        try:
            trials = [load_trial(path) for path in paths]
            times = list(trials[0][0])
            if any(list(frames) != times for frames, _ in trials):
                raise ValueError("三组结果的时间轴不一致")
            if any(s["scenario"] not in PHASES or s["followers"] != 1 or s["scenario"] != trials[0][1]["scenario"]
                   for _, s in trials):
                raise ValueError("请选择同一工况的单机跟随批次")
        except (OSError, ValueError, KeyError) as exc:
            self.status.set(str(exc))
            return False
        self.trials, self.times = trials, times
        self.index = 0
        summary = trials[0][1]
        self.scene.set(SCENE_LABELS[summary["scenario"]])
        scenario = summary["scenario"]
        speed = summary.get("leader_speed_setting_mps") or DEFAULT_SPEEDS[scenario]
        self.leader_speed.set(f"{speed:g}")
        self.speed_label.set(SPEED_LABELS[scenario])
        self.seed.set(str(summary["seed"]))
        for title, button in self.scenes.items():
            button.configure(style="Selected.TButton" if title == self.scene.get() else "TButton")
        self.context.set(f"{source}  /  {SPEED_LABELS[scenario]} {speed:g} m/s  /  种子 {summary['seed']}"
                         "   ·   检测统计重放   ·   跟踪逐帧推理")
        for widget in self.stage_bar.winfo_children():
            widget.destroy()
        self.stage_buttons = {}
        self.highlighted_phase = None
        for start, label in PHASES[summary["scenario"]]:
            index = min(range(len(times)), key=lambda i: abs(times[i]-start))
            button = ttk.Button(self.stage_bar, text=f"{start:02d}s  {label}", command=lambda i=index: self.seek(i))
            button.pack(side="left", fill="x", expand=True, padx=(0, 4))
            self.stage_buttons[label] = button
        self.slider.configure(to=len(times) - 1)
        self.seek(0)
        self.status.set("空格 播放／暂停   ·   ← → 逐帧   ·   Esc 退出全屏")
        return True

    def seek(self, index):
        self.pause()
        if self.times:
            self.slider.set(max(0, min(index, len(self.times) - 1)))
            self.root.focus_set()

    def scrub(self, value):
        if self.times:
            self.index = round(float(value))
            self.draw()

    def pause(self):
        self.playing = False
        self.play_button.configure(text="播放")
        if self.timer is not None:
            self.root.after_cancel(self.timer)
            self.timer = None

    def toggle(self):
        if self.playing:
            self.pause()
        elif self.times:
            if self.index == len(self.times) - 1:
                self.slider.set(0)
            self.playing = True
            self.play_button.configure(text="暂停")
            self.advance()

    def advance(self):
        self.timer = None
        if not self.playing or self.index >= len(self.times) - 1:
            self.pause()
            return
        self.slider.set(self.index + 1)
        self.timer = self.root.after(round(100 / float(self.speed.get())), self.advance)

    def draw(self):
        if not self.trials:
            return
        timestamp = self.times[self.index]
        phase_name = phase(self.trials[0][1]["scenario"], timestamp)
        self.current_phase.set(f"当前阶段  /  {phase_name}")
        self.timestamp.set(f"{timestamp:04.1f} / {self.times[-1]:04.1f} s")
        title_size = max(23, min(38, self.root.winfo_width() // 48))
        if self.title_font.cget("size") != title_size:
            self.title_font.configure(size=title_size)
        if getattr(self, "highlighted_phase", None) != phase_name:
            for label, button in self.stage_buttons.items():
                button.configure(style="Selected.TButton" if label == phase_name else "TButton")
            self.highlighted_phase = phase_name
        for canvas, model, (frames, summary) in zip(self.canvases, MODELS, self.trials):
            canvas.delete("all")
            width, height = canvas.winfo_width(), canvas.winfo_height()
            if width < 100 or height < 160:
                continue
            history = [frames[t][0] for t in self.times[max(0, self.index-45):self.index+1]]
            self.draw_card(canvas, width, height, model, history, summary)

    def draw_card(self, canvas, width, height, model, history, summary):
        pad = 15
        size = max(10, min(17, width // 33))
        big = max(18, min(32, width // 17))
        row = history[-1]
        events = [label for key, label in (("detector_called", "检测"), ("reacquired", "重捕获"),
                                          ("target_switch", "误跟")) if row[key]]
        state = " / ".join([STATES[row["state"]], *events])
        top = 54
        metric_top = height - (126 if height < 450 else 152)
        bottom = metric_top - 8

        def label(x, y, text, color=INK, font_size=size, bold=False, anchor="nw"):
            canvas.create_text(x, y, text=text, fill=color, anchor=anchor,
                               font=(FONT, font_size, "bold" if bold else "normal"))

        label(pad, 10, model, font_size=big-2, bold=True)
        label(width-pad, 18, state, ACCENT if row["state"] == "TRACK" else AMBER, anchor="ne")
        canvas.create_rectangle(pad, top, width-pad, bottom, fill=MAP, outline=BORDER)
        if bottom > top + 30:
            segments, points = scene_geometry(history, width-2*pad, bottom-top-30, self.azimuth, self.elevation)
            for start, end, color, stroke in segments:
                color = {"#d8e3ec": "#1c354c", "#f59e0b": AMBER, "#2563eb": BLUE, "#64748b": MUTED}.get(color, color)
                canvas.create_line(start[0]+pad, start[1]+top, end[0]+pad, end[1]+top,
                                   fill=color, width=stroke+1 if stroke > 1 else stroke)
            slot = None
            for (x, y), _color, role in points:
                x, y = x+pad, y+top
                if not role:
                    slot = x, y
                    continue
                color = AMBER if role == "领航" else BLUE
                radius = max(8, width//40)
                canvas.create_oval(x-radius-4, y-radius-4, x+radius+4, y+radius+4,
                                   fill=MAP, outline=color, width=1)
                for sign in (-1, 1):
                    canvas.create_line(x-radius, y-sign*radius*.55, x+radius, y+sign*radius*.55,
                                       fill=color, width=3)
                canvas.create_oval(x-4, y-4, x+4, y+4, fill=color, outline="")
                label(x, y-17 if role == "领航" else y+17, role, color, anchor="s" if role == "领航" else "n",
                      bold=True)
            if slot is not None:
                x, y = slot
                radius = 11
                diamond = (x, y-radius, x+radius, y, x, y+radius, x-radius, y)
                canvas.create_polygon(*diamond, fill="", outline=MAP, width=5)
                canvas.create_polygon(*diamond, fill="", outline=SLOT, width=2)
                end_x = max(pad+84, x-41)
                end_y = min(bottom-11, y+21)
                canvas.create_line(x-radius, y, end_x, end_y, fill=SLOT, width=2, dash=(4, 3))
                label(end_x-4, end_y, "期望位置", SLOT, font_size=max(9, size-1), bold=True, anchor="e")
        label(pad+9, top+5, "地面网格 10 m", MUTED, font_size=max(9, size-1))
        if not row["visible"]:
            label(width-pad-9, top+5, "领航机不可见", AMBER, anchor="ne")

        iou = f"{row['iou']:.2f}" if row["visible"] and row["iou"] is not None else "—"
        metrics = (("实时误差", f"{row['error_m']:.2f} m", INK),
                   ("实时 IoU", iou, ACCENT),
                   ("整段 P95", f"{summary['latency_p95_ms']:.2f} ms", INK))
        for column, (name, value, color) in enumerate(metrics):
            x = pad + column*(width-2*pad)/3
            label(x, metric_top, name, MUTED)
            label(x, metric_top+size+9, value, color, bold=True, font_size=min(big, max(15, width//20)))
        row_y = height-56
        compact = max(9, size-1)
        for prefix, title, color, x in (("leader_", "领航", AMBER, pad), ("follower_", "跟随", BLUE, width*.54)):
            altitude = row["leader_z"] if prefix == "leader_" else row["z"]
            label(x, row_y-11, f"{title}  {row[prefix+'speed_mps']:.1f} m/s", color, font_size=compact)
            label(x, row_y+6, f"高度  {altitude:.1f} m", color, font_size=compact)
        verdict = "通过" if summary["follow_success"] else "未通过"
        label(pad, height-26, f"{verdict}  ·  RMSE {summary['formation_rmse_m']:.2f} m"
              f"  ·  误跟 {summary['identity_switch_frames']} 帧", MUTED, font_size=compact)

    def run(self):
        if self.process is not None:
            return
        try:
            seed = int(self.seed.get())
            if not 0 <= seed <= 2**32 - 1:
                raise ValueError
        except ValueError:
            self.status.set("随机种子请输入 0 到 4294967295 之间的整数。")
            return
        scenario = APP_SCENES[self.scene.get()][0]
        low, high = SPEED_LIMITS[scenario]
        try:
            speed = float(self.leader_speed.get())
            if not low <= speed <= high:
                raise ValueError
        except ValueError:
            self.status.set(f"{SPEED_LABELS[scenario]}请输入 {low}–{high} m/s 之间的数值。")
            return
        batch = RESULTS / "app_runs" / str(time.time_ns())
        batch.mkdir(parents=True)
        self.batch = batch
        self.pending = [(model, ["--model", model, "--detector", "yolo26n_p2", "--scenario", scenario,
                         "--seed", str(seed), "--followers", "1", "--seconds", str(SECONDS), "--leader-speed", str(speed),
                         "--run-id", f"app_runs/{batch.name}/{model}"]) for model in MODELS]
        self.run_button.state(["disabled"])
        self.reference.state(["disabled"])
        self.speed_entry.state(["disabled"])
        self.pause()
        for button in self.scenes.values():
            button.state(["disabled"])
        self.run_next()

    def run_next(self):
        if not self.pending:
            self.finish_run()
            if self.load([self.batch / model for model in MODELS], "本次计算"):
                self.status.set(f"计算完成，正在播放本次结果。日志：{self.batch}")
                self.toggle()
            return
        model, args = self.pending.pop(0)
        self.log = self.batch / f"{model}.log"
        self.status.set(f"正在计算 {model}（{3-len(self.pending)}/3）。完成后自动播放本次轨迹。")
        try:
            with self.log.open("w") as handle:
                self.process = subprocess.Popen(
                    ["bash", "scripts/run_env.sh", "scripts/simulate_full_chain.py", *args],
                    cwd=ROOT, stdout=handle, stderr=subprocess.STDOUT)
        except OSError as exc:
            self.finish_run()
            self.status.set(f"无法启动：{exc}")
            return
        self.root.after(250, self.poll_run)

    def poll_run(self):
        code = self.process.poll()
        if code is None:
            self.root.after(250, self.poll_run)
        elif code == 0:
            self.run_next()
        else:
            self.finish_run()
            self.status.set(f"仿真退出（{code}）。请检查 CUDA 或查看日志：{self.log}")

    def finish_run(self):
        self.process = None
        self.pending = []
        self.run_button.state(["!disabled"])
        self.reference.state(["!disabled"])
        self.speed_entry.state(["!disabled"])
        for button in self.scenes.values():
            button.state(["!disabled"])

    def close(self):
        if self.process is not None and not messagebox.askyesno("退出", "结束当前仿真并关闭窗口？"):
            return
        if self.process is not None and self.process.poll() is None:
            self.process.terminate()
        self.root.destroy()


if __name__ == "__main__":
    root = tk.Tk()
    SimulationApp(root)
    root.mainloop()
