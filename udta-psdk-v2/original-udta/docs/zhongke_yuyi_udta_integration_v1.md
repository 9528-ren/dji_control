# 中科语翼 × UDTA 集成方案 V1

2026-12-22 · 设计评审稿 · 已完成源码比对，尚未集成、编译或连接设备

## 1. 建议的交付形态

在中科语翼现有页面完成检测、点选、锁定、云台随动和跟飞授权。妙算 3 保留原工程的 PSDK 主程序、任务调度和控制权管理，新增一个仅负责视觉计算的 Python 进程。沿用原工程的 MOP 8888 通道，遥控器继续显示原生图传。飞行和自动云台指令统一经原工程的任务调度发出。

这条路线需要把 UDTA 的 Java 跟飞算法移植到 C++。代价是要逐帧核对两个实现，好处是能沿用已有语音、航线、编队、返航、停止和接管机制，视觉结果也无需往返遥控器才能参与控制。DJI 将 MSDK、PSDK 和遥控器都列为控制权主体，申请、确认、丢失与释放均要显式处理。参见 [DJI PSDK 飞行控制](https://developer.dji.com/doc/payload-sdk-tutorial/en/function-overview/advanced-function/flight-control.html)。

## 2. 代码基线与构建条件

### 中科语翼

已比对 [Gitee DJI-PSDK 的 master 提交 68c3c5b](https://gitee.com/seven_2024/DJI-PSDK/tree/68c3c5bc1420da72e130be2eada862f9395894d7)，版本 R7.3。以下路径均相对该仓库。

| 位置 | 核对结果及处理 |
|---|---|
| `dji_route_gimbal_simple_20261203/psdk/` | 现役 C++ 工程。以此为主修改，入口为 `app/m3_widget_gimbal.cc` 和 `module/pipeline/Pipeline_M3Gimbal.cc`。 |
| `dji_voice_recon_20261204/` | 发布工程。其 `psdk/` 和现役源码内容一致，仅三个脚本的可执行位不同。同步生成发布副本、补丁及校验清单，验证从干净 R7.3 升级和独立构建两种路径。 |
| `android_patch/new/app_m30/src/main/java/com/airia/drone/m3/` | 包含标题为“中科语翼 · 人员跟踪”的 `VisualFollowActivity.kt` 及其协议、语音、通信代码。仓库只提供 Android 补丁。构建脚本要求完整 Gradle 工程及 JDK 11，目标为 `:app_m30:assembleDebug`。 |
| `build_psdk.sh`、`runtime/`、`remote_install.py` | 主程序通过动态库使用旧 YOLOv5s。构建、运行库、安装校验均有旧模型或功能标记依赖。需要同步更新，禁止通过删除校验来绕过失败。 |

在本机所查路径中未找到完整 `app_m30` 主工程、PSDK 3.17/3.18 头文件和原脚本指定的 NVIDIA GCC 9.3 ARM64 工具链。开始完整构建前需定位同事电脑或构建机上的对应版本、Android 签名流程和本地凭证注入方式。优先复用已有构建环境。密钥和证书私钥留在原环境。现有远端构建脚本会原地应用补丁，评审阶段不运行。

### UDTA

当前目录没有 Git 提交记录。以 12 月 21 日运行日志和文件 SHA-256 固定可追溯版本。以下均为本地材料，不代表设备当前安装状态。

| 项目 | 已核对的依据 |
|---|---|
| 遥控器 | [build.gradle](../deployment/rc_plus2/msdk/build.gradle) 为 `0.24.12-msdk`，版本号 44。以 [ImageFollow.java](../deployment/rc_plus2/android/ImageFollow.java)、`GimbalFollow.java`、`AutoLock.java`、`FieldVision.java` 和 `MannequinFlight.java` 的现行调用路径为准。 |
| 板端主程序 | [12 月 21 日启动记录](../output/flight_1221_threshold/board.jsonl) 中 `field_vision.py` 与 [field_priority.py](../deployment/rc_plus2/board/field_priority.py) 的哈希均以 `16eabc4e` 开头，完整值一致。通用 `run_live.sh` 仍指向另一份 `field_server.py`，不能直接沿用。 |
| 无人机复核 | 日志中的 `guarded_uav.py` 与 [installed_guard.py](../output/flight_check_20261217/installed_guard.py) 完整哈希一致，前缀 `c80d37c8`。当前源码目录同名文件为 `b79f35f5`。以日志匹配版建立对照，对另一版本单独做差异测试。 |
| 模型 | [R3 清单](../output/uav_follow_fix_20261210/manifest.json) 和其中主检测、辅助检测、复核三个模型均找到哈希匹配文件。另已核对 [idle_fast.py](../output/flight_check_20261217/idle_fast.py) 所需四项加速资产。已定位人员、UAV、LETrack 冷启动及连续跟踪 ONNX 文件，仍需核对部署版本及板端运行环境。 |

R3 主、辅模型在本地都叫 `detector.onnx`，分属相邻目录 `UDTA_training/field_adapt_20261209_r2/export/` 与 `field_adapt_20261209_r3/export/`。按清单分别映射成 `primary_one_to_one.onnx` 和 `detector.onnx`。复核模型位于 `UDTA_validation/uav_follow_fix_20261210/export/`。加速资产来自 `output/afod_20261215/` 和 `output/r3_20261216/`。生成模型清单并逐项核验，不整目录复制输出、训练数据或日志。

## 3. 具体替换点

| 环节 | 原工程位置 | 实施方式 |
|---|---|---|
| 遥控器 | `DiyuPilotUi.kt`、`VisualFollowActivity.kt`、`TrackCameraView.kt` | 保留原入口、布局风格和预览。增加人车优先、搜机、手动点选、自动锁人/车、解除、云台开关、分目标停止阈值和跟飞确认。区分已锁定、已授权、已取得控制权和已交还。 |
| 取流和推理 | `VisionService.cc`、`YoloTrtDetector.cc`、`runtime/` | 由原 PSDK 独占 Liveview。保留 RGB 转 BGR 和 H.264 解码路径，将解码与旧推理解耦。把 UDTA 的预处理、检测、LETrack、遮挡处理和复核封装在拟新增的 `runtime/udta/`。不启动第二套 `mop_priority.c` 或 `run_mop.sh`。 |
| 身份管理 | `VisionFollowBridge.h`、`VisualTrackStore.h` | 旧代码过滤 `classId != 0`，且会自行关联目标。改为接收 UDTA 已确认身份和跟踪状态，移除二次关联。点选用会话、帧号和候选编号，锁定后使用 UDTA 的 `track_id`。 |
| 通信 | `MopCommandServer.cc`、`M3WidgetController.kt`、`M3TrackProtocol.kt`、`VisualFollowProtocol.kt` | 在 `TRACK_CAPS` 增加版本能力，扩展指令、状态和检测帧。保留停止与心跳。原 `VDET` 只接受数字 ID 和 COCO 类别，新格式明确区分 UAV、候选、锁定和允许跟飞。版本不匹配时禁用新跟飞并提示原因。 |
| 跟飞 | `VisualFollowMission.h`、`FlightController.cc`、`ControlHandover.h` | 替换旧速度、过顶恢复、失锁滑行和云台计算。复用飞行线程、任务互斥、遥测检查及控制权交还，把 UDTA 的预览、身份、姿态、电量、定位、接管和授权条件逐项映射到两端。 |
| 语音侦察 | `M3WidgetControlActivity.kt`、`ReconPreparation.h` | 保留机号、方位、转向和扫描，统一走新检测和锁定。建议首版锁定后等待飞手确认平移。原版语音侦察会自动进入跟飞，这是需要评审的行为变化。 |

### 三项接口约束

1. **图像与时序**。板内采用有界共享内存传递解码帧，Unix 域套接字传递控制和结果。保留原始采集时间、流代次、有效画面区域和镜头状态。按 UDTA 的 1280×960 等比填充规则对照回放。解码后只取最新可用帧，禁止在飞控线程等待推理。实时标志由真实取流链路产生，回放不能获得飞行权限。
2. **链路和目标**。广角只回传必要元数据，镜头切换、重连和算法重启均废止旧选择。保留固定 3× 无人机的同帧配对、`uav_roi_v1` 和 `flight_qualified` 检查。优先验证紧凑配对，必要的图像复核另行限流，停止和心跳优先。车辆只支持广角。多目标歧义转手选，禁止用候选序号持续跟踪。
3. **控制与退出**。锁定、云台随动、飞行授权独立。将飞手暂停、拨杆、页面退后台、预览失效等信号纳入有效期有限的许可。失去有效观测即停止平移，持续失效按对应类别退出。达到阈值、触边、身份变化、近垂直居中等终止条件后，仍持权时执行停止并交还，已被接管则不再抢权。终止后不自动恢复平移。交还未确认要明确显示。

旧版速度参数范围为 0.2–2.0 m/s，框高范围为 15%–65%。UDTA 对人、车辆和无人机使用不同的框占比定义，车辆默认 12%，广角无人机默认 5%。两端都要更新参数校验并隔离旧偏好。最新人车算法取消接近阈值时的预减速，保留自适应速度。离线原样比对，实机速度上限另行评审。框占比不能推算安全距离。

## 4. 分阶段验收

| 顺序 | 本地交付物 | 通过条件 |
|---|---|---|
| 1. 固定基线 | 本地集成分支、源文件与模型清单、R7.3 原版构建记录 | 明确 Android 母工程与补丁是否匹配，建立两端原版测试结果。缺少环境时先做纯算法和模拟协议，完整编译保持待验。 |
| 2. 视觉回放 | 独立视觉进程、录制视频和选框事件回放、候选及身份差异报告 | 覆盖广角人车、多人同类、车辆类别抖动、交叉遮挡、空场、搜机与 3× 配对。相同输入逐帧核对框、选中身份及复核资格。随机 UUID 按同一轨迹映射比较。 |
| 3. 两端联调 | Kotlin 协议测试、模拟 MOP、C++ 任务测试 | 旧端混连、重复或迟到命令、过期帧、镜头切换、视觉进程崩溃、链路拥塞均不得触发错误跟飞。旧航线、拍照、编队、返航、语音停止、RTK 与云台优先级回归通过。 |
| 4. 控制对照 | Java 与 C++ 同输入回放、无输出的模拟飞控日志 | 使用相同单调时钟，区分 UDTA 的 100 ms 计算与原工程 50 ms 任务循环。逐帧对照北东速度、云台轴向、限幅、停止原因和交权。检查授权迟到、断链与手动接管。所有停止事件不晚于对照，禁止未授权输出。 |
| 5. 打包 | 中科语翼 APK、ARM64 主程序、视觉运行包、校验清单、回退说明 | 原工程和发布副本内容一致，补丁和发布哈希有效，APK 签名、机载架构、模型和运行库校验通过。更新 `RELEASE.json`、两端补丁清单、`verify_apk.py` 及构建安装检查。 |

回放可复用 [UDTA 跟飞测试](../deployment/rc_plus2/tests/run_person_follow_replay.sh)、[12 月 21 日回放目录](../output/flight_1221_threshold/) 和 R7.3 的 `tests/run_follow_tests.sh`、`run_native_tests.sh`、`run_kotlin_tests.py`。先给出通过、失败、未测三类结果。历史 [0.24.12 地面对照](../output/flight_1221_threshold/ground/VERIFICATION.md) 记录约 10.2 Hz、P95 估算帧龄 297 ms，只作为后续同条件对照。新集成版的板端负载、真实延迟、控制权切换和实际制动均需单独验证。

## 5. 本地验收后分项确认

1. **确认备份范围及设备**。取得同意后核对目标遥控器、机号、包名、版本和签名。备份 APK 及可导出的设置，记录无法导出的数据。妙算 3 备份当前二进制、模型、运行库、配置、航线、服务、覆盖配置及软链接。核对摘要和可恢复性，确认同签名降级路径。签名不符时停止覆盖，禁止直接卸载清数据。
2. **确认替换和停桨联调**。备份核验完成后提交变更清单，再经同意切换单套设备。先禁用飞行输出，核对版本、图传、框、身份、控制链路和非视觉功能。失败则成对恢复，核验原服务及原应用。实飞不包含在此步骤内。
3. **确认上传**。所给地址为 Gitee。推送前确认 GitHub 目标地址或是否改为 Gitee、分支及模型发布范围。只提交必要源码、测试、说明和允许发布的资产清单，排除凭证、签名材料、设备备份、现场影像与日志。建议先推集成分支供评审。
