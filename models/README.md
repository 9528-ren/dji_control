# 视觉模型文件

本目录存放目标检测模型。来源: `M400-parking-monitor-src-v01.00.00.15`
的 `waypoint_target_process/third_party/yolov5_deploy/models/`。

| 文件 | 大小 | md5 | 说明 |
|---|---|---|---|
| `visdrone.names` | 75 B | `9c11285023cc92994db71b6db8b4bc79` | 类别名, 10 类, 纯文本 |
| `visdrone.engine` | 16155108 B | `0319223eadbbdb2237b5d1c5f08fdeb3` | TensorRT 序列化引擎 |

## visdrone.engine 不入 git

`.gitignore` 已排除 `*.engine`。原因:

1. **它是设备绑定产物**。TensorRT 在构建引擎时把目标 GPU 的架构、
   TensorRT 版本、CUDA 版本、甚至具体设备的算力特性烧进序列化结果。
   换设备或升级 TensorRT 后通常直接加载失败(报序列化版本不匹配或
   plan 不兼容), 必须在目标机上重新从 ONNX/wts 构建。
   本文件头 4 字节为 `ptrt`, 即 TensorRT plan 魔数。
2. 16 MB 二进制, 而本仓库当前 `.git` 仅 2.5 MB。每次换模型都入库会让
   历史体积成倍累积, 而二进制无法做有意义的 diff。
3. 与既有约定一致: `.gitignore` 本来就排除 `*.so` / `*.a` 等预编译产物。

`visdrone.names` 是 75 字节纯文本, **已入库** —— 类别顺序是代码映射表
(`YoloTrtDetector.cc` 的 `kClassMap`)的依据, 必须跟代码一起版本化。

## 部署时怎么放

拷贝到设备应用目录, 与 `cfg` 里 `[Vision Info]` 的路径一致:

```bash
scp models/visdrone.engine models/visdrone.names \
    dji@<device>:/open_app/m3_widget_gimbal_v2/models/
```

默认路径(见 `Pipeline_M3Gimbal.cc::InitVision`):
- `/open_app/m3_widget_gimbal_v2/models/visdrone.engine`
- `/open_app/m3_widget_gimbal_v2/models/visdrone.names`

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
