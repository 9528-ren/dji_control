# M4E V2 模型与妙算 3 放置路径

本目录的 6 个 ONNX 文件与妙算 3 录像验收使用的本地 V2 基线一致。在本目录运行 `sha256sum -c SHA256SUMS` 核对。

| 文件 | 用途 |
| --- | --- |
| `person.onnx` | COCO 人和车辆检测 |
| `detector.onnx` | 无人机候选检测 |
| `primary_one_to_one.onnx` | 无人机搜索主检测头 |
| `public_verifier.onnx` | 无人机候选复核 |
| `letrack_cold.onnx` | LETrack 冷启动 |
| `letrack_warm.onnx` | LETrack 后续帧跟踪 |

妙算 3 上按 `m3_gimbal.cfg` 的 `[Follow Info]` 内 `udta_runtime` 配置放置。基线配置的目录是 `/home/dji/m3_follow_runtime/udta`，6 个模型放到其下的 `models/`，保持文件名不变。同级的 `lib/` 放视觉后端和 ARM64 ONNX Runtime 1.16.3，`libexec/` 放 `r3_cuda_worker.py` 和 `jetson_r3_env.sh`。如果联调使用其他运行目录，保持 `udta_runtime` 和启动环境的 `UDTA_VISION_RUNTIME` 一致。

## 复用妙算 3 上的 R3 加速资产

已验证的原版 UDTA 根目录是 `/open_app/m3_home_archive/udta_indoor_bench/2026-12-02/field_vision_v1`。从同一套安装复用下列路径。

| 板上路径 | 内容 |
| --- | --- |
| 原版根目录下的 `models/r3_guard/` | `manifest.json` 和它引用的 R3 模型及复核资产。保留清单中的相对路径。 |
| 原版根目录下的 `idle-fast-20261217-r1/` | `idle_fast.py` 及配套的 `engine`、`head`、`aux`、`half_features`。其中 `engine` 是妙算 3 上已验证的 TensorRT 序列化引擎，其余三个是配套的 ORT CUDA 模型文件。资产文件保留原文件名。 |
| `/open_app/udta-field-cuda/ortgpu` | R3 Python worker 使用的 ONNX Runtime CUDA 环境。 |
| 原版根目录和该目录下的 `pydeps/` | R3 Python worker 导入的原版 UDTA 模块和依赖。 |

由 PSDK 服务的启动环境加载 `libexec/jetson_r3_env.sh`。如果板上的原版根目录或 ORT CUDA 安装路径不同，可分别通过 `UDTA_R3_ORIGINAL_ROOT` 和 `UDTA_R3_ORT_PATH` 指定。R3 加速资产和这里的 6 个 ONNX 属于同一次验收所用的两套运行资产。
