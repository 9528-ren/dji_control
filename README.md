# msdk 分支 — 遥控器 App / MSDK 侧代码

本分支存放遥控器安卓 App 工程（Kotlin，基于 DJI MSDK v5），包名 `com.airia.drone.zhiying`。
App 跑在遥控器上，通过 MOP 通道与机载妙算3 载荷程序通信，并经公网桥接连接腾讯云服务器。

## 工程位置（统一目录布局）

App 工程位于 **`clients/msdk-zm4/`**（app_m30、android-sdk-v5-uxsdk、OpenCVLibrary、gradle 等），
本次已整体同步为构建机 `/home/sura/project/zm4_build` 当前代码（main@32b6e0d）。
仓库其余目录（`native/`、`workspace/`、`clients/android`、`clients/mac` 等）为既有资料，原样保留。

## 核心模块（app_m30/src/main/java/com/airia/drone/m3/）

| 文件 | 职责 |
|---|---|
| M3CloudStatusRelay.kt | 公网加密桥接、设备认证、飞控指令转发 |
| M3WidgetController.kt | MOP 通道指令收发、回包处理 |
| M3MopKeepAliveService.kt | 桥接启停与保活管理 |
| M3AiPlanner.kt | 大模型任务规划接入 |
| M3WidgetControlActivity.kt | 控制页 UI：跟踪界面、底部快捷控件 |
| VoiceFlightClient.kt / VoiceInputGain.kt | 语音识别链路与输入增益 |

## 约定

- App 工程只在 `msdk` 分支的 `clients/msdk-zm4/` 内演进；每次更新以远端原有历史为父提交叠加，不抹旧历史。
- `*.bak*` 备份文件不入库。
- **两个超大模型权重不入库**（GitHub 单文件 100MB 硬限制，沿用旧导入"不含模型权重"约定，已加入 .gitignore）：
  - `app_m30/src/main/assets/ai/model/DN_20251120.dlc.maic`（100.09MB，检测模型）
  - `app_m30/src/main/assets/asr/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/model.int8.onnx`（228.15MB，语音模型）
  编译/安装前需从构建机 `/home/sura/project/zm4_build` 对应路径或设备 APK 内拷贝补齐。
- assets/m3-ai-server.cer 为 AI 服务 TLS 公钥证书（非私钥），可入库。
- 改代码后需 gradle 编译验证再提交；安装到遥控器经 adb。

## 分支关系

- 机载 PSDK：`main` / `psdk-400`（M400/2号机）/ `psdk-m4e`（M4E/3号机）
- 网页/服务器：`server`