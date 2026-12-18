# dji_control — 妙算3 机载 PSDK 载荷（M4E / M400）

大疆 Payload SDK 机载程序，运行于妙算3（Manifold 3 / tegra-ubuntu），通过 MOP 通道与
遥控器 App（MSDK）通信，接收网页控制台经云端中转下发的指令，完成航迹飞行、视觉跟踪、
找箱拍照、语音编队等任务。本树为**权威源码**（WSL 维护，设备上原生编译部署）。

- GitHub：`9528-ren/dji_control`，本树对应 `main` 分支（扁平 PSDK 树）。
- 姊妹分支：`msdk`（遥控器 App 工程）、`server`（网页/服务器快照），统一布局见各分支 README。
- 最近更新：2026-12-18（找箱任务暂停/恢复/停止；统一技能包、本地 Qwen 自然语言规划与网页 3D 离线仿真控制台）。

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
| cfg/ | m3_gimbal.cfg（**M4E 默认模板**：mount=1/0003；M400 设备用 mount=0 自动探测/0004，部署时不覆盖设备 cfg）；skill_planner.json（规划服务公共配置，本机路径见 `*.local.json`） |
| skill/ | 统一技能包、Qwen 自然语言规划与执行服务、直连 NetBridge CLI；13 技能说明位于 `skill/specs/`，回归测试位于 `skill/tests/` |
| prompts/ | 自然语言规划提示词及历史参考导出（`prompts/reference/`） |
| wwwroot/m3/ | 本地网页控制台、技能适配（`skills.js`）与离线 3D 多机物理/视觉仿真（`simulator.js`） |
| script/ | 机载服务脚本、网页与模型启动器（`start_web_demo.command`）、规划回归脚本（`verify_skill_planner.py`） |
| tests/ | C++ 单测（找箱状态机、搜人跟踪等，g++ 直接编译，见下） |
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

---

## 网页调用技能与 3D 离线仿真

在项目根目录运行：

```bash
./script/start_web_demo.command
```

打开 <http://127.0.0.1:18840/>，使用「统一技能 · 仿真模拟 / 实机」面板：选择目标机，输入自然语言，点击「生成任务计划」，核对模型列出的目标、顺序和参数后确认执行。支持全部 13 个技能与 7 个基础飞行动作（起飞、相对移动、转向、悬停、等待、降落、返航），目标机为 1–3 号机；也可展开「按参数调用单个技能」。此服务不提供腾讯云语音识别或旧的 `/api/ai/plan`。

可输入「1号机起飞10m，向前飞行10m，向右转90度」「1号机，2号机，3号机起飞，并以1号机为基准，组成上下编队」「解散编队」「3架飞机返航」「让1号机开启人员识别」「以2号为领机，1号和3号左右伴飞，间距4米」。没有点名时使用当前选择的飞机。生成计划不会执行任务；确认后顺序投递并逐条标注实时执行状态。返航任务优先级最高：不抢占运行中的有限步骤，但可结束持续性任务（编队/伴飞/跟踪/侦察）并启动返航，返航期间不可被其他任务打断。

启动器同时管理项目专用的 Qwen3-1.7B-emerge-planner-v9 Q8_0 服务（默认 `127.0.0.1:18774`）：启动前核对 SHA-256，4096 上下文、GPU 卸载、单槽，关闭思考。公用配置在 `cfg/skill_planner.json`，本机模型路径放在不纳入 Git 的 `cfg/skill_planner.local.json`：

```json
{"model_path":"/absolute/path/to/Qwen3-1.7B-emerge-planner-v9-Q8_0.gguf","llama_server":"/absolute/path/to/llama-server"}
```

点击顶部「仿真模拟」或右侧「仿真模拟控制台」中的「开启3机仿真」可离线验证。内置仿真器（`wwwroot/m3/simulator.js`）提供交互式 3D 四旋翼立体编队视口（支持拖拽旋转、缩放、3D 轨迹与编队间距连线）、多机高度剖面、虚拟相机视野与 VDET 人员检测框，并预留了本机 DJI Assistant 2 状态桥接入口（`GET /api/skills/assistant2-status`）。仿真与实机共用 Python `RuntimeSkills` / `FleetRuntime` / `PlanExecution`、参数校验及回执流程；离线仿真设备只模拟协议和运动，不执行真实识别或实飞。

### 统一技能包与独立 CLI

`skill/` 包含 13 个技能及 7 个基础飞行动作的目录、规划 Schema、运行时、网页服务与直连 NetBridge 的 JSONL 入口；各技能的人类可读 `SKILL.md` 说明统一位于 `skill/specs/`。提示词文本位于 [prompts/](prompts/README.md)，由 `skill/prompts.py` 加载。

4 个视觉技能和 7 个预设脚本通过现有 `FOLLOW_*` / 严格 `VOICE` 协议执行。通用编队、伴飞通过实时 `NAV3` 统一高程和 `ATT` 姿态生成完整无冲突航线，使用现有 `PUT/PTP/PTE/EXEC/STAT/TRACK_STOP` 连续执行；检查 2 米路径间距、3–12 米编队间距、1–20 米相对高度与 40 米目标距离。

脱离网页直接调用实机：

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -r skill/requirements-upstream.txt
.venv/bin/python -m skill.device_cli --aircraft-id 1 --url ws://127.0.0.1:8766
.venv/bin/python -m skill.fleet_cli --devices devices.local.json
```

详细接口与示例见 [技能包说明](skill/README.md)。

### 技能与规划回归验证

```bash
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s skill/tests -p 'test_*.py'
PYTHONDONTWRITEBYTECODE=1 PYTHONPATH=. .venv/bin/python skill/tests/verify_netbridge.py .
PYTHONDONTWRITEBYTECODE=1 python3 script/verify_skill_planner.py
```