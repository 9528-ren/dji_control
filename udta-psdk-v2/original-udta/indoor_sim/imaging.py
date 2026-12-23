"""Controlled camera perturbations for the offline indoor perception benchmark.

Input and output are H×W×3 uint8 in identical channel order. For radiometric
operations we interpret the renderer's output as approximate sRGB. Illumination,
sensor white level and reference electron counts are synthetic and uncalibrated.

clean          Identity, including the exact input pixel values.
low_light      Reduced incident light, shot noise, read noise and sensor gain.
glare          Reduced foreground exposure and local saturated glare around a lamp.
led_banding    Sinusoidal illumination integrated over each rolling-shutter row.
light_transition  A dim interval with exponential autoexposure gain response.
motion_blur    Approximate constant image-plane smear over the exposure window.
combined       Low light, sensor noise, glare, LED banding and camera smear.

The optional light_xy is (x, y) in normalized image coordinates; use a projected
scene lamp for a world-fixed source. Without it the synthetic source is fixed
on the image. Optional motion_px is a signed (dx, dy) smear displacement over
one exposure, not a velocity. The centered convolution is a camera-motion proxy
across the whole frame, including the background; labels correspond to the
exposure midpoint. It does not render object-specific blur or rolling geometry.

Random draws are keyed by (seed, frame_index), so skipping, reordering or
parallelizing frames does not change any individual frame. t_s uses seconds
from the beginning of the clip. See CameraEffects for override parameter names.
"""
from dataclasses import dataclass, replace
from math import ceil, exp, isfinite
from typing import Tuple

import cv2
import numpy as np


@dataclass(frozen=True)
class CameraEffects:
    # Multipliers applied to incident light and the sensor readout, respectively.
    illumination: float = 1.0
    gain: float = 1.0
    # Electrons for unit linear input. Zero disables sensor noise.
    full_well_e: float = 0.0
    read_noise_e: float = 0.0
    # Intensity in sensor white-level units and radius as a fraction of image height.
    glare_strength: float = 0.0
    glare_radius: float = 0.12
    # Frequency of optical modulation (not necessarily the mains frequency).
    led_depth: float = 0.0
    led_hz: float = 100.0
    readout_s: float = 0.018
    exposure_s: float = 0.003
    # Illuminance step at dim_start_s, restored at dim_end_s.
    dim_factor: float = 1.0
    dim_start_s: float = 1.0
    dim_end_s: float = 3.0
    ae_tau_s: float = 0.55
    ae_gain_limit: float = 3.0
    motion_px: Tuple[float, float] = (0.0, 0.0)

    def __post_init__(self):
        numeric = (v for k, v in vars(self).items() if k != "motion_px")
        if not all(isfinite(value) and value >= 0 for value in numeric):
            raise ValueError("Camera effect settings must be finite and nonnegative.")
        if not (0 < self.dim_factor <= 1 and self.dim_start_s < self.dim_end_s):
            raise ValueError("A dim interval requires positive duration and dim_factor in (0, 1].")
        if min(self.glare_radius, self.exposure_s, self.ae_tau_s, self.gain) <= 0:
            raise ValueError("Glare radius, exposure time, AE time constant and gain must be positive.")
        if self.led_depth > 1 or self.ae_gain_limit < 1:
            raise ValueError("LED depth must be <= 1 and the AE gain limit must be >= 1.")
        if self.read_noise_e and not self.full_well_e:
            raise ValueError("Read noise requires a positive reference full-well capacity.")
        if len(self.motion_px) != 2 or not all(isfinite(v) and abs(v) <= 128 for v in self.motion_px):
            raise ValueError("motion_px must have two finite components of at most 128 px each.")


PRESETS = {
    "clean": CameraEffects(),
    "low_light": CameraEffects(illumination=0.10, gain=1.6, full_well_e=1800, read_noise_e=3.0),
    "glare": CameraEffects(illumination=0.55, glare_strength=2.1),
    "led_banding": CameraEffects(led_depth=0.80),
    "light_transition": CameraEffects(dim_factor=0.16),
    "motion_blur": CameraEffects(motion_px=(9.0, 2.0)),
    "combined": CameraEffects(illumination=0.16, gain=1.5, full_well_e=1800, read_noise_e=3.0,
                              glare_strength=1.6, led_depth=0.65, motion_px=(6.0, 1.5)),
}

_u = np.arange(256, dtype=np.float32) / 255
_TO_LINEAR = np.where(_u <= 0.04045, _u / 12.92, ((_u + 0.055) / 1.055) ** 2.4)


