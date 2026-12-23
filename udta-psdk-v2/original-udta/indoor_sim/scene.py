"""Metric pinhole RGB-D room renderer for offline perception validation.

World is in metres: +X to the right, +Y into the room, +Z upwards. Camera
coordinates are right, down, forward. A ray advances one unit of camera Z per
unit of t, so its intersection t is optical-axis depth in metres. RGB is
returned in OpenCV BGR order. No flight dynamics or control interfaces.
"""
import math
from pathlib import Path

import numpy as np


SEMANTIC_IDS = {
    "void": 0, "wall": 1, "floor": 2, "ceiling": 3, "column": 4,
    "crate": 5, "target": 6, "distractor": 7, "barrier": 8,
}
TARGET_ID = 100
DISTRACTOR_ID = 101


def _bounds(mask):
    rows, cols = np.where(mask)
    if not rows.size:
        return None
    x, y = int(cols.min()), int(rows.min())
    return [x, y, int(cols.max()) - x + 1, int(rows.max()) - y + 1]


def _surface_color(kind, pos, normal, base, texture):
    """Deterministic surface patterns fixed in world coordinates, in BGR."""
    light = np.array([-0.34, -0.45, 0.83], dtype=np.float32)
    shade = 0.80 + 0.20 * np.maximum(0., normal @ light)
    color = np.asarray(base, dtype=np.float32)[None, :] * np.asarray(shade).reshape(-1, 1)
    color = np.broadcast_to(color, (pos.shape[0], 3)).copy()
    if texture == "plain":
        return color.astype(np.uint8)

    x, y, z = pos.T
    if kind == "floor":
        grout = (np.mod(x + 0.3, 1.2) < .018) | (np.mod(y, 1.2) < .018)
        color[grout] *= .73
        aisle_line = (np.abs(np.abs(x) - 2.80) < .035) & (y > .4) & (y < 15.5)
        color[aisle_line] = (76, 179, 205)
    elif kind == "wall":
        # Lower painted band, slab seams and a narrow window on the back wall.
        color[z < 1.15] *= (0.90, 0.86, 0.78)
        color[z < .13] *= .63
        back = np.abs(y - 16.) < .012
        horizontal = np.where(back, x, y)
        seam = (np.mod(horizontal, 2.2) < .025) & (z > 1.15)
        color[seam] *= .90
        window = back & (x > -5.7) & (x < -2.65) & (z > 1.85) & (z < 3.6)
        color[window] = (212, 208, 187)
        mullion = window & ((np.mod(x + 5.7, 1.02) < .05) | (np.abs(z-2.73)<.025))
        color[mullion] = (99, 103, 101)
    elif kind == "ceiling":
        seam = (np.mod(x, 1.5) < .03) | (np.mod(y, 2.) < .03)
        color[seam] *= .86
        panel = (np.abs(np.abs(x) - 2.7) < .32) & (np.mod(y, 3.5) < 1.1)
        color[panel] = (232, 240, 242)
    elif kind == "crate":
        color[np.mod(z + .045, .24) < .02] *= .74
        color[(np.mod(x + .8, .9) < .065) | (np.mod(y, 1.1) < .07)] *= .81
    elif kind == "column":
        color[(z > .85) & (z < 1.)] = (82, 159, 189)
        color[z < .15] *= .75
    return np.clip(color, 0, 255).astype(np.uint8)


