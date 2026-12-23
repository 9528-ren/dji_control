# UDTA 原版与 M4E PSDK V2 基线

| 路径 | 内容 |
| --- | --- |
| `original-udta/` | 原版 UDTA 仿真、跟踪器、实地端 MSDK 和妙算 3 源码，以及回放测试与依赖清单。实地端入口见 [原版部署说明](original-udta/deployment/rc_plus2/README.md)。 |
| `m4e-baseline/native/` | 以 `psdk-m4e` 的 `352126f` 为基础的中科语翼妙算 3 工程，已合入 UDTA 原生视觉接口。 |
| `m4e-baseline/clients/msdk-zm4/` | 以 `msdk` 的 `daaba08` 为基础的中科语翼 Android 工程，已合入点选、冻结复核和单独授权界面。 |
| `m4e-baseline/source/udta_psdk/` | 独立 UDTA PSDK 工程和 TensorRT＋ORT CUDA 重捕获。`source/psdk` 与 `source/msdk` 保存集成补丁和新增文件。 |
| `m4e-baseline/replay/` | 妙算 3 同批回放结果。第 1129 帧重捕获 333.695 毫秒，全画面搜索 28/28，最慢 456.495 毫秒。 |

[基线清单](m4e-baseline/BASELINE.json)记录了上游提交、回放与本地二进制校验。本地二进制哈希另存于 [产物校验清单](m4e-baseline/artifact-SHA256SUMS.txt)。[台架验收表](m4e-baseline/BENCH.md)说明了待验证的双端流程。

构建时使用工程相应的 DJI SDK、模型和本机开发配置。原版 `models/` 的来源和校验见 [依赖清单](original-udta/sources/manifest.json)。此次提交包含源码及上游 Android 构建所需的既有库，UDTA 模型权重、录像、APK、本机环境与生成产物保存在工作区外部。Android 上传副本将 DJI、高德及应用升级服务的硬编码凭据换成占位符。联调时从原有私有配置提供相应值和签名材料。
