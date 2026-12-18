# 统一技能包与主仓库接口适配

基线：`9528-ren/dji_control` 的 `main@b43b2689e518281b3ea7bbaf88a49b0e10b0ce86`（2026-12-17）。
本包包含13个命名技能：4个视觉技能、7个预设脚本技能、2个通用协同技能定义。
基础飞行动作仍用 `action` 节点，单独列在 `UPSTREAM_ACTIONS`；不是13个技能中的一部分。
`skill/specs/*/SKILL.md` 是面向人的接口说明，程序通过 Python 目录、提示词与 Schema 注册技能，不动态执行 Markdown。

## 分支与合并位置

这个 GitHub 仓库有多个分支，不能把 `main` 的文件清单当作全仓库清单：

| 分支 | 已有内容 | 与本包的关系 |
| --- | --- | --- |
| `main` | 根目录 C++ PSDK、NetBridge、FOLLOW 与 VOICE 协议 | 本次协议适配基线；新增根目录 `skill/`，不改飞控控制回路 |
| `server` | `wwwroot/m3/index.html` 网页、模拟设备回包、箱体巡检演示、云端规划与中转 | 当前项目的网页新增统一技能面板，通过已有连接收发运行时命令，保留中转认证 |
| `psdk-400` / `psdk-m4e` / `msdk` | `workspace/m400/app/skills/` 四个视觉技能与已有运行时；网页控制台有 Assistant 2 仿真入口 | 不能覆盖这个已有 `skills` 包；按分支目录另行引入统一包并保留宿主的模式／会话／确认流程 |

本仓库网页的演示设备与实机通过同一个 Python 技能运行时执行；设备回包由浏览器现有连接转交运行时。独立CLI通过 NetBridge 直连设备。
不自动替换 `psdk-400` 等分支的 `VISION_*` 本机桥接协议；Assistant 2 验证仍需要实际设备环境。

## 注册与后端

| 类别 | 名称 | 执行后端 |
| --- | --- | --- |
| 视觉 | `person_detect`、`person_follow`、`directional_recon`、`visual_stop` | `RuntimeSkills` → `VisionControl` → `TRK/FOLLOW_*` |
| 预设脚本 | `flight_prepare`、`flight_ascend`、`flight_depart`、`formation_front`、`formation_vertical`、`formation_origin`、`flight_stop` | `RuntimeSkills` → `PresetFlightControl` → `TRK/VOICE` |
| 通用协同 | `formation`、`escort` | `FleetRuntime` → 统一高程／路径检查 → `PUT/PTP/PTE/EXEC/STAT/TRACK_STOP` |

## 网页与协同入口

在项目根目录运行 `./script/start_web_demo.command`，打开 `http://127.0.0.1:18840/` 的「统一技能 · 仿真模拟 / 实机」与「仿真模拟控制台」面板。先连接机位或开启离线 3D 仿真模式，再选择面板内的目标机和自然语言任务／单个技能，预览、核对模式并确认调用。

该入口现在还启动本项目专用的原Qwen3-1.7B-v9 Q8_0模型。自然语言使用 `/api/skills/plan` 生成只包含当前13技能的计划，通过 `plan-preview`、`plan-execute` 确认后执行。`plan-status` 返回逐步回执；`plan-heartbeat` 每秒续租；`plan-cancel` 取消剩余步骤并核对停止；`plan-preempt` 将控制交给原按钮，避免旧任务的停止指令覆盖新控制。

顺序执行器核对预设request_id和终态后才进入下一阶段，等待检测就绪后再执行后续视觉技能。持续跟踪或协同放在末尾，连续escort节点合并为一个关系批次。模型超时、回包未知、阶段失败、租约过期或设备连接更换时不重发运动指令，并取消剩余步骤。模型输入使用原组合提示词，原句保持不变；原始JSON与耗时会返回网页。

服务 `skill.server` 提供 `/api/skills/catalog`、`session`、`bind`、`io`、`preview`、`execute`、`heartbeat`、`status`、`stop`、`preempt`、`close`。浏览器使用服务生成的会话和连接代次转发回包；模拟／真机混合目标、连接更换、预览超时或重复执行会被拒绝。原有WebSocket令牌和1号机签名授权仍由原网页执行。技能请求采用保留的9位数字rid，预设request_id仍为32位十六进制。原控制按钮接管时，先通过preempt撤销协同任务并丢弃其待发命令，再发送手动指令，防止旧任务的停止命令覆盖新控制。

编队／伴飞通过 `FleetRuntime` 使用1.5秒内的 `NAV3` 同一高程、相对高度、`POS/ATT` 朝向、固定解和空中状态计算站位。使用各僚机自己的地面高程换算目标相对高度；拒绝交叉路径、2米以内的路径间距、超过40米的目标或超出1–20米的目标相对高度。不自动起飞。

