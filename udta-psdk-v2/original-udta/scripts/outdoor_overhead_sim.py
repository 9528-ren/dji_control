"""Offline image-based overhead positioning demo. No aircraft or SDK connection."""
import argparse
from collections import deque
from dataclasses import dataclass
import json
from math import atan2, cos, degrees, hypot, radians, sin, tan
from pathlib import Path
import random

DT = 1 / 30
SAMPLE_EVERY = 5
DELAY_FRAMES = 8
FLIGHT_HEIGHT = 8.0
BODY_CENTER = 0.9
PITCH_LIMIT = 90.0
CENTER_LIMIT = .03
HEIGHT_FACTOR = tan(radians(24))
WIDTH_FACTOR = HEIGHT_FACTOR * 16 / 9


@dataclass(frozen=True)
class View:
    x: float
    y: float
    down: float

    def project(self, point):
        x, y, z = point
        angle = radians(self.down)
        dx, dy, dz = x - self.x, y - self.y, z - FLIGHT_HEIGHT
        front = dx * cos(angle) - dz * sin(angle)
        if front < .15:
            return None
        return (.5 + dy / (2 * front * WIDTH_FACTOR),
                .5 + (-dx * sin(angle) - dz * cos(angle)) / (2 * front * HEIGHT_FACTOR))

    def estimate(self, uv):
        u, v = uv
        angle = radians(self.down)
        vertical = (v - .5) * 2 * HEIGHT_FACTOR
        down = sin(angle) + vertical * cos(angle)
        if down <= .01:
            return None
        distance = (FLIGHT_HEIGHT - BODY_CENTER) / down
        return (self.x + distance * (cos(angle) - vertical * sin(angle)),
                self.y + distance * (u - .5) * 2 * WIDTH_FACTOR)


def limit(value, magnitude):
    return max(-magnitude, min(magnitude, value))


class Simulation:
    def __init__(self, scenario="stationary"):
        self.scenario = scenario
        self.view = View(0., 0., 36.)
        self.frame = 0
        self.target = None
        self.selected_frame = None
        self.state = "SEARCH"
        self.queue = deque()
        self.detections = {}
        self.track_stamp = -100
        self.estimate = None
        self.dwell = 0.
        self.passed_at = None
        self.random = random.Random(4)

    def people(self):
        motion = 1.2 * sin(.28 * self.frame * DT)
        return {
            "A": (9.0, 1.2 + (motion if self.scenario == "moving" else 0)),
            "B": (12.8, -3.2),
        }

    def select(self, key):
        if key not in self.detections:
            return False
        self.target = key
        self.selected_frame = self.frame
        self.estimate = None
        self.track_stamp = -100
        self.dwell = 0.
        self.passed_at = None
        self.state = "LOCK"
        return True

    def tick(self):
        self.frame += 1
        if self.frame % SAMPLE_EVERY == 0:
            detections = {}
            for key, (x, y) in self.people().items():
                if (key == self.target and self.scenario == "loss"
                        and self.frame - self.selected_frame >= 120):
                    continue
                center = self.view.project((x, y, BODY_CENTER))
                if center and all(.025 < v < .975 for v in center):
                    detections[key] = tuple(v + self.random.gauss(0., .0015) for v in center)
            self.queue.append((self.frame, self.view, detections))
        while self.queue and self.queue[0][0] <= self.frame - DELAY_FRAMES:
            stamp, captured_view, self.detections = self.queue.popleft()
            if self.target in self.detections:
                estimate = captured_view.estimate(self.detections[self.target])
                if estimate is not None:
                    self.track_stamp = stamp
                    self.estimate = estimate

        if self.target is not None and self.estimate is not None:
            if (self.frame - self.track_stamp) * DT > .50:
                self.state = "HOLD"
                self.dwell = 0.
                return self.measure()
            x, y, down = self.view.x, self.view.y, self.view.down
            dx, dy = self.estimate[0] - x, self.estimate[1] - y
            remaining = hypot(dx, dy)
            hold_nadir = remaining <= .52 or (self.state == "NADIR" and remaining <= .82)
            self.state = "NADIR" if hold_nadir else "APPROACH"
            goal = PITCH_LIMIT if hold_nadir else degrees(atan2(FLIGHT_HEIGHT - BODY_CENTER, remaining))
            speed = min(1.5, 1.65 * remaining)
            if remaining > .012:
                x += dx * speed * DT / remaining
                y += dy * speed * DT / remaining
            self.view = View(x, y, down + limit(goal - down, 27. * DT))
        metric = self.measure()
        self.dwell = self.dwell + DT if metric["frame_passed"] else 0.
        if self.passed_at is None and self.dwell >= 2.:
            self.passed_at = metric["time_s"]
        return metric

    def measure(self):
        xy = self.people().get(self.target)
        truth = self.view.project((*xy, BODY_CENTER)) if xy else None
        offset = hypot(self.view.x - xy[0], self.view.y - xy[1]) if xy else None
        errors = tuple(abs(v - .5) for v in truth) if truth else None
        pitch_ok = self.view.down >= 89.
        center_ok = errors is not None and max(errors) <= CENTER_LIMIT
        return {
            "time_s": round(self.frame * DT, 3), "state": self.state,
            "pitch_deg": round(-self.view.down, 4),
            "center": None if truth is None else [round(v, 5) for v in truth],
            "offset_m": None if offset is None else round(offset, 4),
            "frame_passed": bool(self.state == "NADIR" and pitch_ok and center_ok and offset <= .35),
        }


