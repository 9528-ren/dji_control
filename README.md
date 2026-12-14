# dji_control — 机载 PSDK 载荷程序（妙算3 / Manifold 3）

大疆 PSDK 载荷工程：MOP 指令服务、语音飞行脚本、编队、视觉跟踪、航迹执行、云台控制、ROS 桥与网页服务层。
运行于机载妙算3（Ubuntu/arm64），由 `m3-mop-r1.service` 等 systemd 服务拉起，可执行文件 `m3_widget_gimbal_voice_flight`。

## 分支分工（2026-12-14 起）

| 分支 | 内容 |
|---|---|
| `main` | 合并主线：完整保留网页服务层 + 语音侦察基线 + R7.3 固定基准编队 |
| `psdk-400` | **M400（2号机）部署分支**：当前代码 + M400 云台配置 |
| `psdk-m4e` | **M4E（3号机）部署分支**：当前代码 + M4E 云台配置 |
| `msdk` | 遥控器 App / MSDK 侧代码（Kotlin 工程） |
| `server` | 网页控制台与腾讯云服务器端代码（index.html / m3_relay.py / asr 服务） |

`psdk-400` 与 `psdk-m4e` 的**代码完全相同**，唯一差异是云台配置
`native/source/cfg/m3_gimbal.cfg`（运行时模板 `native/runtime/cfg/m3_gimbal.cfg` 同步）：

| 字段 | psdk-400（M400/2号机） | psdk-m4e（M4E/3号机） |
|---|---|---|
| `gimbal_mount_pos` | `0`（自动探测挂载位） | `1`（主云台 E1） |
| `serial_number` | `M3WGTGIMBAL0004` | `M3WGTGIMBAL0003` |

其余 cfg 字段两分支一致。改代码时先在 `main` 改，再同步到两个机型分支（只允许 cfg 差异）。

## 本仓库目录布局

两分支沿用仓库统一布局，本次更新的载荷源码位于 **`native/source/`**：

| 目录 | 内容 |
|---|---|
| `native/source/` | 当前机载 PSDK 载荷源码（本次同步至 main@cdcb3e8，入口 `module/mop/MopCommandServer.cc`） |
| `native/runtime/` | 运行时脚本与配置模板（cfg 已按机型同步） |
| `clients/`、`workspace/`、`docs/`、`provenance/`、`release/` | 仓库既有资料，本次更新原样保留 |

`main` 分支为扁平载荷树（无 native/ 前缀），内容与 `native/source/` 同源。

## 部署注意（重要）

- **设备上实际运行的 cfg 以设备为准**：部署可执行文件时不要覆盖设备上的 `cfg/m3_gimbal.cfg`，
  否则云台挂载探测失效、可能触发 0xE1 错误。仓库 cfg 只是各机型的默认模板。
- 交叉编译产物不含 TensorRT 检测（识别恒 0）；需要检测功能时在设备上原生编译
  （`-DMAICRO_ENABLE_TENSORRT=ON`）。
- 机号（1/2/3）由设备侧配置/服务参数决定，不在本仓库代码里写死。

## 编译

- 本地/交叉：`build.sh`、`build_cross.sh`（arm64 工具链见 `cmake/`）
- 设备原生：在妙算3 上 cmake + make，TensorRT 开关如上

## 关联

- 遥控器 App 源码见 `msdk` 分支；网页/服务器代码见 `server` 分支。
- 提交署名 9528-ren；推送经构建机中转（WSL 直连 GitHub 不通）。