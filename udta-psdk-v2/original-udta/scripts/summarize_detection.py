#!/usr/bin/env python3
"""Create a compact detector/association comparison artifact for the report."""
import json
from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt

ROOT = Path(__file__).resolve().parents[1]
DET = ROOT / "results" / "detection"


def rf_test():
    """Read the held-out DUT test split, not the per-epoch validation split."""
    results = json.loads((DET / "rfdetr_nano" / "results.json").read_text())
    m = results["class_map"]["test"][-1]
    rows = [json.loads(line) for line in (DET / "rfdetr_nano" / "log.txt").read_text().splitlines() if line.strip()]
    best = max(rows, key=lambda x: x["ema_test_results_json"]["class_map"][-1]["map@50:95"])
    return {"precision": m["precision"], "recall": m["recall"], "map50": m["map@50"],
            "map": m["map@50:95"], "best_validation_epoch": best["epoch"] + 1}


data = {
    "YOLO11n": {"precision": .924, "recall": .812, "map50": .880, "map": .532,
                 "latency_ms": 1.4, "input": 640, "epochs": 10},
    "YOLO26n-P2": {"precision": .934, "recall": .839, "map50": .904, "map": .522,
                    "latency_ms": 2.3, "input": 640, "epochs": 10},
    "RF-DETR Nano": {**rf_test(), "latency_ms": None, "input": 384, "epochs": 10},
}
lat = DET / "rfdetr_latency.json"
if lat.exists():
    data["RF-DETR Nano"]["latency_ms"] = json.loads(lat.read_text())["median_ms"]
(DET / "summary.json").write_text(json.dumps(data, indent=2, ensure_ascii=False))

names = list(data)
fig, ax = plt.subplots(figsize=(10.5, 4.7))
x = range(len(names)); width = .19
for k, (field, label, color) in enumerate([
    ("precision", "Precision", "#2563eb"), ("recall", "Recall", "#0d9488"),
    ("map50", "mAP50", "#d97706"), ("map", "mAP50–95", "#7c3aed")]):
    ax.bar([i+(k-1.5)*width for i in x], [data[n][field] for n in names], width, label=label, color=color)
ax.set_xticks(list(x), names); ax.set_ylim(0, 1); ax.set_ylabel("DUT test metric")
ax.set_title("Detector pilot comparison | original DUT split | 10-epoch fine-tune")
ax.grid(axis="y", alpha=.25); ax.legend(ncol=4, loc="lower center")
fig.tight_layout(); fig.savefig(DET / "comparison.png", dpi=180); plt.close(fig)

assoc_rows = json.loads((ROOT / "results" / "association" / "summary.json").read_text())
assoc = {row["method"]: row for row in assoc_rows}
methods = list(assoc)
fig, axs = plt.subplots(1, 2, figsize=(10.5, 4.2))
axs[0].bar(methods, [assoc[m]["identity_accuracy"] for m in methods], color=["#64748b", "#0d9488", "#2563eb"])
axs[0].set_ylim(0, 1); axs[0].set_ylabel("Leader identity accuracy"); axs[0].grid(axis="y", alpha=.25)
axs[1].bar(methods, [assoc[m]["id_switches_per_run"] for m in methods], color=["#64748b", "#0d9488", "#2563eb"])
axs[1].set_ylabel("ID switches / run (lower better)"); axs[1].grid(axis="y", alpha=.25)
fig.suptitle("Association Monte Carlo | source labels hidden from selector")
fig.tight_layout(); out = ROOT / "results" / "association" / "comparison.png"; fig.savefig(out, dpi=180); plt.close(fig)
print(json.dumps(data, indent=2, ensure_ascii=False))
