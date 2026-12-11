# DJI M400 UAV 控制台（分支 `psdk-400`）

> **分支作用**：M400 机载控制台的**全量交付快照**，一份代码覆盖三段：
> **PSDK 原生程序（机载）** + **MSDK Android 遥控器客户端** + **妙算端服务（Qwen 语音规划、视觉技能、网页控制台）**。

## 一、代码在哪

| 路径 | 内容 | 运行位置 |
| --- | --- | --- |
| `native/source/` | PSDK 3.17.0 原生程序：云台/飞行控制、视觉跟踪（YOLO TensorRT）、MOP 指令服务、ROS2 桥接 | 妙算 3（Manifold 3）机载 |
| `clients/android/` | MSDK 5.20.1 遥控器 APK 源码（RC Plus 2），固定前向 FPV + 识别框叠加 | 遥控器 |
| `clients/mac/` | Mac 上 DJI Assistant 2 仿真桥、SSH 转发、LaunchAgent 安装脚本 | Mac 调试机 |
| `workspace/m400/app/` | 妙算端 Python 服务：`planner/`（Qwen 规划与校验）、`console/`（HTTP 服务 + `m4e.html` 网页）、`skills/`（人员识别/跟踪/侦察）、`audio/`（Paraformer 语音）、`ros_bridge/`（ROS2/PSDK 客户端） | 妙算 3 机载 |
| `native/runtime/`、`workspace/m4e*/` | 早期启动脚本与共享应用备份 | 历史备份 |
| `docs/`、`provenance/`、`release/` | 人员任务/延迟/日志分析文档，设备文件哈希清单，发布资产清单 | — |

## 二、怎么用

### 1. PSDK 原生程序（机载）
```sh
# 需显式指定 DJI PSDK 3.17.0
cmake -S native/source -B build/native -DPSDK_ROOT=/path/to/Payload-SDK-3.17.0 \
      -DUAV_BUILD_TESTS=ON -DCMAKE_BUILD_TYPE=Release
cmake --build build/native -j4
build/native/uav_visual_test          # 假飞机单元测试
```
交叉编译到妙算（aarch64）用 `native/source/build_cross.sh`，工具链在 `native/source/cmake/nvidia_gcc93_toolchain.cmake`。
部署与开机自启用 `native/runtime/m3_service.sh`（或 `native/source/script/m3_gimbal_service.sh`）。

### 2. MSDK Android 遥控器
```sh
# 依赖 JDK 17、Gradle 8.10.2、Android SDK 35、DJI MSDK 5.20.1
# 在 clients/android/local.properties 配置 sdk.dir，并用 MSDK_APP_KEY 提供 SDK Key
gradle -p clients/android assembleDebug
# 网页控制台默认嵌入 workspace/m400/app/console/m4e.html，可用 UAV_CONSOLE_HTML 覆盖
```

### 3. 妙算端服务（Qwen + 语音 + 网页）
```sh
# 一键启动：llama-server(127.0.0.1:18714) + ros2_bridge + console.gateway(127.0.0.1:18104)
bash workspace/m400/app/deployment/launch.sh
# 或整机容器启动：bash workspace/m400/start.sh
```
- 模型：把量化权重放到 `workspace/m400/app/model.gguf`（Qwen3-1.7B，**不随仓库分发**）。
- 打开浏览器访问 `http://<妙算IP>:18104` 即为网页控制台；`/health` 返回 `{"asr":"ready","model":"ready"}` 表示就绪。
- 语音链路：录音 → Paraformer(INT8) 转写 → Qwen 输出 `{"steps":[...]}` JSON → 校验/丢弃非法动作 → 人工确认 → ROS2 → PSDK。

### 4. Python 回归测试
```sh
cd workspace/m400/app
python3 -m unittest skills.test_simulation skills.test_runtime console.test_vision_control \
  planner.test_compact_plan console.test_flight_transport console.test_simulator \
  console.test_plan_filter console.test_radio_recording console.test_takeoff_height -q
```

## 三、仓库里没有的东西
`model.gguf`、`*.engine`、`asr-runtime-*.tar.gz`、`*.apk`、签名私钥均未入库（见 `.gitignore`）。构建前需自备模型权重、ASR 运行库与签名文件，否则原生视觉与语音功能无法启动。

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