def evaluate():
    results = {}
    for scene in ("stationary", "moving", "loss"):
        sim = Simulation(scene)
        rows = []
        for _ in range(30):
            rows.append(sim.tick())
        assert sim.select("A"), "Synthetic detection was not available for selection"
        for _ in range(600):
            rows.append(sim.tick())
        expected = scene != "loss"
        assert (sim.passed_at is not None) == expected
        if not expected:
            assert all(r["state"] == "HOLD" for r in rows[-60:])
        results[scene] = {"first_success_s": sim.passed_at, "final": rows[-1], "trace": rows}
    return results


def gui():
    import tkinter as tk

    window = tk.Tk()
    window.title("室外人员正上方定位仿真")
    window.geometry("1120x545")
    window.configure(bg="#152432")
    state = {"sim": Simulation(), "trail": deque(maxlen=200)}
    controls = tk.Frame(window, bg="#152432")
    controls.pack(fill="x", padx=14, pady=10)
    title = tk.Label(controls, text="室外人员正上方定位", bg="#152432", fg="white",
                     font=("sans", 16, "bold"))
    title.pack(side="left")
    status = tk.StringVar()
    panels = tk.Frame(window, bg="#152432")
    panels.pack(fill="both", expand=True, padx=14)
    camera = tk.Canvas(panels, bg="#415b4b", highlightthickness=0, width=600, height=375)
    camera.pack(side="left", fill="both", expand=True, padx=(0, 8))
    map_view = tk.Canvas(panels, bg="#243a39", highlightthickness=0, width=420, height=375)
    map_view.pack(side="left", fill="both", expand=True)
    tk.Label(window, textvariable=status, bg="#152432", fg="#eff5ef",
             font=("sans", 13)).pack(fill="x", padx=14, pady=12)

    def reset(scenario):
        state["sim"] = Simulation(scenario)
        state["trail"].clear()

    for label, scene in (("静止目标", "stationary"), ("行走目标", "moving"), ("模拟丢锁", "loss")):
        tk.Button(controls, text=label, command=lambda scenario=scene: reset(scenario)).pack(
            side="right", padx=(6, 0))

    def choose(event):
        sim = state["sim"]
        if not sim.detections:
            return
        tx, ty = event.x / camera.winfo_width(), event.y / camera.winfo_height()
        key = min(sim.detections, key=lambda k: hypot(tx - sim.detections[k][0],
                                                      ty - sim.detections[k][1]))
        u, v = sim.detections[key]
        if abs(tx-u) < .07 and abs(ty-v) < .14:
            sim.select(key)

    def render():
        sim = state["sim"]
        row = sim.tick()
        w, h = camera.winfo_width(), camera.winfo_height()
        camera.delete("all")
        camera.create_text(15, 17, anchor="w", fill="#eff5ef",
                           text="机载相机 · 点击人员框启动")
        for g in range(-10, 25, 2):
            for a, b in (((g,-10,0),(g,10,0)), ((0,g,0),(24,g,0))):
                start, end = sim.view.project(a), sim.view.project(b)
                if start and end:
                    camera.create_line(start[0]*w,start[1]*h,end[0]*w,end[1]*h, fill="#56715c")
        camera.create_rectangle(w*.47,h*.47,w*.53,h*.53, outline="#ffffff", dash=(3, 2))
        camera.create_line(w/2-10,h/2,w/2+10,h/2,fill="white")
        camera.create_line(w/2,h/2-10,w/2,h/2+10,fill="white")
        for key, (x, y) in sim.people().items():
            foot, head = sim.view.project((x,y,0)), sim.view.project((x,y,1.72))
            if foot and head:
                camera.create_line(foot[0]*w,foot[1]*h,head[0]*w,head[1]*h,fill="#9cd4f8",width=10)
                px,py=head[0]*w,head[1]*h
                camera.create_oval(px-5,py-5,px+5,py+5,fill="#f2c3a0",outline="")
            if key in sim.detections:
                u,v=sim.detections[key]
                color="#f9cc6d" if key == sim.target else "#90d8fa"
                camera.create_rectangle((u-.029)*w,(v-.066)*h,(u+.029)*w,(v+.066)*h,
                                        outline=color,width=2)
                camera.create_text((u+.036)*w,(v-.062)*h,anchor="w",fill=color,text=f"人 {key}")
        mw, mh = map_view.winfo_width(), map_view.winfo_height()
        map_view.delete("all")
        map_view.create_text(15,17,anchor="w",fill="#eff5ef",text="场地俯视 · 无人机 / 人员位置")
        def place(a, b):
            return (a+1)*mw/16, (b+6)*mh/12
        x, y = place(sim.view.x, sim.view.y)
        if sim.frame % 5 == 0:
            state["trail"].append((sim.view.x, sim.view.y))
        trail = [v for xy in state["trail"] for v in place(*xy)]
        if len(trail) >= 4:
            map_view.create_line(*trail,fill="#9fdac3",width=2)
        for key, xy in sim.people().items():
            px,py=place(*xy)
            map_view.create_oval(px-7,py-7,px+7,py+7,fill="#f9cc6d" if key==sim.target else "#83b7d6",outline="")
            map_view.create_text(px+15,py,anchor="w",fill="white",text=key)
        map_view.create_polygon(x,y-9,x+9,y,x,y+9,x-9,y,fill="#93e4c0")
        labels={"SEARCH":"搜索","LOCK":"等待锁定","APPROACH":"向目标靠近","NADIR":"垂直俯视","HOLD":"失锁悬停"}
        center = row["center"]
        error = "—" if center is None else f"{(center[0]-.5)*100:+.1f}% / {(center[1]-.5)*100:+.1f}%"
        passed = "  ·  已通过 2 秒验收" if sim.passed_at is not None else ""
        status.set(f"{labels[row['state']]}  ·  云台 {row['pitch_deg']:.1f}°  ·  中心横向 / 纵向偏差 {error}{passed}")
        window.after(33, render)

    camera.bind("<Button-1>", choose)
    render()
    window.mainloop()


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--evaluate", type=Path, help="Save deterministic scenarios as JSON")
    opts = cli.parse_args()
    if opts.evaluate:
        report = evaluate()
        opts.evaluate.parent.mkdir(parents=True, exist_ok=True)
        opts.evaluate.write_text(json.dumps(report, indent=2) + "\n")
        for name, result in report.items():
            print(name, result["first_success_s"], result["final"])
    else:
        gui()