持续协同直接投递经路径安全校验的完整连续航线，确认到位后按领机新状态动态更新站位；每次执行重新校验路径。网页每秒续租，3秒超时不再追加目标并尝试 `TRACK_STOP`。网络断开时最后已受理的航线可能继续完成；不保证失联后的立即机载刹停。站位检查仅覆盖已绑定设备，不能感知场内其他障碍。

脱离网页时运行 `.venv/bin/python -m skill.fleet_cli --devices devices.local.json`。该私有JSON文件使用机号字符串映射到实际NetBridge地址。stdin逐行接收：

```json
{"operation":"preview","step":{"op":"formation","ids":[1,2,3],"leader":1,"shape":"line","spacing":4}}
{"operation":"execute","step":{"op":"formation","ids":[1,2,3],"leader":1,"shape":"line","spacing":4}}
{"operation":"heartbeat","lease_id":"使用execute回执中的lease_id"}
{"operation":"status"}
{"operation":"stop"}
```

调用方需每秒续租。CLI的execute表示调用方明确请求执行该step，执行前仍重新校验实时导航和路径；preview本身不发送飞行指令。持续协同停止后再修改关系，不热替换正在执行的任务。

`registry.plan_schema()` 将三类技能与基础动作放在统一 `steps` 中。
视觉／预设脚本节点为 `{"skill":"名称","args":{...},"ids":[1]}`；通用协同节点保留现有 `op` 格式。
设备执行器也接受规划器正规化后附带同名 `op` 的节点，冲突的 `op` 会被拒绝。
`ids` 在单机设备入口可省略，省略即该实例绑定的飞机；显式提供时只能是绑定机号的单元素数组。
`flight_depart.args.role` 必填且需与绑定机号一致；变阵可省略 role 沿用出发角色。

模型使用系统提示词加 JSON Schema，返回 JSON `steps`，当前不是 tools/tool_calls 请求。
统一目录在 `visual_catalog.py`、`preset_catalog.py`、`swarm.py`；`prompts.py` 提供相应提示词：`DEVICE_PROMPT` 包含单机／视觉／预设指令，`SWARM_BASIC_PROMPT` 另含通用协同规则。
模型规划结果仍需宿主审核、路由到正确后端，不能把 `action` 或通用协同节点直接传给机载技能执行器。

## 实机接口

| 技能 | 发送命令（每次请求使用独立 rid） |
| --- | --- |
| person_detect | `TRK,<rid>,FOLLOW_DETECT` / `FOLLOW_DETECT_STOP` |
| person_follow | `TRK,<rid>,FOLLOW_START,<epoch>,<id>,<speed>,<height_fraction>` |
| directional_recon | `TRK,<rid>,FOLLOW_RECON,<heading>,<speed>,<height_fraction>` |
| visual_stop | 依次 `TRK,<rid>,FOLLOW_STOP`、`TRK,<rid>,FOLLOW_DETECT_STOP`，任一失败不报告成功 |
| 预设脚本 | `TRK,<rid>,VOICE,<PREPARE/ASCEND/DEPART/FORM_FRONT/FORM_VERTICAL/FORM_ORIGIN/STOP>,<request_id>[,<role>]` |

普通预设顺序：准备 → 升高 → 出发 → 前后变阵 → 上下变阵 → 归位。
准备会从地面起飞到本次起飞点以上约1米，升高再上升1米；出发使用主仓库固定场地、33°航向与场地地面基准以上7米的目标，不是任意地点的相对前进。
变阵使用固定5米偏移和合法阶段转换；归位回到出发后的站位，不是地面起飞点。
停止只请求中断／制动悬停，不降落。主仓库脚本各机独立执行，没有本包提供的三机同步机制。

本包选择严格 `VOICE`；网页原有 `VOICE_LATEST` 路径能绕过部分阶段检查，本包不自动采用它。
机载状态、任务互斥、遥测和控制权仍由原 `FlightController/TaskWorker` 校验。
预设状态用 `TRK,<rid>,VOICE,STATUS` 查询：准备以 PREPARED 结束，升高以 READY 结束，出发／变阵以 COMPLETE 结束，停止以 HELD 结束。
宿主应核对 request_id 和状态后再投递下一阶段；拒绝、失败或超时不自动补动作或重试。

人员跟踪使用新鲜 `VDET` 的 epoch 和 ID；未指定编号时只接受唯一人员，不使用后端自动择优选择简写。
检测快照本机停留时间加源帧年龄不超过1200毫秒。速度默认显式发送0.5米/秒，画面比例0.35，覆盖主仓库1.0米/秒的底层缺省值。
定向侦察必须提供0–360（不含360）方向，封装原地搜索接口，尚未开放平移搜索 `FOLLOW_RECON_V2`。
停止视觉任务不停止独立 OBSERVE 或 BOX 任务；宿主负责取消尚未投递的视觉计划。

### 回执与心跳

