"""Shared orthographic 3D scene for the Tk window and video renderer."""
import math

LEADER = "#f59e0b"
FOLLOWER = "#2563eb"


def scene_geometry(rows, width, height, azimuth=38, elevation=25):
    current = rows[-1]
    cx, cy = current["leader_x"], current["leader_y"]
    a, e = math.radians(azimuth), math.radians(elevation)
    scale = min(width / 155, height / 100)

    def project(x, y, z):
        x, y = x-cx+20, y-cy
        side = x*math.cos(a) + y*math.sin(a)
        depth = -x*math.sin(a) + y*math.cos(a)
        return (width*.52 + scale*side,
                height*.63 + scale*(depth*math.sin(e) - (z-15)*math.cos(e)))

    lines = []
    for offset in range(-90, 41, 10):
        lines.append((project(cx+offset, cy-40, 0), project(cx+offset, cy+40, 0), "#d8e3ec", 1))
    for offset in range(-40, 41, 10):
        lines.append((project(cx-90, cy+offset, 0), project(cx+40, cy+offset, 0), "#d8e3ec", 1))
    points = []
    for prefix, color, label in (("leader_", LEADER, "领航"), ("", FOLLOWER, "跟随")):
        xyz = [tuple(row[prefix+key] for key in ("x", "y", "z")) for row in rows]
        trail = [project(*point) for point in xyz]
        lines.extend((a, b, color, 2) for a, b in zip(trail, trail[1:]))
        x, y, z = xyz[-1]
        lines.append((project(x, y, 0), trail[-1], color, 1))
        points.append((trail[-1], color, label))
    if current.get("slot_x") is not None:
        slot = project(*(current["slot_"+axis] for axis in "xyz"))
        lines.append((slot, points[-1][0], "#64748b", 1))
        points.insert(0, (slot, "#64748b", ""))
    return lines, points
