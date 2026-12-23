"""Offline timing audit. Samples logged decisions only, never produces flight commands."""
import argparse
import csv
import json
import math
from collections import Counter
from pathlib import Path


def segments(rows):
    group = []
    for row in rows:
        if row["event"] != "flight_command":
            continue
        d = row["detail"]
        if not d.get("control_mode"):
            if group:
                yield group
                group = []
            continue
        now = row["elapsed_ns"]
        if group and now < group[-1][0]:
            raise ValueError("non-monotonic log")
        group.append((now, d))
    if group:
        yield group


class Snapshot:
    def __init__(self, first):
        self.identity = first.get("track_id"), first["control_mode"]
        self.stopped = False
        self.observed = self.received = 0
        self.reason = "missing"

    def ingest(self, ns, d):
        if (not self.identity[0] or (d.get("track_id"), d.get("control_mode")) != self.identity
                or d.get("authority") != "MSDK" or d.get("rc_mode") != "P"
                or d.get("in_air") is not True or d.get("motors_on") is not True
                or d.get("failsafe") is not False):
            self.stopped = True
        if self.stopped:
            self.reason = "release"
            return False
        obs = d.get("observation_at_ms") or 0
        rx = d.get("visual_packet_received_at_ms") or 0
        if not 0 < obs <= rx <= ns // 1_000_000:
            self.reason = "timestamp"
            return False
        if obs < self.observed or rx < self.received:
            self.reason = "regression"
            return False
        new = obs > self.observed and rx > self.received
        if new:
            self.observed, self.received = obs, rx
        if d.get("controller_decision") != "tracking":
            self.reason = d.get("controller_decision") or "missing"
        elif d.get("world_los_currently_valid") is not True:
            self.reason = "los"
        elif new:
            self.reason = "eligible"
            return True
        return False

    def sample(self, now):
        if self.reason != "eligible":
            return self.reason
        if now - self.observed > 450:
            return "age"
        if now - self.received > 300:
            return "gap"
        return "eligible"


def replay(group):
    state = Snapshot(group[0][1])
    ticks, updates = [], []
    index = 0
    for ns in range(group[0][0], group[-1][0]+1, 50_000_000):
        while index < len(group) and group[index][0] <= ns:
            at, d = group[index]
            if state.ingest(at, d):
                updates.append((at/1e6, at//1_000_000-state.observed))
            index += 1
        now = ns//1_000_000
        ticks.append(((ns-group[0][0])//1_000_000, state.sample(now),
                      now-state.observed if state.observed else None))
    # Include decisions after the last grid point in the input statistics only.
    for at, d in group[index:]:
        if state.ingest(at, d):
            updates.append((at/1e6, at//1_000_000-state.observed))
    return ticks, updates


def p95(values):
    return round(sorted(values)[math.ceil(.95*len(values))-1], 1) if values else None


def gaps(times):
    return [b-a for a, b in zip(times, times[1:])]


def report(rows, output):
    writer = csv.writer(output)
    writer.writerow(["segment", "offset_ms", "reason", "last_timestamp_age_ms"])
    frames = [(r["elapsed_ns"], r["detail"]) for r in rows if r["event"] == "frame"]
    for i, group in enumerate(segments(rows), 1):
        ticks, updates = replay(group)
        writer.writerows((i, *tick) for tick in ticks)
        start, end = group[0][0], group[-1][0]
        reasons = Counter(t[1] for t in ticks)
        print(i, group[0][1]["control_mode"], "commands", len(group),
              "interval_p95_ms", p95(gaps([t/1e6 for t, _ in group])),
              "unique", len(updates), "Hz", round(len(updates)*1e9/(end-start), 2) if end>start else None,
              "age_p95_ms", p95([a for _, a in updates]),
              "gap_p95_ms", p95(gaps([t for t, _ in updates])),
              "velocity_age_p95_ms", p95([d["velocity_age_ms"] for _, d in group
                                          if d.get("velocity_age_ms", -1) >= 0]))
        print("ticks", len(ticks), dict(reasons))
        for mode in ("jpeg", "control_metadata", "native"):
            selected = [d for t, d in frames if start<=t<=end and d.get("preview_transport")==mode]
            if selected:
                print(mode, len(selected), "request_minus_wait_p95_ms",
                      p95([max(0, d["rc_request_ms"]-d.get("board_wait_ms", 0)) for d in selected]),
                      "decode_p95_ms", p95([d["rc_decode_ms"] for d in selected]))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("csv", type=Path)
    args = parser.parse_args()
    with args.log.open() as src, args.csv.open("x", newline="") as dst:
        report(list(map(json.loads, src)), dst)
