#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Sanity-check extracted weights: compare model vs ema, look for anomalies.

Symptom: engine built OK and anchors are pixel-scale, but inference labels are
wrong (a person scene -> 'clock' 0.84). That points at weight content/ordering,
not at the engine build.
"""
import io
import pickle
import sys
import zipfile

import numpy as np

sys.path.insert(0, "/mnt/d/AndroidDev/refactor")
import pt2wts as M

z = zipfile.ZipFile(M.SRC)
obj = M.PtUnpickler(io.BytesIO(z.read("archive/data.pkl"))).load()

print("=== top-level keys ===")
print(" ", list(obj.keys()))

for branch in ("model", "ema"):
    if branch not in obj:
        print("  %s: absent" % branch)
        continue
    t = {}
    M.walk_tensors(obj[branch], branch, t, set())
    print("  %s: %d tensors" % (branch, len(t)))

# focus on the detect head: its conv weights decide class scores
t = {}
M.walk_tensors(obj, "", t, set())
head = [k for k in t if ".24." in k and k.endswith("weight") and "bn" not in k]
print("")
print("=== detect head conv weights ===")
for k in sorted(head):
    meta = t[k]
    st = meta["storage"]
    buf = z.read("archive/data/" + st["key"])
    n = 1
    for d in meta["shape"]:
        n *= d
    numel = st.get("numel", 0)
    dt = "<f2" if (numel > 0 and len(buf) == numel * 2) else "<f4"
    a = np.frombuffer(buf, dtype=dt)[meta["offset"]:meta["offset"] + n]
    a = a.astype(np.float32)
    print("  %-70s shape=%s dt=%s min=%.4f max=%.4f mean=%.4f"
          % (k.replace("model._modules.model._modules.", ""), meta["shape"],
             dt, a.min(), a.max(), a.mean()))

# Check the FIRST conv (should be a normal-looking 32x3x6x6 kernel)
k0 = next((k for k in t if k.endswith(".0._modules.conv._parameters.weight")), None)
if k0:
    meta = t[k0]
    st = meta["storage"]
    buf = z.read("archive/data/" + st["key"])
    n = 1
    for d in meta["shape"]:
        n *= d
    numel = st.get("numel", 0)
    print("")
    print("=== first conv sanity ===")
    print("  storage bytes=%d numel=%d shape=%s -> bytes/elem=%.2f"
          % (len(buf), numel, meta["shape"], len(buf) / max(numel, 1)))
    for dt in ("<f2", "<f4"):
        a = np.frombuffer(buf, dtype=dt)
        seg = a[meta["offset"]:meta["offset"] + n]
        if seg.size == n:
            f = seg.astype(np.float32)
            print("  as %s: min=%.4f max=%.4f mean=%.4f std=%.4f"
                  % (dt, f.min(), f.max(), f.mean(), f.std()))

print("")
print("SANITY_DONE")
