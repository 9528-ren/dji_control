#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Extract yolov5s.pt -> tensorrtx .wts using numpy only (no torch).

Why this works: a modern .pt is a zip. archive/data/<n> are RAW little-endian
float buffers; archive/data.pkl only describes (storage_key, offset, shape,
stride) per tensor. We stub the torch classes referenced by the pickle so
unpickling yields plain metadata, then read the raw buffers with numpy.

Critical detail from the official gen_wts.py: anchors must be converted from
grid units to PIXEL units (multiply by stride) before writing, otherwise the
TensorRT yololayer decodes boxes at the wrong scale.
"""
import io
import os
import pickle
import struct
import sys
import zipfile

import numpy as np

SRC = "/mnt/d/soft/yolov5s.pt"
OUT = "/mnt/d/AndroidDev/refactor/yolov5s.wts"

# ---- torch stand-ins -------------------------------------------------------
# These must be real types: pickle's NEWOBJ opcode requires a type, not a
# callable object. We only need them to carry constructor args.

class TorchStorage:
    """Stand-in for torch.FloatStorage etc. persistent_load gives us the key."""
    def __init__(self, *args, **kwargs):
        self.args = args


def _rebuild_tensor_v2(storage, storage_offset, size, stride,
                       requires_grad=False, backward_hooks=None, metadata=None):
    return {
        "__tensor__": True,
        "storage": storage,
        "offset": int(storage_offset),
        "shape": tuple(int(x) for x in size),
        "stride": tuple(int(x) for x in stride),
    }


def _rebuild_parameter(data, requires_grad=True, backward_hooks=None):
    return data


class _AnyType:
    """Generic placeholder for torch model classes we don't need to execute."""
    def __init__(self, *args, **kwargs):
        self._args = args
        self._kwargs = kwargs
        self.__dict__.update(kwargs)

    def __setstate__(self, state):
        if isinstance(state, dict):
            self.__dict__.update(state)

    def __call__(self, *a, **k):
        return None


class _OrderedDictType(dict):
    pass


def _make_stub(fullname):
    return type("Stub_" + fullname.replace(".", "_"), (_AnyType,), {})


class PtUnpickler(pickle.Unpickler):
    def find_class(self, module, name):
        full = module + "." + name
        if name == "_rebuild_tensor_v2":
            return _rebuild_tensor_v2
        if name == "_rebuild_parameter":
            return _rebuild_parameter
        if name == "_rebuild_sparse_tensor":
            return _rebuild_tensor_v2
        if module == "collections" and name == "OrderedDict":
            from collections import OrderedDict
            return OrderedDict
        if module.startswith("torch"):
            return _make_stub(full)
        try:
            return super().find_class(module, name)
        except Exception:
            return _make_stub(full)

    def persistent_load(self, pid):
        # pid = ('storage', storage_type, key, location, numel)
        if isinstance(pid, tuple) and len(pid) >= 5 and pid[0] == "storage":
            return {"__storage__": True, "key": str(pid[2]), "numel": int(pid[4])}
        return {"__storage_unknown__": True, "pid": repr(pid)}


def walk_tensors(obj, prefix, out, seen):
    """Collect {name: tensor_meta} from nested stub objects/dicts/lists."""
    if id(obj) in seen:
        return
    seen.add(id(obj))
    if isinstance(obj, dict):
        if obj.get("__tensor__"):
            out[prefix] = obj
            return
        for k, v in obj.items():
            if isinstance(k, str):
                walk_tensors(v, (prefix + "." + k) if prefix else k, out, seen)
    elif isinstance(obj, (list, tuple)):
        for i, v in enumerate(obj):
            walk_tensors(v, "%s.%d" % (prefix, i), out, seen)
    elif hasattr(obj, "__dict__"):
        for k, v in vars(obj).items():
            if isinstance(k, str) and not k.startswith("_args"):
                walk_tensors(v, (prefix + "." + k) if prefix else k, out, seen)


