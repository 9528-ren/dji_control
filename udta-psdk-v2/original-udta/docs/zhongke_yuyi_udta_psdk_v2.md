# 中科语翼 × UDTA 集成方案 V2

2026-12-22 · 先完成 UDTA 的 PSDK 移植和独立验收，再合入中科语翼 R7.3

## 1. 本版决策

将 UDTA 做成可独立构建、可单独回放、可由已有 PSDK 应用加载的原生模块。成品保留中科语翼 APK 和妙算 3 原有的 `m3_widget_gimbal` 入口。飞机端只初始化一次 DJI PSDK，只保留一套取流、MOP、云台和飞控调度。训练、导出、对照测试仍可使用 Python 和 Java。机载检测、跟踪和跟飞不依赖 Python 服务、HTTP 服务或 UDTA 独立 App。

PSDK 提供机载应用访问飞行平台的接口。将算法移植为 C++、采用单进程及动态库是本项目的实现选择。遥控器沿用中科语翼的 Android/MSDK 工程，负责原生预览、操作确认、必要的遥控器状态和结果展示。[DJI 妙算应用架构](https://developer.dji.com/doc/payload-sdk-tutorial/cn/manifold-quick-start/manifold-platform-capabilities/manifold-applications.html)和 [PSDK 系统架构](https://developer.dji.com/doc/payload-sdk-tutorial/cn/product-introduction/product-architecture.html)说明了两端分工。

本版取代 [V1](zhongke_yuyi_udta_integration_v1.md) 的 Python 服务、进程间共享内存方案和工期估计。沿用 V1 的源码基线、模型来源及设备操作确认要求。目标仓库为 [DJI-PSDK R7.3，68c3c5b](https://gitee.com/seven_2024/DJI-PSDK/tree/68c3c5bc1420da72e130be2eada862f9395894d7)。

## 2. 可行性核对

### 已有代码能复用到哪一层

- [mop_priority.c](../deployment/rc_plus2/board/mop_priority.c) 已使用 PSDK Liveview 和 MOP 6470。可以复用其取流经验，集成版由宿主统一管理资源，不启动该桥接程序。
- R7.3 的 `psdk/CMakeLists.txt` 使用 C++14。主程序交叉构建，视觉后端单独构建并运行时加载。沿用这个边界可避免把 CUDA、TensorRT 和 OpenCV 的链接要求扩散到飞控主程序。
- 原 `FollowBackendApi.h` 的 ABI 1 只传递检测框、类别、置信度和外观特征。原 `VisualTrackStore.h` 又会过滤非人员目标并重新分配身份。两处都必须改，否则即使新模型能出框，车辆、无人机和原锁定身份仍会丢失。
- 原 `runtime/private_opencv.py` 只准备 OpenCV core。UDTA 的 ORB、特征匹配、仿射估计、颜色处理和图像复核还需要 features2d、calib3d、imgproc、imgcodecs 等组件及匹配的运行库。

### 本次已执行的本机试验

在 x86_64 主机上，用 GCC 11.4、C++17 和本地 ONNX Runtime 1.23.2 CPU 库编译临时检查程序。每个模型单独创建会话，按输入签名构造全零张量并执行一次推理。下表为实际运行记录，哈希为 SHA-256 前 12 位。

| 资产 | 哈希前缀 | 输出张量数 | 结果 |
|---|---|---:|---|
| person.onnx | e554f50ec216 | 1 | 通过 |
| uav_field.onnx | 15d818483ea2 | 1 | 通过 |
| letrack_cold.onnx | 2f9c4994e67e | 4 | 通过 |
| letrack_warm.onnx | bd0dc425cefc | 4 | 通过 |
| R3 主检测 | 8b5f88ee1be1 | 1 | 通过 |
| R3 辅助检测 | b8edefb91d3e | 1 | 通过 |
| public_verifier.onnx | bbf235d70b75 | 1 | 通过 |
| aux.onnx | 6e97fcd58e19 | 1 | 通过 |
| half_features.onnx | a8484e796569 | 5 | 通过 |
| head.onnx | 4a38007a8e76 | 1 | 通过 |

这说明可先沿用 ONNX 权重开展 C++ 移植。试验没有检查真实图像精度、模型间张量传递、ARM64 GPU 性能或 `engine.plan` 兼容性。C++14 试编译时本地 ONNX Runtime 头文件出现 C++17 结构化绑定警告，建议视觉库独立按 C++17 编译，宿主保留 C++14，使用带版本的 C 接口连接。[ONNX Runtime C++ 文档](https://onnxruntime.ai/docs/get-started/with-cpp.html)

## 3. 第一阶段 · 先完成 UDTA-PSDK

先在 UDTA 下独立建立以下目录。第一阶段不依赖中科语翼 Android 母工程，不修改 R7.3 业务代码。

```text
deployment/udta_psdk/               拟建目录
├── include/                       版本、输入图像、结果、命令、状态
├── vision/                        C++17 原生推理库
├── control/                       C++14 自动锁定、云台、跟飞和保护逻辑
├── adapters/psdk/                 PSDK 取流、遥测、控制与通信适配
├── apps/                          本机回放程序、独立 PSDK 验证入口
├── tests/                         Python / Java 对照数据和异常测试
└── CMakeLists.txt
```

| 交付物 | 移植内容 | 独立验收 |
|---|---|---|
| `libudta_vision.so` | [field_priority.py](../deployment/rc_plus2/board/field_priority.py)、[LETrack](../deployment/rc_plus2/board/letrack_runtime.py)、[日志匹配的复核模块](../output/flight_check_20261217/installed_guard.py)、[加速模块](../output/flight_check_20261217/idle_fast.py) | 先用 ONNX 跑通人车、搜机、锁定与复核，再验证 GPU 加速。核对裁剪、颜色、填充、有效画面、LETrack 冷启动和记忆更新、身份及遮挡恢复。 |
| `libudta_control.a` | `AutoLock.java`、`GimbalFollow.java`、[ImageFollow.java](../deployment/rc_plus2/android/ImageFollow.java) 和 `MannequinFlight.java` 中跟飞相关的授权、停止与保护逻辑 | 使用模拟时钟和模拟遥测逐周期对照 Java。输出控制意图及停止原因。库内不调用 DJI 接口。 |
| `udta_replay` | 录制视频、框、遥测和操作者事件回放 | 仅链接模拟执行器。回放输入无权进入真实控制通道。 |
| `udta_psdk_probe` | 独立 PSDK 验证入口，复用上述模块，真实 SDK 头文件编译和 ARM64 链接 | 默认禁用飞控和云台动作。仅用于验证适配层构建、生命周期和数据流。正式集成不带入第二份 main，也不和中科语翼并行运行。 |

### 验收顺序

1. **固定对照数据**。以 12 月 21 日的板端记录和遥控器 0.24.12 为基线。先保存解码后图像、镜头、帧号、操作事件、目标状态、控制输入与结果。缺少真实遥测的场景标记为模拟。
2. **隔离算法差异**。先喂同一组检测框验证身份管理，再用同一组图像验证端到端结果。候选编号只在当前帧有效。跨帧比较轨迹归属，不直接比较随机 UUID。任何错锁、误授权、过期框继续平移均阻断集成。
3. **核对控制和保护**。复现原 Java 的 100 ms 更新节奏，区分新观测与重复读取。核对方向、单位、云台相对机身角与北向航向、停止时刻、控制权确认及接管。对速度和角度报告逐帧误差，对状态和停止原因要求一致，主动收紧的保护单列评审。
4. **构建 PSDK 版本**。使用匹配的 SDK、ARM64 工具链和目标运行库生成模块和验证程序，核对依赖、导出符号、ABI、模型哈希和禁用输出配置。只有本机回放通过时，不能宣称已完成 PSDK 移植。

## 4. 第二阶段 · 验收后再接入中科语翼

将第一阶段通过的同一版本模块纳入 `dji_route_gimbal_simple_20261203/psdk/` 和发布工程。替换独立验证入口，由中科语翼提供已有的资源和任务调度。确保主工程和发布副本从同一份源文件生成。

| 宿主位置 | 改造要点 |
|---|---|
| `Pipeline_M3Gimbal.cc`、`VisionService.cc` | 挂接 UDTA 库，保留 Liveview 的 RGB 和 H.264 路径。复用原解码代码时与 YOLOv5 解耦。推理在独立工作线程运行，回调和飞控线程不等待 GPU。 |
| `FollowBackendApi.h`、`VisionFollowBridge.h`、`VisualTrackStore.h` | 新增版本化接口，支持选择、解除、重置、目标类别、流代次、帧号、时间戳、有效画面、锁定身份、复核资格及失效原因。宿主只缓存结果，移除旧的人员过滤及重复关联。 |
| `VisualFollowMission.h`、`FlightController.cc`、`VehicleDjiPsdk.cc` | 保留原飞行任务线程和控制权交还流程，替换旧跟飞计算及失锁滑行。宿主 50 ms 循环检查中止和时效，控制器按独立周期更新。切换任务时失效旧授权和迟到回调。 |
| `MopCommandServer.cc`、`M3WidgetController.kt`、`VisualFollowProtocol.kt` | 沿用 MOP 8888，协商新能力。分离点选、锁定、云台、跟飞许可、心跳和停止。旧端不能自动启动新跟飞。停止优先，预览复核不得挤占控制通信。 |
| `VisualFollowActivity.kt`、`ReconPreparation.h` | 保留原生图传、人工点选、人车自动锁定及语音方位搜索。建议语音搜索锁定后由飞手确认平移。广角及固定 3× 分别验证，配对或复核失败时禁止相应跟飞。 |
| 构建及安装 | 同步更新两端补丁、`RELEASE.json`、构建与安装校验。模型加载失败时明确显示视觉不可用，不自动回到旧跟飞。升级和回退均按整套版本处理。 |

**必须补齐的保护信号**。现有 `ReadTelemetry()` 没有提供 UDTA 所需的全部低电、返航点、保护状态及摇杆回中信息，摇杆订阅目前用于诊断。逐项确认 PSDK 支持情况。遥控器独有的暂停、预览状态或其他必要信号，通过带会话编号和有效期的消息上报。缺失、超时或不可信时禁止进入跟飞，执行中按状态退出。人工接管后禁止重新抢权。飞手许可、SDK 持权和目标有效性必须分别确认。

**单进程风险**。动态库崩溃可能影响宿主。对模型和输入做边界校验，补充损坏帧、推理卡死、加载失败、停止期间重启、长时间运行及资源泄漏测试。工作线程隔离不能防止整个进程崩溃。未验证目标平台故障行为前，不能以离线通过作为实飞依据。

## 5. 依赖与批准节点

| 里程碑 | 可做与待补条件 |
|---|---|
| 本机算法移植 | 可先开始。已有本机 OpenCV、ONNX Runtime 和回放数据。 |
| 独立 PSDK 构建 | 需要与 R7.3 匹配的 PSDK 3.17/3.18、NVIDIA ARM64 编译工具链及 Linux ARM64 目标库。需核对 CUDA、TensorRT、ONNX Runtime 和 OpenCV 版本。 |
| 中科语翼整包构建 | 需要完整 `app_m30` Android 母工程、原签名流程及构建环境。Gitee 提供补丁，不能单独产出可覆盖安装的 APK。 |
| 本地联合验收 | 核对旧航线、语音、拍照、编队、返航和接管回归，交付差异报告、APK、机载包、部署清单及回退方案。板端 GPU 性能和实飞行为单列待测。 |

先完成本地阶段，再分别请求确认设备备份、双端替换和停桨验证、实飞及远程推送。备份必须验证可恢复性。推送前确认 GitHub 或 Gitee 目标、分支和模型范围。现阶段未执行上述操作。
