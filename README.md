# dji_control — 妙算3 机载 PSDK 载荷（M4E / M400）

大疆 Payload SDK 机载程序，运行于妙算3（Manifold 3 / tegra-ubuntu），通过 MOP 通道与
遥控器 App（MSDK）通信，接收网页控制台经云端中转下发的指令，完成航迹飞行、视觉跟踪、
找箱拍照、语音编队等任务。本树为**权威源码**（WSL 维护，设备上原生编译部署）。

- GitHub：`9528-ren/dji_control`，本树对应 `main` 分支（扁平 PSDK 树）。
- 姊妹分支：`msdk`（遥控器 App 工程）、`server`（网页/服务器快照），统一布局见各分支 README。
- 最近更新：2026-12-18（找箱任务暂停/恢复/停止）。

## 目录结构

| 目录/文件 | 说明 |
|---|---|
| app/ | 入口 m3_widget_gimbal.cc（云台载荷主程序） |
| module/controller/ | 飞行控制：FlightController、BoxSearchMission（找箱状态机）、VisualFollowMission、VoiceFlight、ReconPreparation |
| module/vision/ | 视觉：VisionService（TensorRT/YOLO 检测）、VisualTrackStore、VisionFollowBridge |
| module/mop/ | MOP 指令服务 MopCommandServer（文本协议）、SelfUpgrade 远程自升级 |
| module/vehicle/ | PSDK 飞行器抽象 VehicleDjiPsdk |
| module/pipeline/ | 主流程 Pipeline_M3Gimbal |
| common/ | 配置解析等公共库 |
| cfg/ | m3_gimbal.cfg（**M4E 默认模板**：mount=1/0003；M400 设备用 mount=0 自动探测/0004，部署时不覆盖设备 cfg） |
| tests/ | 单测（找箱状态机、搜人跟踪等，g++ 直接编译，见下） |
| build.sh / build_cross.sh | 设备原生构建 / x86 交叉编译（交叉版无 TensorRT，检测恒 0，仅链路验证用） |
| 3rd_party/ | PSDK 3.17.0、spdlog 等（SDK 与模型权重不入库） |

## 找箱任务（BoxSearchMission，当前核心功能）

状态机：`QUEUED → TURN(转向) → AIM(对准) → DETECT_START → SEARCH(前飞搜索,≤120s)
→ FOUND → [WAIT_CONFIRM 悬停等网页确认] → APPROACH(接近) → HOVER → SHOOT(快门一次,绝不重试)
→ WAIT_PHOTO → RECENTER → SUCCESS`；终态 `SUCCESS / NOT_FOUND / FAILED / STOPPED`。

MOP 动词（网页经 App 桥下发）：

| 动词 | 作用 |
|---|---|
| BOX_START / _V2 / _V3 | 启动找箱（V3 带确认门：找到后 WAIT_CONFIRM 悬停） |
| BOX_STAT | 查状态，**顺带续租**（网页须 ≤1s 轮询） |
| BOX_GO | 确认接近拍照（仅 WAIT_CONFIRM 放行） |
| BOX_PAUSE / BOX_RESUME | 暂停（原地悬停保留现场，状态 PAUSED）/ 恢复（能力位 box_pause_v1） |
| BOX_STOP | 彻底中止并释放控制权 |

安全语义：
- **租约 3.5s**：网页指令断流超租约即 `link_lost` 安全刹停；暂停期间同样查租约。
- 暂停在快门触发后的收尾阶段（SHOOT/WAIT_PHOTO/RECENTER）被拒绝（`box_not_pausable`）。
- 暂停时长补回阶段 deadline，恢复后从暂停处继续；控制权/落地/里程保护照查。
- 能力位 TRACK_CAPS：`box_confirm_v1`（确认门）、`box_pause_v1`（暂停/恢复）。

其他任务能力：航迹执行（TRK/EXEC）、视觉跟踪人（FOLLOW，方位搜人自动跟首人+点选跟踪）、
语音编队（VOICE2）、相对/绝对转向、ROS 桥（M400）、远程自升级（UPG）。

## 构建与部署（设备原生，TensorRT）

在妙算3设备上（源码 /open_app/m3_project/src，增量源 /open_app/m3_update_src）：

```bash
cmake -S /open_app/m3_update_src -B /open_app/m3_project/build \
  -DPSDK_ROOT=/open_app/m3_project/src/vendor/Payload-SDK-3.17.0 \
  -DMAICRO_ENABLE_TENSORRT=ON \
  -DYOLO_DEPLOY_ROOT=/open_app/m3_project/3rd_party/yolov5_deploy \
  -DOpenCV_DIR=/usr/local/lib/cmake/opencv4
make -j6
# 停服务→备份 bin→替换→启动（m3_service.sh stop/start）
```

注意：`PSDK_ROOT` 必须用绝对路径；交叉编译产物无 TensorRT，不能用于真机检测。

## 单测

```bash
P=3rd_party/Payload-SDK-3.17.0
g++ -std=c++17 -O1 -pthread -I. -Imodule -Icommon \
  -I3rd_party/spdlog-1.8.2/include -I$P/psdk_lib/include \
  -I$P/samples/sample_c/platform/linux/common \
  -I$P/samples/sample_c/platform/linux/manifold3 \
  tests/box_search_mission_test.cc module/controller/TaskWorker.cc -o /tmp/box_test
```

找箱回归与暂停用例均输出 `*_TEST_OK`。

## 关联仓库

- 遥控器 App（MSDK）：`msdk` 分支 / 构建机 zm4_build_1118_voice
- 网页与服务器：`server` 分支（控制台、8770 中转、HTTPS/ASR 服务）