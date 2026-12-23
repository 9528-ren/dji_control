"""Benchmark a fixed-shape YOLO detector on a local video."""

import argparse
from collections import Counter
import ctypes
import json
from pathlib import Path
from time import perf_counter_ns

import cv2
import numpy as np


class Engine:
    def __init__(self, model, output_columns=6):
        import tensorrt as trt

        self.backend = f"TensorRT {trt.__version__}"
        self.cuda = ctypes.CDLL("libcudart.so.11.0")
        self.cuda.cudaMalloc.argtypes = [ctypes.POINTER(ctypes.c_void_p), ctypes.c_size_t]
        self.cuda.cudaFree.argtypes = [ctypes.c_void_p]
        self.cuda.cudaMemcpy.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_size_t, ctypes.c_int]
        self.logger = trt.Logger(trt.Logger.WARNING)
        self.runtime = trt.Runtime(self.logger)
        self.engine = self.runtime.deserialize_cuda_engine(model.read_bytes())
        if self.engine is None or self.engine.num_bindings != 2:
            raise ValueError("Expected a TensorRT YOLO engine with one image binding and one result binding")
        self.context = self.engine.create_execution_context()
        if self.context is None:
            raise RuntimeError("Could not allocate the TensorRT execution context")
        self.input = next(i for i in range(2) if self.engine.binding_is_input(i))
        self.output = 1 - self.input
        self.buffers = [np.empty(tuple(self.engine.get_binding_shape(i)),
                                 dtype=trt.nptype(self.engine.get_binding_dtype(i))) for i in range(2)]
        shape = self.buffers[self.input].shape
        output_shape = self.buffers[self.output].shape
        if (len(shape) != 4 or shape[:2] != (1, 3) or len(output_shape) != 3
                or output_shape[0] != 1 or output_shape[-1] != output_columns):
            raise ValueError(f"Expected fixed NCHW RGB input and [1, boxes, {output_columns}] output")
        self.height, self.width = shape[2:]
        self.device = []
        try:
            for array in self.buffers:
                pointer = ctypes.c_void_p()
                self.check(self.cuda.cudaMalloc(ctypes.byref(pointer), array.nbytes), "cudaMalloc")
                self.device.append(pointer)
        except Exception:
            self.close()
            raise

    @staticmethod
    def check(code, operation):
        if code:
            raise RuntimeError(f"{operation} failed with CUDA status {code}")

    def close(self):
        for pointer in self.device:
            self.cuda.cudaFree(pointer)
        self.device.clear()

    def infer(self, image):
        net = self.buffers[self.input]
        np.copyto(net[0], image.transpose(2, 0, 1), casting="unsafe")
        net /= 255.0
        output = self.buffers[self.output]
        self.check(self.cuda.cudaMemcpy(self.device[self.input], net.ctypes.data, net.nbytes, 1),
                   "host to device copy")
        if not self.context.execute_v2([pointer.value for pointer in self.device]):
            raise RuntimeError("TensorRT execution failed")
        self.check(self.cuda.cudaMemcpy(output.ctypes.data, self.device[self.output], output.nbytes, 2),
                   "device to host copy")
        return output[0]


def onnx_session(model, threads=4, use_cuda=False):
    import onnxruntime as ort

    options = ort.SessionOptions()
    options.intra_op_num_threads = threads
    providers = ["CPUExecutionProvider"]
    if use_cuda:
        if "CUDAExecutionProvider" not in ort.get_available_providers():
            raise RuntimeError("ONNX Runtime CUDA provider is unavailable")
        providers.insert(0, ("CUDAExecutionProvider", {"cudnn_conv_algo_search": "HEURISTIC"}))
    session = ort.InferenceSession(str(model), sess_options=options, providers=providers)
    if use_cuda and session.get_providers()[0] != "CUDAExecutionProvider":
        raise RuntimeError(f"ONNX Runtime fell back to CPU for {model.name}")
    return session


class OnnxCpu:
    def __init__(self, model, use_cuda=False):
        self.session = onnx_session(model, threads=2 if use_cuda else 4, use_cuda=use_cuda)
        self.backend = "ONNX Runtime " + self.session.get_providers()[0]
        input_info = self.session.get_inputs()[0]
        self.height, self.width = input_info.shape[2:]
        self.input_name = input_info.name
        self.input = np.empty(input_info.shape, np.float32)

    def infer(self, image):
        np.copyto(self.input[0], image.transpose(2, 0, 1), casting="unsafe")
        self.input /= 255.0
        return self.session.run(None, {self.input_name: self.input})[0][0]

    def close(self):
        self.session = None


def prepare(frame, height, width):
    h, w = frame.shape[:2]
    gain = min(height / h, width / w)
    resized_w, resized_h = round(w * gain), round(h * gain)
    left = (width - resized_w) // 2
    top = (height - resized_h) // 2
    resized = cv2.resize(frame, (resized_w, resized_h), interpolation=cv2.INTER_LINEAR)
    canvas = cv2.copyMakeBorder(resized, top, height - resized_h - top, left,
                                width - resized_w - left, cv2.BORDER_CONSTANT, value=(114, 114, 114))
    return cv2.cvtColor(canvas, cv2.COLOR_BGR2RGB), gain, left, top