def main():
    if not os.path.isfile(SRC):
        print("  FAIL: missing", SRC)
        return 1
    z = zipfile.ZipFile(SRC)
    raw = z.read("archive/data.pkl")
    obj = PtUnpickler(io.BytesIO(raw)).load()
    print("  unpickle OK, top type=%s" % type(obj).__name__)
    if isinstance(obj, dict):
        print("  top keys=%s" % list(obj.keys())[:8])

    tensors = {}
    walk_tensors(obj, "", tensors, set())
    print("  tensors found=%d" % len(tensors))
    if not tensors:
        print("  FAIL: no tensors extracted")
        return 2

    # keep only model.* (drop ema/updates/optimizer state)
    model_keys = [k for k in tensors if k.startswith("model.")]
    print("  model.* tensors=%d" % len(model_keys))
    for k in sorted(model_keys)[:6]:
        print("    %-52s shape=%s" % (k, tensors[k]["shape"]))
    print("    ...")
    for k in sorted(model_keys)[-4:]:
        print("    %-52s shape=%s" % (k, tensors[k]["shape"]))

    # ---- read raw storage and materialize numpy arrays ----
    def load(meta):
        st = meta["storage"]
        key = st["key"] if isinstance(st, dict) else None
        if key is None:
            raise RuntimeError("no storage key")
        buf = z.read("archive/data/" + key)
        n = 1
        for d in meta["shape"]:
            n *= d
        off = meta["offset"]
        # dtype must be inferred from the storage byte size, NOT assumed f4:
        # yolov5s.pt ships half-precision weights, so reading as float32 yields
        # exactly half the expected element count (the symptom we hit).
        # numel from persistent_load tells us the true element count.
        numel = st.get("numel", 0)
        if numel > 0 and len(buf) == numel * 2:
            dt = "<f2"
        elif numel > 0 and len(buf) == numel * 4:
            dt = "<f4"
        elif len(buf) == n * 2:
            dt = "<f2"
        elif len(buf) == n * 4:
            dt = "<f4"
        elif len(buf) % 4 == 0 and len(buf) // 4 >= off + n:
            dt = "<f4"
        elif len(buf) % 2 == 0:
            dt = "<f2"
        else:
            raise RuntimeError("cannot infer dtype for %s (%d bytes, n=%d)"
                               % (key, len(buf), n))
        a = np.frombuffer(buf, dtype=dt)
        seg = a[off:off + n]
        if seg.size != n:
            raise RuntimeError("storage too small: %s need %d got %d (dt=%s)"
                               % (key, n, seg.size, dt))
        return seg.reshape(meta["shape"]).astype(np.float32)

    def canon(name):
        """Stub path -> tensorrtx key.

        Our unpickler stubs nn.Module, so paths look like
          model._modules.model._modules.0._modules.conv._parameters.weight
        tensorrtx expects the real state_dict key:
          model.0.conv.weight
        Strip the _modules/_parameters/_buffers segments and the duplicated
        leading 'model.model'.
        """
        parts = [p for p in name.split(".")
                 if p not in ("_modules", "_parameters", "_buffers")]
        # drop leading duplicate 'model'
        while len(parts) >= 2 and parts[0] == "model" and parts[1] == "model":
            parts.pop(1)
        return ".".join(parts)

    arrays = {}
    failed = 0
    for k in model_keys:
        try:
            arrays[canon(k)] = load(tensors[k])
        except Exception as e:
            failed += 1
            if failed <= 5:
                print("  SKIP %s: %s" % (k, e))
    print("  materialized=%d failed=%d" % (len(arrays), failed))
    print("  sample canonical keys:")
    for k in sorted(arrays.keys())[:5]:
        print("    %-40s %s" % (k, arrays[k].shape))

    # ---- anchor conversion (grid -> pixel), mirrors official gen_wts.py ----
    anchor_keys = [k for k in arrays
                   if "anchors" in k and "anchor_grid" not in k]
    stride_key = next((k for k in arrays if k.endswith(".stride")), None)
    print("  anchor keys=%s" % anchor_keys)
    print("  stride key=%s" % stride_key)
    if anchor_keys and stride_key is not None:
        strides = arrays[stride_key].reshape(-1)
        print("  strides=%s" % strides.tolist())
        for ak in anchor_keys:
            a = arrays[ak]
            if a.ndim == 3 and a.shape[0] == len(strides):
                pix = a.copy()
                for i in range(len(strides)):
                    pix[i] *= float(strides[i])
                arrays[ak] = pix
                print("  converted %s to pixel units, max=%.2f"
                      % (ak, float(pix.max())))
            else:
                print("  WARN: unexpected anchor shape %s" % (a.shape,))

    # ---- write .wts: <count>\n then "<name> <len> <hex floats...>\n" ----
    with open(OUT, "w") as f:
        f.write("%d\n" % len(arrays))
        for k in sorted(arrays.keys()):
            v = arrays[k].reshape(-1)
            f.write("%s %d" % (k, v.size))
            for x in v:
                f.write(" %s" % struct.pack(">f", float(x)).hex())
            f.write("\n")
    print("  wrote %s (%d bytes)" % (OUT, os.path.getsize(OUT)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