class IndoorScene:
    """Analytic z-buffer, 14 x 18 x 5 m room. IDs are stable across frames."""

    def __init__(self, width=480, height=270, hfov_deg=76.0, layout="aisle"):
        if width < 16 or height < 16 or not 5 < hfov_deg < 170:
            raise ValueError("Invalid pinhole image dimensions or horizontal FOV.")
        if layout not in ("open", "aisle", "clutter"):
            raise ValueError("layout must be open, aisle or clutter")
        self.width, self.height, self.layout = width, height, layout
        self.f = width / (2 * math.tan(math.radians(hfov_deg) / 2))
        self.cx, self.cy = (width - 1) / 2, (height - 1) / 2
        u, v = np.meshgrid(np.arange(width, dtype=np.float32),
                           np.arange(height, dtype=np.float32))
        self.u = (u - self.cx) / self.f
        self.v = (v - self.cy) / self.f
        # Center, full dimensions, instance ID, semantic class, BGR.
        self.objects = [
            ((-4.8, 7.2, 1.), (2.2, 1.8, 2.), 20, "crate", (74,125,154)),
            ((4.85, 6.9, .7), (2.1, 2., 1.4), 21, "crate", (76,124,150)),
            ((3.65, 12., 1.2), (2.6, 1.65, 2.4), 22, "crate", (88,133,160)),
        ]
        if layout in ("aisle", "clutter"):
            self.objects.append(((0., 5.3, 2.5), (.74, .68, 5.), 10, "column", (139,154,158)))
        if layout == "clutter":
            self.objects += [
                ((-1.95, 6.4, 2.5), (.56, .56, 5.), 11, "column", (150,157,156)),
                ((2.4, 7.25, .87), (.98, 1.25, 1.74), 23, "crate", (87,117,144)),
                ((-3.85, 10.8, 1.26), (1.5, 1.15, 2.52), 24, "crate", (83,108,131)),
                ((-2.25, 4.9, 1.10), (1.55, .09, .10), 40, "barrier", (63,157,192)),
                ((-3.0, 4.9, .55), (.08, .09, 1.10), 40, "barrier", (63,157,192)),
                ((-1.50, 4.9, .55), (.08, .09, 1.10), 40, "barrier", (63,157,192)),
            ]

    def _view(self, t, camera):
        origin = [0., 0., 1.65]
        yaw = pitch = 0.
        if camera == "pan":
            yaw = .26 * math.sin(1.25 * t)
            pitch = .07 * math.sin(.9 * t)
        elif camera == "translate":
            origin = [.95 * math.sin(.85 * t), .22 * math.sin(.5 * t),
                      1.65 + .12 * math.sin(.7*t)]
            yaw = .06 * math.sin(.8*t)
        elif camera != "fixed":
            raise ValueError("camera must be fixed, pan or translate")
        horizontal = np.array([math.sin(yaw), math.cos(yaw), 0.])
        right = np.array([math.cos(yaw), -math.sin(yaw), 0.])
        up = np.array([0., 0., 1.])
        forward = math.cos(pitch)*horizontal + math.sin(pitch)*up
        down = math.sin(pitch)*horizontal - math.cos(pitch)*up
        basis = np.stack([right, down, forward]).astype(np.float32)
        rays = self.u[..., None]*basis[0] + self.v[..., None]*basis[1] + basis[2]
        return np.asarray(origin, np.float32), basis, rays

    @staticmethod
    def _target_pose(t, motion, target_type):
        if motion not in ("crossing", "fast", "turn", "vertical", "exit", "stop_start"):
            raise ValueError("Unknown target motion: " + motion)
        if target_type not in ("drone", "cart", "mannequin"):
            raise ValueError("target_type must be drone, cart or mannequin")
        progress = t if motion != "stop_start" else t - min(max(t-1., 0.), 1.)
        phase = progress*math.pi / (2 if motion == "fast" else 4)
        x = -2.95*math.cos(phase)
        y = 8.5
        height = 2.25
        yaw = .13*math.sin(phase)
        if motion == "turn":
            y += 1.5*math.sin(phase)
            yaw = math.atan2(1.5*math.cos(phase), 2.95*math.sin(phase))
        elif motion == "vertical":
            height += 1.15*math.sin(phase)
        elif motion == "exit":
            x = -4.25*math.cos(t*math.pi/3)
            y = 4.2
        if target_type in ("cart", "mannequin"):
            if motion == "vertical":
                raise ValueError("Ground targets do not support vertical motion.")
            height = .40 if target_type == "cart" else .88
        return [x, y, height], yaw

    def _room(self, origin, rays, texture):
        shape = (self.height, self.width)
        depth = np.full(shape, np.inf, np.float32)
        instance = np.zeros(shape, np.uint16)
        semantic = np.zeros(shape, np.uint8)
        image = np.zeros((*shape, 3), np.uint8)
        surfaces = [
            (2, 0., 1, "floor", (127,139,141)), (2, 5., 2, "ceiling", (176,188,191)),
            (1, 16., 3, "wall", (174,184,184)), (0,-7., 4, "wall", (166,178,181)),
            (0, 7., 5, "wall", (159,173,176)), (1,-2., 6, "wall", (168,177,183)),
        ]
        for axis, coord, number, kind, base in surfaces:
            direction = rays[..., axis]
            distance = np.full(shape, np.inf, np.float32)
            np.divide(coord-origin[axis], direction, out=distance, where=np.abs(direction)>1e-7)
            hit = (distance > .02) & (distance < depth)
            if np.any(hit):
                depth[hit] = distance[hit]
                instance[hit] = number
                semantic[hit] = SEMANTIC_IDS[kind]
        for axis, coord, number, kind, base in surfaces:
            hit = instance == number
            if np.any(hit):
                normal = np.zeros(3, np.float32)
                normal[axis] = np.sign(origin[axis] - coord)
                pos = origin + rays[hit]*depth[hit, None]
                image[hit] = _surface_color(kind, pos, normal, base, texture)
        return image, depth, instance, semantic

    def _roi(self, center, half, basis, origin, yaw):
        # Project enclosing OBB corners to get a conservative raster bound.
        signs = np.array([[-1,-1,-1], [-1,-1,1], [-1,1,-1], [-1,1,1],
                          [1,-1,-1], [1,-1,1], [1,1,-1], [1,1,1]], np.float32)
        rot = self._rotation(yaw)
        cam = (center - origin + (half * signs) @ rot.T) @ basis.T
        if cam[:, 2].max() <= .02:
            return None
        if cam[:, 2].min() <= .02:
            return np.s_[:, :]
        uv = self.f*cam[:, :2] / cam[:, 2:] + [self.cx, self.cy]
        x0, y0 = np.maximum(0, np.floor(uv.min(axis=0)-1).astype(int))
        x1, y1 = np.minimum([self.width, self.height], np.ceil(uv.max(axis=0)+2).astype(int))
        return np.s_[y0:y1, x0:x1] if x1 > x0 and y1 > y0 else None

    @staticmethod
    def _rotation(yaw):
        c,s = math.cos(yaw), math.sin(yaw)
        return np.array([[c,-s,0],[s,c,0],[0,0,1]], np.float32)

    def _draw(self, view, buffers, center, size, number, kind, color, texture,
              yaw=0., ellipsoid=False):
        origin, basis, rays = view
        img, depth, instance, semantic = buffers
        center = np.asarray(center, np.float32)
        half = np.asarray(size, np.float32)*.5
        region = self._roi(center, half, basis, origin, yaw)
        if region is None:
            return
        rot = self._rotation(yaw)
        local_eye = (origin - center) @ rot
        world_rays = rays[region]
        local_rays = world_rays @ rot
        if ellipsoid:
            eye = local_eye / half
            ray = local_rays / half
            a = (ray*ray).sum(axis=2)
            b = ray @ eye
            disc = b*b - a*(eye@eye-1)
            distance = (-b-np.sqrt(np.maximum(disc, 0))) / a
            hit = disc >= 0.
        else:
            parallel = np.abs(local_rays) < 1e-7
            safe = np.where(parallel, 1., local_rays)
            t0 = (-half-local_eye) / safe
            t1 = (half-local_eye) / safe
            near = np.where(parallel, -np.inf, np.minimum(t0, t1))
            far = np.where(parallel, np.inf, np.maximum(t0, t1))
            distance = np.max(near, axis=2)
            hit = ((distance <= np.min(far, axis=2)) &
                   ~np.any(parallel & (np.abs(local_eye)>half), axis=2))
        hit &= (distance > .02) & (distance < depth[region])
        if not np.any(hit):
            return
        z = distance[hit]
        points = origin + world_rays[hit] * z[:, None]
        local = (points - center) @ rot
        if ellipsoid:
            normal = local / (half*half)
            normal /= np.maximum(1e-8, np.linalg.norm(normal, axis=1, keepdims=True))
        else:
            axis = np.argmax(np.abs(local / half), axis=1)
            normal = np.zeros_like(local)
            indices = np.arange(axis.size)
            normal[indices, axis] = np.sign(local[indices, axis])
        img[region][hit] = _surface_color(kind, points, normal @ rot.T, color, texture)
        depth[region][hit] = z
        instance[region][hit] = number
        semantic[region][hit] = SEMANTIC_IDS[kind]

    def _vehicle(self, view, layer, t, center, yaw, target_type, kind):
        rotation = self._rotation(yaw)
        number = TARGET_ID if kind == "target" else DISTRACTOR_ID

        def part(offset, size, color, angle=0., curved=False):
            position = np.array(center) + rotation @ offset
            self._draw(view, layer, position, size, number, kind, color, "plain",
                       yaw+angle, curved)

        dark = (45,48,49)
        shell = (118,136,139) if kind == "target" else (123,129,152)
        if target_type == "mannequin":
            # A rigid display mannequin translated on the floor. Origin is near
            # its waist, with neutral, symmetrical legs and articulated arms.
            skin = (164, 181, 193) if kind == "target" else (146, 169, 185)
            suit = (94, 121, 143) if kind == "target" else (123, 119, 147)
            part((0,0,.65), (.215,.205,.275), skin, curved=True)
            part((0,0,.50), (.115,.125,.15), skin, curved=True)
            part((0,0,.27), (.39,.24,.48), suit, curved=True)
            part((0,0,-.005), (.31,.22,.22), suit, curved=True)
            for side in (-1,1):
                part((side*.215,0,.27), (.115,.14,.37), suit, curved=True)
                part((side*.238,-.025,.005), (.09,.11,.28), skin, curved=True)
                part((side*.235,-.025,-.165), (.085,.10,.135), skin, curved=True)
                part((side*.096,0,-.27), (.15,.19,.42), shell, curved=True)
                part((side*.105,.012,-.60), (.112,.145,.37), shell, curved=True)
                part((side*.105,-.032,-.805), (.13,.22,.15), dark, curved=True)
            return
        if target_type == "cart":
            part((0,0,0), (.84,.54,.42), shell)
            part((-.13,0,.24), (.36,.38,.20), (89,106,117))
            for x in (-.28,.28):
                for y in (-.26,.26):
                    part((x,y,-.25), (.30,.12,.30), dark, curved=True)
            return
        part((0,0,0), (.40,.28,.21), shell, curved=True)
        part((0,-.10,-.11), (.14,.16,.12), dark, curved=True)
        for x in (-.26,.26):
            for y in (-.19,.19):
                arm = math.atan2(y,x)
                part((x*.52,y*.52,.03), (.34,.055,.055), dark, arm)
                part((x,y,.07), (.09,.09,.10), shell, curved=True)
                angle = 35*t + 2*x - 3*y
                part((x,y,.125), (.32,.065,.024), dark, angle, curved=True)

    def render(self, t, *, motion="crossing", camera="fixed", distractor=False,
               texture="normal", target_type="drone", target_present=True, target_y_offset_m=0.0):
        """Return clean BGR, axis depth, labels and the in-image amodal silhouette."""
        if texture not in ("normal","plain") or not math.isfinite(t):
            raise ValueError("Invalid texture preset or timestamp.")
        view = self._view(t, camera)
        origin, basis, rays = view
        buffers = self._room(origin, rays, texture)
        for center, size, number, kind, color in self.objects:
            self._draw(view, buffers, center, size, number, kind, color, texture)
        center, yaw = self._target_pose(t, motion, target_type)
        center[1] += target_y_offset_m
        if distractor:
            other = [-center[0]+.24, 9.4, center[2]-.04 if target_type=="drone" else center[2]]
            self._vehicle(view, buffers, t, other, -.3, target_type, "distractor")
        image, depth, ids, semantics = buffers
        obj = (np.zeros_like(image), np.full_like(depth,np.inf),
               np.zeros_like(ids), np.zeros_like(semantics))
        if target_present:
            self._vehicle(view, obj, t, center, yaw, target_type, "target")
        amodal = obj[2] == TARGET_ID
        visible = amodal & (obj[1] < depth)
        for buf, overlay in zip(buffers, obj):
            buf[visible] = overlay[visible]
        p = basis @ (np.asarray(center)-origin)
        projected = ([float(self.f*p[0]/p[2]+self.cx),float(self.f*p[1]/p[2]+self.cy)]
                     if target_present and p[2] > .02 else None)
        total, seen = int(amodal.sum()), int(visible.sum())
        meta = {
            "camera_xyz_m": origin.tolist(), "world_to_camera_rotation": basis.tolist(),
            "intrinsics": {"fx": self.f, "fy": self.f, "cx": self.cx, "cy": self.cy},
            "target_xyz_m": center if target_present else None,
            "target_center_uv": projected,
            "target_depth_m": float(p[2]) if target_present else None,
            "target_type": target_type, "target_present": target_present,
            "target_visible_bbox_xywh": _bounds(visible),
            "target_in_frame_amodal_bbox_xywh": _bounds(amodal),
            "target_visible_fraction_in_frame": seen/total if total else None,
        }
        return {"bgr": image, "depth_m": depth, "instance": ids, "semantic": semantics,
                "target_amodal": amodal, "meta": meta}


if __name__ == "__main__":
    import argparse
    import cv2

    parser = argparse.ArgumentParser(description="Render one clean frame for inspection.")
    parser.add_argument("output", type=Path)
    parser.add_argument("--time", type=float, default=1.)
    args = parser.parse_args()
    result = IndoorScene().render(args.time)
    if not cv2.imwrite(str(args.output), result["bgr"]):
        raise SystemExit("Could not write image.")
    print(result["meta"])
