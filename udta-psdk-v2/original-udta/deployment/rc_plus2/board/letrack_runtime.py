"""LETrack inference using its exported backbone, maps and history candidates."""

import ctypes
import math

import cv2
import numpy as np


class FixedGraph:
    def __init__(self, file, threads=3, use_cuda=False):
        self.bindings = None
        if file.suffix == ".onnx":
            from deployment.manifold3.tensorrt_detect import onnx_session
            self.session = onnx_session(file, threads=threads, use_cuda=use_cuda)
            return

        import tensorrt as trt
        from deployment.manifold3.tensorrt_detect import Engine
        self.check = Engine.check
        self.cuda = ctypes.CDLL("libcudart.so")
        self.cuda.cudaMalloc.argtypes = [ctypes.POINTER(ctypes.c_void_p), ctypes.c_size_t]
        self.cuda.cudaFree.argtypes = [ctypes.c_void_p]
        self.cuda.cudaMemcpy.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_size_t, ctypes.c_int]
        self.logger = trt.Logger(trt.Logger.WARNING)
        self.runtime = trt.Runtime(self.logger)
        self.engine = self.runtime.deserialize_cuda_engine(file.read_bytes())
        if self.engine is None:
            raise RuntimeError(f"Cannot load engine {file.name}")
        self.context = self.engine.create_execution_context()
        if self.context is None:
            raise RuntimeError(f"Cannot create engine context for {file.name}")
        self.bindings = []
        self.buffers = {}
        try:
            for index in range(self.engine.num_bindings):
                name = self.engine.get_binding_name(index)
                shape = tuple(self.engine.get_binding_shape(index))
                if any(value <= 0 for value in shape):
                    raise ValueError(f"Expected fixed shape for {name}")
                array = np.empty(shape, dtype=trt.nptype(self.engine.get_binding_dtype(index)))
                pointer = ctypes.c_void_p()
                self.check(self.cuda.cudaMalloc(ctypes.byref(pointer), array.nbytes), "cudaMalloc")
                self.bindings.append(pointer)
                self.buffers[name] = (array, pointer, self.engine.binding_is_input(index))
        except Exception:
            self.close()
            raise

    def call(self, inputs):
        if self.bindings is None:
            names = [output.name for output in self.session.get_outputs()]
            return dict(zip(names, self.session.run(names, inputs)))
        outputs = {}
        for name, (array, pointer, is_input) in self.buffers.items():
            if is_input:
                np.copyto(array, inputs[name], casting="unsafe")
                self.check(self.cuda.cudaMemcpy(pointer, array.ctypes.data, array.nbytes, 1), name)
        if not self.context.execute_v2([pointer.value for pointer in self.bindings]):
            raise RuntimeError("Tracker TensorRT execution failed")
        for name, (array, pointer, is_input) in self.buffers.items():
            if not is_input:
                self.check(self.cuda.cudaMemcpy(array.ctypes.data, pointer, array.nbytes, 2), name)
                outputs[name] = array
        return outputs

    def close(self):
        if self.bindings is not None:
            for pointer in self.bindings:
                self.cuda.cudaFree(pointer)
            self.bindings.clear()


def crop(image, box, factor, output_size):
    x, y, w, h = box
    side = math.ceil(math.sqrt(w * h) * factor)
    left, top = round(x + w / 2 - side / 2), round(y + h / 2 - side / 2)
    right, bottom = left + side, top + side
    pl, pt = max(0, -left), max(0, -top)
    pr, pb = max(0, right - image.shape[1] + 1), max(0, bottom - image.shape[0] + 1)
    cropped = image[top + pt:bottom - pb, left + pl:right - pr]
    padded = cv2.copyMakeBorder(cropped, pt, pb, pl, pr, cv2.BORDER_CONSTANT)
    return cv2.resize(padded, (output_size, output_size)), output_size / side


def merge_tokens(memory, candidates):
    left, right = memory[0], candidates[0]
    left_norm = left / np.maximum(np.linalg.norm(left, axis=-1, keepdims=True), 1e-12)
    right_norm = right / np.maximum(np.linalg.norm(right, axis=-1, keepdims=True), 1e-12)
    ordered = np.argsort(-(left_norm @ right_norm.T).ravel(), kind="mergesort")
    used_left, used_right = set(), set()
    for edge in ordered:
        src, dst = divmod(int(edge), len(right))
        if src in used_left or dst in used_right:
            continue
        used_left.add(src)
        used_right.add(dst)
        if len(used_left) == 6:
            break
    keep_left = [i for i in range(len(left)) if i not in used_left]
    keep_right = sorted(used_right)
    return np.concatenate((left[keep_left], right[keep_right]))[None]


class ExportedLETrack:
    def __init__(self, cold, warm, use_cuda=False):
        self.cold = FixedGraph(cold, use_cuda=use_cuda)
        self.warm = FixedGraph(warm, use_cuda=use_cuda)
        window = np.hanning(18)[1:-1]
        self.window = np.outer(window, window)
        self.mean = np.array([.485, .456, .406], dtype=np.float32)[None, :, None, None]
        self.std = np.array([.229, .224, .225], dtype=np.float32)[None, :, None, None]

    def prepare(self, crop_image):
        chw = crop_image[None].transpose(0, 3, 1, 2).astype(np.float32)
        return (chw / 255.0 - self.mean) / self.std

    def initialize(self, image, info):
        self.box = info["init_bbox"]
        patch, _ = crop(image, self.box, 2.0, 128)
        self.template = self.prepare(patch)
        self.memory = None

    def warmup(self):
        image = np.zeros((320, 320, 3), np.uint8)
        self.initialize(image, {"init_bbox": [120, 120, 44, 44]})
        self.track(image)
        self.track(image)

    def track(self, image):
        x, y, w, h = self.box
        patch, scale = crop(image, self.box, 4.0, 256)
        inputs = {"template": self.template, "search": self.prepare(patch)}
        if self.memory is None:
            maps = self.cold.call(inputs)
            self.memory = maps["candidates"].copy()
        else:
            inputs["memory"] = self.memory
            maps = self.warm.call(inputs)
            self.memory = merge_tokens(self.memory, maps["candidates"])

        row, col = divmod(int(np.argmax(self.window * maps["score_map"][0, 0])), 16)
        dx, dy = maps["offset_map"][0, :, row, col]
        bw, bh = maps["size_map"][0, :, row, col] * (256 / scale)
        cx = (col + dx) * 16 / scale + x + .5 * w - 128 / scale
        cy = (row + dy) * 16 / scale + y + .5 * h - 128 / scale
        ih, iw = image.shape[:2]
        left, top = np.clip(cx - bw / 2, 0, iw - 10), np.clip(cy - bh / 2, 0, ih - 10)
        right, bottom = np.clip(cx + bw / 2, 10, iw), np.clip(cy + bh / 2, 10, ih)
        self.box = [float(left), float(top), float(max(10, right - left)), float(max(10, bottom - top))]
        return {"target_bbox": self.box}

    def close(self):
        self.warm.close()
        self.cold.close()