def _light_step(t, settings):
    """Return relative scene illuminance and automatic exposure gain."""
    if settings.dim_factor == 1 or t < settings.dim_start_s:
        return 1.0, 1.0
    desired = min(1.0 / settings.dim_factor, settings.ae_gain_limit)
    dim_time = min(t, settings.dim_end_s) - settings.dim_start_s
    gain = desired + (1.0 - desired) * exp(-dim_time / settings.ae_tau_s)
    if t < settings.dim_end_s:
        return settings.dim_factor, gain
    return 1.0, 1.0 + (gain - 1.0) * exp(-(t - settings.dim_end_s) / settings.ae_tau_s)


def _motion_kernel(dx, dy):
    """Sample a centered straight-line point-spread function with bilinear weights."""
    radius_x, radius_y = ceil(abs(dx) / 2), ceil(abs(dy) / 2)
    kernel = np.zeros((2 * radius_y + 1, 2 * radius_x + 1), dtype=np.float32)
    t = np.linspace(-0.5, 0.5, max(3, 4 * max(radius_x, radius_y) + 1))
    x, y = radius_x + dx * t, radius_y + dy * t
    xi, yi = np.floor(x).astype(int), np.floor(y).astype(int)
    for row, wy in ((yi, 1 - (y - yi)), (yi + 1, y - yi)):
        for col, wx in ((xi, 1 - (x - xi)), (xi + 1, x - xi)):
            np.add.at(kernel, (row.clip(0, 2 * radius_y), col.clip(0, 2 * radius_x)), wy * wx)
    return kernel / kernel.sum()


def apply_imaging(image, preset="clean", *, t_s, seed=0, frame_index=0, light_xy=None,
                  motion_px=None, overrides=None):
    """Apply a named calibration fixture and return a new uint8 array."""
    if image.dtype != np.uint8 or image.ndim != 3 or image.shape[2] != 3 or min(image.shape) < 1:
        raise ValueError("image must be a non-empty uint8 H×W×3 array.")
    if not isfinite(t_s) or t_s < 0:
        raise ValueError("t_s must be a finite nonnegative timestamp.")
    if not isinstance(seed, (int, np.integer)) or seed < 0:
        raise ValueError("seed must be a nonnegative integer.")
    if not isinstance(frame_index, (int, np.integer)) or frame_index < 0:
        raise ValueError("frame_index must be a nonnegative integer.")
    if preset not in PRESETS:
        raise ValueError(f"Unknown imaging preset {preset!r}. Options: {', '.join(PRESETS)}")
    params = dict(overrides or {})
    if motion_px is not None:
        params["motion_px"] = tuple(motion_px)
    settings = replace(PRESETS[preset], **params) if params else PRESETS[preset]
    if settings == PRESETS["clean"]:
        return image.copy()
    h, w = image.shape[:2]
    light, exposure_gain = _light_step(t_s, settings)
    sensor = _TO_LINEAR[image] * (light * settings.illumination)
    if settings.led_depth:
        # Rows integrate the sinusoid over the exposure window. Multiples of a
        # modulation period remove the bands in this ideal continuous model.
        center_time = t_s + settings.readout_s * (np.arange(h) + 0.5) / h
        amplitude = settings.led_depth * np.sinc(settings.led_hz * settings.exposure_s)
        modulation = 1.0 + amplitude * np.sin(2.0 * np.pi * settings.led_hz * center_time)
        sensor *= modulation.astype(np.float32)[:, None, None]
    if settings.glare_strength:
        x, y = (0.70, 0.32) if light_xy is None else light_xy
        if not (isfinite(x) and isfinite(y)):
            raise ValueError("light_xy must contain finite image coordinates.")
        rows, cols = np.ogrid[:h, :w]
        r2 = ((cols - x*(w-1))**2 + (rows - y*(h-1))**2) / (h*settings.glare_radius)**2
        # A clipped bright core plus a broader veiling halo.
        glare = settings.glare_strength * (0.84 * np.exp(-2*r2) + 0.16 * np.exp(-0.22*r2))
        sensor += glare.astype(np.float32)[:, :, None]
    dx, dy = settings.motion_px
    if dx or dy:
        sensor = cv2.filter2D(sensor, -1, _motion_kernel(dx, dy), borderType=cv2.BORDER_REPLICATE)
    if settings.full_well_e:
        rng = np.random.default_rng(np.random.SeedSequence([int(seed), int(frame_index)]))
        electrons = rng.poisson(np.maximum(sensor, 0.0) * settings.full_well_e)
        sensor = np.minimum(electrons, settings.full_well_e).astype(np.float32)
        if settings.read_noise_e:
            sensor += rng.normal(0, settings.read_noise_e, sensor.shape).astype(np.float32)
        sensor /= settings.full_well_e
    sensor = np.clip(sensor * (exposure_gain * settings.gain), 0.0, 1.0)
    srgb = np.where(sensor <= 0.0031308, 12.92*sensor, 1.055 * sensor ** (1/2.4) - 0.055)
    return np.rint(srgb * 255).astype(np.uint8)