def decode(rows, threshold, gain, left, top, original_shape):
    boxes = rows[rows[:, 4] >= threshold].astype(float)
    height, width = original_shape[:2]
    boxes[:, [0, 2]] = np.clip((boxes[:, [0, 2]] - left) / gain, 0, width)
    boxes[:, [1, 3]] = np.clip((boxes[:, [1, 3]] - top) / gain, 0, height)
    return boxes.tolist()


def yolov5_nms(rows, threshold, nms_iou):
    if rows.ndim != 2 or rows.shape[1] != 85:
        raise ValueError("Expected COCO YOLOv5 predictions with 85 values per box")
    rows = rows[rows[:, 4] >= threshold]
    labels = rows[:, 5:].argmax(axis=1)
    scores = rows[:, 4] * rows[np.arange(len(rows)), labels + 5]
    selected = (scores >= threshold) & (rows[:, 2] > 0) & (rows[:, 3] > 0)
    xywh = rows[selected, :4].astype(np.float32)
    xywh[:, :2] -= xywh[:, 2:] / 2
    labels, scores = labels[selected], scores[selected]
    kept = []
    for label in np.unique(labels):
        indices = np.flatnonzero(labels == label)
        # Apply the confidence cutoff above so boundary scores are retained.
        picked = cv2.dnn.NMSBoxes(xywh[indices].tolist(), scores[indices].tolist(), 0.0, nms_iou)
        kept.extend(indices[np.asarray(picked, dtype=int).reshape(-1)])
    kept.sort(key=lambda index: scores[index], reverse=True)
    xyxy = xywh[kept]
    xyxy[:, 2:] += xyxy[:, :2]
    return np.column_stack((xyxy, scores[kept], labels[kept]))


def profile(args):
    args.out.mkdir(parents=True, exist_ok=False)
    runner = Engine(args.engine, 85 if args.yolov5_coco else 6) if args.engine else OnnxCpu(args.onnx_cpu)
    cap = cv2.VideoCapture(str(args.video))
    fps = cap.get(cv2.CAP_PROP_FPS)
    declared = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    clock = perf_counter_ns
    durations = []
    samples = Counter()
    frame = 0
    try:
        if not cap.isOpened() or fps <= 0 or declared < 1:
            raise RuntimeError("Unreadable input video or invalid video frame metadata")
        with (args.out / "frames.jsonl").open("w") as trace:
            while frame < declared:
                t = clock()
                ok = cap.grab()
                if not ok:
                    raise RuntimeError(f"Video decode stopped at {frame}/{declared} frames")
                if frame % args.stride == 0:
                    ok, image = cap.retrieve()
                    t_decode = clock()
                    if not ok:
                        raise RuntimeError(f"Could not retrieve frame {frame}")
                    rgb, gain, x, y = prepare(image, runner.height, runner.width)
                    t_pre = clock()
                    rows = runner.infer(rgb)
                    t_infer = clock()
                    if args.yolov5_coco:
                        rows = yolov5_nms(rows, args.conf, args.nms_iou)
                    boxes = decode(rows, args.conf, gain, x, y, image.shape)
                    t_post = clock()
                    times = [v / 1e6 for v in (t_decode-t, t_pre-t_decode, t_infer-t_pre,
                                               t_post-t_infer, t_post-t)]
                    durations.append(times)
                    samples["with_detections"] += bool(boxes)
                    trace.write(json.dumps(dict(frame=frame,time_s=frame/fps,boxes_xyxy_conf_class=boxes,
                                                total_ms=times[-1]), allow_nan=False) + "\n")
                frame += 1
    finally:
        cap.release()
        runner.close()
    if len(durations) <= args.warmup:
        raise ValueError("Not enough samples after the warm-up period")
    measured = np.array(durations[args.warmup:])
    breakdown = {
        key: {"median": float(np.median(measured[:, i])),
              "p95": float(np.percentile(measured[:, i], 95))}
        for i, key in enumerate(("decode", "preprocess", "inference", "postprocess", "total"))
    }
    summary = dict(input_frames=frame, video_fps=fps, stride=args.stride,
                   sampled_frames=len(durations), measured_frames=len(measured),
                   frames_with_detections=samples["with_detections"], confidence=args.conf,
                   input_wh=[runner.width,runner.height], backend=runner.backend, time_ms=breakdown)
    if args.yolov5_coco:
        summary.update(model_output="yolov5_coco", nms_iou=args.nms_iou)
    result = json.dumps(summary, indent=2)
    (args.out / "summary.json").write_text(result + "\n")
    print(result)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    model = parser.add_mutually_exclusive_group(required=True)
    model.add_argument("--engine", type=Path)
    model.add_argument("--onnx-cpu", type=Path)
    parser.add_argument("--video", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--stride", type=int, default=3)
    parser.add_argument("--conf", type=float, default=.25)
    parser.add_argument("--yolov5-coco", action="store_true", help="Decode raw 80-class YOLOv5 predictions")
    parser.add_argument("--nms-iou", type=float, default=.45, help="IoU threshold for raw YOLOv5 NMS")
    parser.add_argument("--warmup", type=int, default=10)
    args = parser.parse_args()
    if args.stride < 1 or args.warmup < 0 or not 0 < args.conf <= 1 or not 0 < args.nms_iou <= 1:
        parser.error("Check stride, warm-up count, confidence and NMS IoU")
    profile(args)
