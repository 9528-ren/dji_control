# 视觉模型文件

本目录存放目标检测模型。**当前实际在用的是 COCO 版 yolov5s**(识别人/车),
VisDrone 版为参考工程带来的历史资产。

## 当前在用: COCO yolov5s

| 文件 | 大小 | md5 | 说明 |
|---|---|---|---|
| `yolov5s.pt` | 14808437 B | `523cc152dea05959e1a07f04fb43ebcf` | 官方原始权重(fp16 存储) |
| `yolov5s.wts` | 65968846 B | `da76032cef0b8fe269603a81ed8031ef` | tensorrtx 文本权重, 由 pt 转换 |
| `coco.names` | 80 行 | `0c544af3ab6618ea53c15e72fa43c3dd` | COCO 类别名, 顺序不可重排 |

设备上构建出的引擎(**不入 git**, 见下节): `/open_app/yolov5s_coco.engine`
(16649300 B, 在妙算3 上构建耗时约 6m28s, 单帧推理 17~20ms)。

### 从 pt 到 engine 的完整链路

```bash
# 1) pt -> wts (无需 PyTorch, 纯 numpy 解 zip+pickle)
python3 tools/pt2wts.py yolov5s.pt yolov5s.wts
python3 tools/sanity_weights.py yolov5s.wts      # 校验张量数与数值合理性

# 2) wts -> engine (必须在目标妙算3上执行)
./yolo_test -e /open_app/yolov5s.wts /open_app/yolov5s_coco.engine s 80
```

`tools/pt2wts.py` 是自研转换器, **不依赖 PyTorch**(三台机器都没装 torch):
把 `.pt` 当 zip 解, 用 `pickle.Unpickler` 桩替换 torch 类取出裸浮点缓冲。
两个关键坑已在脚本里处理:
- **fp16 存储**: yolov5s.pt 是半精度, 按 `<f4` 读会得到一半元素数
  (报 "need 3456 got 1728"), 需按 `len(buf)==numel*2` 判定改用 `<f2`。
- **anchors 单位**: 必须乘 stride(8/16/32) 转成像素单位, 否则 TensorRT 解码尺度错。

共 358 个张量, 转换零失败。

### COCO 类别顺序(不可重排)

80 类标准顺序, 代码只保留关注的并映射到 DJI 目标类型
(`YoloTrtDetector.cc` 的 `kClassMap`):

```
0 person -> Person    1 bicycle -> Bicycle   2 car  -> Car
3 motorcycle -> Bicycle   5 bus -> Bus       7 truck -> Truck
```

其余类别检测结果直接丢弃。`coco.names` 行号即类号(从 0 起),
**必须与 engine 的 class_num=80 严格对应**, 重排会导致标签全部错位。

## 历史资产: VisDrone

来源: `M400-parking-monitor-src-v01.00.00.15`
的 `waypoint_target_process/third_party/yolov5_deploy/models/`。

| 文件 | 大小 | md5 | 说明 |
|---|---|---|---|
| `visdrone.names` | 75 B | `9c11285023cc92994db71b6db8b4bc79` | 类别名, 10 类, 纯文本 |
| `visdrone.engine` | 16155108 B | `0319223eadbbdb2237b5d1c5f08fdeb3` | TensorRT 序列化引擎(不入 git) |

## 为什么 .engine 一律不入 git

`.gitignore` 已排除 `*.engine`(visdrone 与 coco 版同样适用)。原因:

1. **它是设备绑定产物**。TensorRT 在构建引擎时把目标 GPU 的架构、
   TensorRT 版本、CUDA 版本、甚至具体设备的算力特性烧进序列化结果。
   换设备或升级 TensorRT 后通常直接加载失败(报序列化版本不匹配或
   plan 不兼容), 必须在目标机上重新从 ONNX/wts 构建。
   本文件头 4 字节为 `ptrt`, 即 TensorRT plan 魔数。
2. 16 MB 二进制, 而本仓库当前 `.git` 仅 2.5 MB。每次换模型都入库会让
   历史体积成倍累积, 而二进制无法做有意义的 diff。
3. 与既有约定一致: `.gitignore` 本来就排除 `*.so` / `*.a` 等预编译产物。

**入库的是"能重建引擎的源文件"**: `.pt` / `.wts` 权重 + `.names` 类别表 + 转换脚本。
换任何设备都能从这些重建出可用引擎, 而 engine 本身换机即失效。
`.names` 是纯文本且是 `kClassMap` 的依据, 必须跟代码一起版本化。

## 部署时怎么放

**当前 COCO 版**默认路径(见 `Pipeline_M3Gimbal.cc::InitVision`):
- `/open_app/yolov5s_coco.engine`
- `/open_app/yolo_verify/coco.names`

```bash
# 权重与类别表送上设备
scp -P 22 models/yolov5s.wts dji@<device>:/open_app/
scp -P 22 models/coco.names   dji@<device>:/open_app/yolo_verify/
# 在设备上构建引擎(约 6 分钟), 之后程序自动加载
ssh -p 22 dji@<device> "cd /open_app/yolov5_deploy && \
  ./yolo_test -e /open_app/yolov5s.wts /open_app/yolov5s_coco.engine s 80"
```

VisDrone 版(历史)路径: `/open_app/m3_widget_gimbal_v2/models/visdrone.{engine,names}`

可在 cfg 的 `[Vision Info]` 用 `engine_path` / `labels_path` 覆盖。
**必须用绝对路径**: 相对路径会随程序工作目录变化而找不到模型。

## 换设备后引擎加载失败怎么办

在目标妙算3上重新构建引擎。参考工程提供了两个静态构建入口
(`yolov5_deploy/include/YoloDetector.h`):

```cpp
// 从 ONNX 构建
yolo::Detector::BuildEngineFromOnnx(onnx_path, engine_path, class_num);
// 从 .wts 构建, model_type: 's'/'m'/'l'/'x'
yolo::Detector::BuildEngine(wts_path, engine_path, model_type, class_num);
```

VisDrone 是 10 类, `class_num = 10`。构建需要 ONNX 或 wts 原始权重,
本目录只有已构建的 engine, 原始权重需另行获取。

## 类别顺序(不可重排)

```
0 pedestrian      1 people       2 bicycle      3 car        4 van
5 truck           6 tricycle     7 awning-tricycle           8 bus
9 motor
```

代码只保留关注的类别并映射到 DJI 目标类型:
- 0,1 -> Person; 2,9 -> Bicycle; 3,4 -> Car; 5 -> Truck; 8 -> Bus
- 6,7(三轮车/棚式三轮)未映射, 检测结果直接丢弃

Pilot 端标签表 `kPilotLabels` 的顺序即 `box.type` 下标, **注册后不可重排**,
否则 Pilot 上显示的标签会全部错位。
