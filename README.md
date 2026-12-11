# DJI M400 机载服务端（分支 `psdk-m4e`）

> **分支作用**：妙算（M4E / Manifold 3）**机载服务端**交付快照 —— 原生 PSDK 程序 + 网页控制台 + Qwen 语音规划服务，**不含 Android 遥控器客户端**。想连遥控器 APK 请用 `psdk-400` 分支。

## 一、代码在哪

| 路径 | 内容 |
| --- | --- |
| `workspace/m400/app/console/m4e.html` | **网页控制台**（浏览器直接打开，无前端构建步骤） |
| `workspace/m400/app/console/gateway.py` | HTTP 服务（端口 18104），所有大模型调用入口 |
| `workspace/m400/app/planner/` | Qwen 指令 → `{"steps":[...]}` 计划的提示词、Schema、校验与重试 |
| `workspace/m400/app/skills/` | 技能目录与运行时（人员识别、人员跟踪、定向侦察、停止视觉） |
| `workspace/m400/app/audio/` | Paraformer 语音转写、近音纠错、麦克风采集 |
| `workspace/m400/app/ros_bridge/` | ROS2 与 PSDK 客户端、飞行/动作/仿真桥接 |
| `workspace/m400/app/deployment/launch.sh` | 三进程启动脚本（llama-server + ros2_bridge + gateway） |
| `native/source/` | PSDK 3.17.0 原生程序（云台、飞行、视觉跟踪、MOP 指令） |
| `native/runtime/`、`workspace/m4e*/` | 历史启动脚本与共享应用备份 |

## 二、怎么用

### 启动服务（妙算机上）
```sh
bash workspace/m400/app/deployment/launch.sh
# 或整机容器（含 Mic 3 USB 重绑定）：bash workspace/m400/start.sh
```
脚本会依次拉起：
1. `llama-server` —— 本地 Qwen，`127.0.0.1:18714`
2. `ros_bridge.ros2_bridge` —— ROS2 ↔ PSDK（Unix socket `control-ipc/psdk.sock`）
3. `console.gateway` —— 网页与 API，`127.0.0.1:18104`

### 使用网页控制台
浏览器打开 `http://<妙算IP>:18104`：
- 输入文字或按住说话 → 语音转写 → Qwen 生成计划 → 页面显示中文预演 → 点击确认才执行
- 多步动作、条件/循环只做文本预演；人员识别/跟踪/侦察走技能节点
- `/health` 返回 `{"asr":"ready","model":"ready"}` 表示模型已加载

### 前置依赖
- 模型权重：`workspace/m400/app/model.gguf`（Qwen3-1.7B 量化版，**不在仓库**）
- ASR：`workspace/m400/app/asr-models/`（Paraformer INT8）与 `asr-runtime/`（sherpa-onnx + ffmpeg，**不在仓库**）
- 运行环境：PSDK 3.17.0、ROS2 Humble、CUDA 11.4、llama.cpp

### 回归测试
```sh
cd workspace/m400/app
python3 -m unittest skills.test_simulation skills.test_runtime console.test_vision_control \
  planner.test_compact_plan console.test_flight_transport console.test_simulator \
  console.test_plan_filter console.test_radio_recording console.test_takeoff_height -q
```

## 三、和大模型相关的关键点
- 模型：本地 `Qwen3-1.7B-v9`，OpenAI 兼容接口 `/v1/chat/completions`
- 三种调用：意图分类（`console/m4e_control.py`）、计划生成（`planner/compact_plan.py`）、闲聊（`gateway.py`）
- 安全约束：JSON Schema 强约束 + 温度 0 + 多层校验丢弃 + 带反馈重试（最多 3 次）+ 人工确认 + 飞控状态校验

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