`accepted:true, completed:false` 表示受理，不表示检测就绪、已开始运动或已释放控制权。预设回执保留机载 stage 与 request_id；阶段错误原样返回。
视觉任务返回 `lease_id`；宿主每1秒用原 `session_id` 和 `lease_id` 调用 `heartbeat`，本地租约3秒到期后不允许复活，底层5秒租约到期负责退出。
核心运行时没有后台自动续租；网页宿主每秒用原会话调用。切换任务、关闭识别或停止时撤销本地心跳所有权。心跳会先核对后端仍在跟踪。
这些是本适配器内的所有权约束：原协议不校验跨客户端会话，其他直连客户端仍可抢占任务或发 FOLLOW_PING，不能声称实现了机载跨会话排他锁。

WebSocket 单接收线程按 rid 匹配回执，持续收取 VDET。断线清除快照，连接不自动重建，运动请求不自动重发。
`request_timeout` / `send_failed` / `connection_lost` 可能意味着指令已执行但回执未知；先核对机载状态。预设 request_id 可由宿主显式保存，但本包不会因超时自行重发。

## 独立入口

Python 3.10+；实机 WebSocket 入口需安装下列依赖。在仓库根目录运行：

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -r skill/requirements-upstream.txt
.venv/bin/python -m skill.device_cli --aircraft-id 1 --url ws://127.0.0.1:8766
```

上述是入口示例，运行将连接所给地址。主仓库 `[Net Info] enable=1` 才提供网络桥，默认端口8766；本包不改设备配置、不启用服务。
可将完整地址（含设备已配置 token 时的 `?token=...`）保存在进程环境 `DJI_SKILL_WS_URL`，省略 `--url`；WSS 使用系统证书校验。
这是原生 NetBridge 直连入口，不是网页的云端 relay API；后者认证、路由和命令白名单不在本包中适配。

入口从 stdin 连续读取 JSON 行，stdout 每行返回一个结果。仅发送 JSON 中明确指定的调用：

```json
{"operation":"execute","session_id":"operator-1","step":{"skill":"person_detect","args":{"enabled":true}}}
{"operation":"status"}
{"operation":"execute","session_id":"operator-1","step":{"skill":"person_follow","args":{"target_id":7}}}
{"operation":"heartbeat","session_id":"operator-1","lease_id":"使用上次跟踪返回的lease_id"}
{"operation":"execute","session_id":"operator-1","step":{"skill":"visual_stop","args":{}}}
```

预设调用示例（会投递真实预设任务；各行须等待上一步完成后分别发送）：

```json
{"session_id":"operator-1","step":{"skill":"flight_prepare","args":{}}}
{"session_id":"operator-1","step":{"skill":"flight_ascend","args":{}}}
{"session_id":"operator-1","step":{"skill":"flight_depart","args":{"role":1}}}
```

程序内接入：

```python
from skill import RuntimeSkills, TrackClient
client = TrackClient.connect(url)
runtime = RuntimeSkills(client, aircraft_id=1)
# step 为已审核、路由到这架飞机的模型 skill 节点。
receipt = runtime.execute(step, session_id=operator_session)
# 需要显式续租时由该会话调用 runtime.heartbeat(...)。
# 宿主退出时调用 client.close()；此操作不重发运动或停止命令。
```

宿主已有的预览、确认、Assistant 2 会话绑定和停止优先级应在调用执行层之前保留；不应从前端文本直接跳过这些流程。
`RuntimeSkills` 是执行层；`skill.server` 提供网页API，`FleetRuntime` 提供持续协同，`Planner` 和 `PlanExecution` 提供本地Qwen规划与确认后的顺序执行。当前未接入原网页的云端语音识别服务。

## 验证

```bash
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s skill/tests -p 'test_*.py'
PYTHONDONTWRITEBYTECODE=1 PYTHONPATH=. .venv/bin/python skill/tests/verify_netbridge.py /path/to/dji_control-main
```

第一项为设备接口／会话回归。第二项编译并运行主仓库实际 `NetBridge.cc`，仅在回环接口用协议桩响应，验证真实 WebSocket 收发；需要 C++14 编译器和 websocket-client。
协议桩不运行 DJI 飞控、相机或 PSDK，因此不代表机载编译、Assistant 2 或实飞验收。

## 本地合并包

在当前工作区运行 `python3 script/package_skills.py`，生成 `dist/skills-upstream-20261217/skills-main.patch`、源码归档及逐文件SHA-256清单。
文件白名单包含根目录 `skill/`、网页、启动器、README与打包脚本；不包含模型、设备配置、运行日志或其他已有改动。
补丁以 `main@b43b268` 为基线新增这些目录；在目标仓库先执行 `git apply --check /path/to/skills-main.patch` 再审阅应用。
这个包不改写机载C++飞控回路；网页增加统一技能入口，原控制按钮仍保留原调用链。
