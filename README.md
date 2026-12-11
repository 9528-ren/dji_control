# DJI M400 控制台（分支 `msdk`）

> **分支作用**：**台式机上的 Android MSDK 工程**源码备份（原机路径 `/home/sura/project/zm4_build_1118_voice`，Ubuntu，`sura@172.16.47.26`），同时保留 PSDK 原生与服务端代码。适合在 Android Studio 里继续开发遥控器 App。

## 一、代码在哪

| 路径 | 内容 |
| --- | --- |
| `clients/msdk-zm4/` | **本分支主角**：MSDK 工程源码，见下表 |
| `clients/msdk-zm4/app_m30/` | 主 App 源码（Kotlin/Java + C++）：`M3WidgetControlActivity`、`M3AiPlanner`、`VoiceFlightClient`、`M3MopKeepAliveService`、`M3CloudStatusRelay` 等 |
| `clients/msdk-zm4/android-sdk-v5-uxsdk/` | DJI MSDK V5 UX SDK 工程源码 |
| `clients/msdk-zm4/OpenCVLibrary/` | OpenCV 模块封装 |
| `clients/msdk-zm4/gradle/`、`gradlew` | Gradle Wrapper（8.x） |
| `native/source/` | PSDK 3.17.0 原生程序（同 `psdk-400`） |
| `workspace/m400/app/` | 妙算端服务：Qwen 规划、语音、技能、网页控制台（同 `psdk-m4e`） |

## 二、怎么用

### 1. 用 Android Studio 打开
```
File → Open → 选择 clients/msdk-zm4（该目录含 settings.gradle / build.gradle）
```
- JDK 17；Gradle 用仓库自带 `gradlew`
- 在 `clients/msdk-zm4/local.properties` 写 `sdk.dir=<你的 Android SDK 路径>`
- DJI MSDK App Key 通过 `keystore.properties` / `build.gradle` 注入（原始密钥未入库）
- 签名：`msdkkeystore.jks` 与 `keystore.properties` **已排除**，需自备

### 2. 命令行编译
```sh
cd clients/msdk-zm4
./gradlew assembleDebug        # Windows: gradlew.bat assembleDebug
```

### 3. 必须先补齐的二进制（为控制体积已排除）
| 缺少项 | 原始位置 | 用途 |
| --- | --- | --- |
| `app_m30/libs/*.aar` | sherpa-onnx-1.12.29.aar、PhotoResize_3.1.0.aar（约 55 MB） | 语音识别、图片缩放 |
| `app_m30/src/main/jniLibs/arm64-v8a/*.so` | SNPE / QNN / MAIF / paddle / rtmp 等（约 250 MB） | AI 推理与推流 |
| `app_m30/src/main/assets/asr/*.onnx` | SenseVoice 模型（239 MB） | 离线语音识别 |
| `app_m30/src/main/assets/ai/*.maic` | DN_20251120.dlc.maic（105 MB） | 目标检测模型 |
| `app_m30/src/main/assets/natapp` | 内网穿透二进制（8.6 MB） | 云端中继 |
| `asr.zip` | 根目录（161 MB） | ASR 运行库整包 |

从原机拉回（示例）：
```sh
scp -r sura@172.16.47.26:/home/sura/project/zm4_build_1118_voice/app_m30/src/main/jniLibs ./app_m30/src/main/
scp -r sura@172.16.47.26:/home/sura/project/zm4_build_1118_voice/app_m30/src/main/assets/asr ./app_m30/src/main/assets/
```

## 三、其它模块
- PSDK 原生编译：`cmake -S native/source -B build/native -DPSDK_ROOT=/path/to/Payload-SDK-3.17.0 ...`（详见 `psdk-400` 分支 README）
- 妙算服务端启动：`bash workspace/m400/app/deployment/launch.sh`，浏览器开 `http://<妙算IP>:18104`（详见 `psdk-m4e` 分支 README）

---

# 附：原始备份说明

本版本记录妙算上实际运行的程序，以及配套的遥控器、Mac 仿真桥接源码。机载产品源码从 **192.168.77.2 实际部署目录和机载构建目录直接采集**，205 个文件逐一核对 SHA-256。遥控器和 Mac 工具单独注明来源。

