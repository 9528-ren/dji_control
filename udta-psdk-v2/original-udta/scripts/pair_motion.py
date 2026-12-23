"""One-leader/one-follower scenario definitions shared by simulator and viewers."""
import math

SCENES = {
    "加速与高速直飞": ("fast_pair", 42),
    "连续转弯": ("turn_pair", 42),
    "爬升与下降": ("vertical_pair", 42),
}
PHASES = {
    "straight_pair": ((0, "匀速直飞"),),
    "fast_pair": ((0, "初始跟随"), (2, "加速"), (6, "高速巡航"), (10, "减速"), (14, "低速跟随")),
    "turn_pair": ((0, "直飞"), (3, "进入转弯"), (6, "持续转弯"), (9, "转弯后直飞")),
    "vertical_pair": ((0, "平飞"), (2, "爬升"), (6, "高位平飞"), (8, "下降"), (12, "恢复平飞")),
}
SECONDS = 16
SPEED_LIMITS = {"straight_pair": (2, 16), "fast_pair": (4, 16), "turn_pair": (2, 16), "vertical_pair": (2, 15)}
DEFAULT_SPEEDS = {"straight_pair": 8, "fast_pair": 14, "turn_pair": 8, "vertical_pair": 8}


def phase(scenario, t):
    return next(label for start, label in reversed(PHASES[scenario]) if t >= start)


def motion(t, scenario, speed_mps=None):
    speed = DEFAULT_SPEEDS[scenario] if speed_mps is None else speed_mps
    if scenario == "straight_pair":
        return (speed*t, 0., 30.), (speed, 0., 0.)
    if scenario == "fast_pair":
        # Integrate each linear speed ramp analytically to keep position continuous.
        remaining, x = t, 0.
        ramp = (speed-4)/4
        for duration, speed, accel in ((2, 4, 0), (4, 4, ramp), (4, speed, 0), (4, speed, -ramp), (math.inf, 4, 0)):
            elapsed = min(remaining, duration)
            x += speed * elapsed + .5 * accel * elapsed**2
            if remaining <= duration:
                return (x, 0., 30.), (speed + accel * elapsed, 0., 0.)
            remaining -= elapsed
    if scenario == "turn_pair":
        rate = math.pi / 24
        arc_time = min(6., max(0., t - 3.))
        angle = rate * arc_time
        vx, vy = speed * math.cos(angle), speed * math.sin(angle)
        exit_time = max(0., t - 9.)
        return (speed * min(t, 3.) + speed / rate * math.sin(angle) + exit_time * vx,
                speed / rate * (1 - math.cos(angle)) + exit_time * vy, 30.), (vx, vy, 0.)
    if scenario == "vertical_pair":
        # Smooth vertical velocity through each 12 m transition.
        sign, elapsed = (1, t-2) if t < 8 else (-1, t-8)
        u = min(1., max(0., elapsed / 4.))
        height = (30 if sign == 1 else 42) + sign * 12 * u*u*(3-2*u)
        return (speed*t, 0., height), (speed, 0., sign * 18*u*(1-u))
    raise ValueError(scenario)
