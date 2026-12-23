#!/usr/bin/env python3
"""Benchmark leader identity association under multi-UAV crossings.

This is an association-level Monte Carlo simulation. Candidate boxes are noisy
detections and the algorithms never receive the hidden source label; it is used
only to score identity accuracy and switches.
"""
from __future__ import annotations

import csv
import json
import math
import time
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "results" / "association"
METHODS = ("geometry", "motion", "fusion")


def cosine_distance(a: np.ndarray, b: np.ndarray) -> float:
    return 1.0 - float(np.dot(a, b) / max(1e-9, np.linalg.norm(a) * np.linalg.norm(b)))


def select(method, candidates, prior, predicted, reference, last_scale):
    best = None
    best_cost = 1e9
    for c in candidates:
        center = c["center"]
        geom = np.linalg.norm(center - prior) / 80.0
        motion = np.linalg.norm(center - predicted) / 70.0
        scale = abs(math.log(max(1e-3, c["scale"] / max(1e-3, last_scale))))
        appearance = cosine_distance(c["appearance"], reference)
        if method == "geometry":
            cost = geom
        elif method == "motion":
            cost = 0.55 * geom + 0.45 * motion + 0.10 * scale
        else:
            # Shared-state geometry remains primary; motion, appearance and scale
            # disambiguate crossings instead of being allowed to override it.
            cost = 0.50 * geom + 0.05 * motion + 0.40 * appearance + 0.05 * scale
        cost += 0.08 * (1.0 - c["score"])
        if cost < best_cost:
            best_cost, best = cost, c
    threshold = {"geometry": 0.95, "motion": 1.05, "fusion": 0.90}[method]
    return best if best is not None and best_cost < threshold else None


def run_one(method: str, seed: int, frames: int = 180):
    rng = np.random.default_rng(seed)
    leader_app = rng.normal(size=16); leader_app /= np.linalg.norm(leader_app)
    orth = rng.normal(size=16); orth -= orth.dot(leader_app) * leader_app; orth /= np.linalg.norm(orth)
    orth2 = rng.normal(size=16); orth2 -= orth2.dot(leader_app) * leader_app; orth2 /= np.linalg.norm(orth2)
    other_apps = [0.55 * leader_app + math.sqrt(1 - 0.55**2) * orth, orth2]
    reference = leader_app + rng.normal(0, 0.02, 16)
    last = np.array([320.0, 180.0])
    velocity = np.zeros(2)
    last_scale = 1.0
    last_source = None
    correct = accepted = switches = misses = 0
    latency = []
    for k in range(frames):
        t = k / 12.0
        true = np.array([320 + 105 * math.sin(0.38 * t), 178 + 32 * math.sin(0.73 * t)])
        prior = true + rng.normal(0, 18 + (12 if 6 < t < 9 else 0), 2)
        candidates = []
        occluded = 6.2 < t < 7.1
        if not occluded and rng.random() < 0.84:
            candidates.append({"source": "leader", "center": true + rng.normal(0, 5, 2),
                "scale": 1 + rng.normal(0, .07), "score": rng.uniform(.45, .95),
                "appearance": leader_app + rng.normal(0, .08, 16)})
        # Two similar UAVs cross the shared-state projection around the hard interval.
        for j in range(2):
            phase = 0.8 + j * 1.7
            other = np.array([320 + 110 * math.sin(0.38 * t + phase), 180 + (j * 2 - 1) * 38 * math.cos(.45 * t)])
            candidates.append({"source": f"other{j}", "center": other + rng.normal(0, 5, 2),
                "scale": .95 + rng.normal(0, .08), "score": rng.uniform(.35, .92),
                "appearance": other_apps[j] + rng.normal(0, .08, 16)})
        if rng.random() < .12:
            candidates.append({"source": "false", "center": rng.uniform([0, 0], [640, 360]),
                "scale": rng.uniform(.5, 1.6), "score": rng.uniform(.2, .6),
                "appearance": rng.normal(0, 1, 16)})

        predicted = last + velocity
        start = time.perf_counter_ns()
        chosen = select(method, candidates, prior, predicted, reference, last_scale)
        latency.append((time.perf_counter_ns() - start) / 1e6)
        if chosen is None:
            misses += 1
            velocity *= .8
            continue
        accepted += 1
        correct += chosen["source"] == "leader"
        if last_source is not None and chosen["source"] != last_source:
            switches += 1
        new = chosen["center"]
        velocity = .65 * velocity + .35 * (new - last)
        last = new
        last_scale = chosen["scale"]
        last_source = chosen["source"]
    return {
        "method": method,
        "seed": seed,
        "identity_accuracy": correct / max(1, accepted),
        "accepted_rate": accepted / frames,
        "id_switches": switches,
        "misses": misses,
        "latency_ms": float(np.mean(latency)),
    }


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    rows = [run_one(method, seed) for method in METHODS for seed in range(60)]
    with (OUT / "runs.csv").open("w", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=rows[0].keys())
        writer.writeheader(); writer.writerows(rows)
    summary = []
    for method in METHODS:
        group = [r for r in rows if r["method"] == method]
        summary.append({
            "method": method,
            "identity_accuracy": float(np.mean([r["identity_accuracy"] for r in group])),
            "accepted_rate": float(np.mean([r["accepted_rate"] for r in group])),
            "id_switches_per_run": float(np.mean([r["id_switches"] for r in group])),
            "latency_ms": float(np.mean([r["latency_ms"] for r in group])),
        })
    (OUT / "summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