| 路径 | 来源与用途 |
| --- | --- |
| `workspace/m400/app/` | 妙算当前控制台、Qwen 规划、语音、技能及 PSDK/ROS 桥接；test_*.py 为配套回归测试源码 |
| `native/source/` | 妙算 .follow-recon-20261210/source 中的原生程序及测试源码，使用 PSDK 3.17.0 编译 |
| `clients/android/` | Mac 编译的 DJI RC PLUS 2 UAV 控制台源码，0.8.6（18）；不含 SDK App Key 或签名私钥 |
| `clients/mac/` | Mac Assistant 2 状态桥、SSH 转发修复及 LaunchAgent 安装工具 |
| `provenance/current-deployment-files.json` | 当前 205 个设备源码文件的采集路径、时间和哈希 |
| `provenance/device-files.json` | 09:28 的原始 360 文件基线，不代表当前目录的全部哈希 |
| `native/runtime/`、`workspace/m4e*/` | 原始启动和共享应用备份，保留其来源记录 |
| `docs/` | 人员任务、起飞问题及验证记录 |

## 当前功能

- 语音经 Paraformer 转写、Qwen 输出 JSON，再由执行端校验。非法或无法执行的动作直接丢弃，不进入待执行队列。
- 人员识别默认关闭，通过模型技能调用开启；停止后清除编号、框并停止识别。跟踪、定向侦察复用同一 PSDK 进程和任务线程。
- 遥控器固定前向 FPV，关闭自动多方向视觉辅助；识别框直接使用机载元数据更新。前向锁定失效时停止正在跟踪的视觉任务。
- 起飞目标高度判定统一使用带新鲜度的融合高度，纯升降不追逐 GPS 水平漂移。水平 2m/s、升降 1m/s，到达容差内停止，没有恢复接近目标的比例减速。
- 仿真使用真实 FPV 和 Assistant 2 的有效会话。会话丢失时停止虚拟动作，关闭识别不依赖仿真仍在线。

上游视觉模块来源及原始哈希见 [native/source/upstream-vision.json](native/source/upstream-vision.json)。

## 构建和验证

原生构建需显式指定 DJI PSDK 3.17.0：

```sh
cmake -S native/source -B build/native -DPSDK_ROOT=/path/to/Payload-SDK-3.17.0 -DUAV_BUILD_TESTS=ON -DCMAKE_BUILD_TYPE=Release
cmake --build build/native -j4
build/native/uav_visual_test
```

Python 检查：

```sh
cd workspace/m400/app
python3 -m unittest skills.test_simulation skills.test_runtime console.test_vision_control planner.test_compact_plan console.test_flight_transport console.test_simulator console.test_plan_filter console.test_radio_recording console.test_takeoff_height -q
```

79 项 Python 检查和原生假飞机测试通过，包括 GPS 高度、位置漂移时的升降完成判定。测试 SDK 包装只用于测试二进制，生产程序不包含该包装。修复后尚未执行真实起飞验证。

Android 构建需 JDK 17、Gradle 8.10.2、Android SDK 35 和 DJI MSDK 5.20.1。设置本机 clients/android/local.properties 的 SDK 路径及 MSDK_APP_KEY，或通过环境变量提供密钥，再运行 `gradle -p clients/android assembleDebug`。默认嵌入 workspace/m400/app/console/m4e.html，也可用 UAV_CONSOLE_HTML 指定文件。签名私钥自行提供。

Mac 工具从使用者本机安装的 DJI Assistant 2 读取接口所需数据，不包含应用内协议密钥；运行 `python3 clients/mac/install_simulator_services.py` 安装用户级服务。SSH 登录由使用者完成，不保存密码。

## 模型与部署附件

模型权重和完整运行库不放入 Git。原有 Qwen、Paraformer、原始设备快照及 APK 保留在 [v2026.12.10-manifold](https://github.com/WhaleFall019/dji-m400-uav-console/releases/tag/v2026.12.10-manifold)，本次不会删除这些附件。当前设备源码压缩包、原生可执行文件和 APK 随新版本 Release 保存，附 SHA-256 清单。

这是源码与部署文件备份，不是可直接刷写的系统镜像。账号配置保持脱敏；Docker 镜像、完整 ROS/CUDA/llama 环境、IPC 状态、缓存、录音、飞行日志和私钥不在备份中。
