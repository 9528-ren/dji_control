# m3_web_server — 无人机网页控制台与服务器代码

本仓库收拢腾讯云 Windows 服务器（115.159.157.186）上的网页/服务端权威代码，
目录结构与服务器保持一致，便于比对与回滚。首次入库：2026-12-14；最近更新：2026-12-18。
对应 GitHub 分支：`9528-ren/dji_control` 的 `server` 分支（扁平快照）。

## 目录与服务器映射

| 仓库路径 | 服务器路径 | 说明 |
|---|---|---|
| wwwroot/m3/index.html | C:\wwwroot\m3\index.html | 公网控制台：航迹编排、语音编队、视觉跟踪、找箱技能、任务暂停/恢复/停止 |
| wwwroot/m3/ai-planner.js | C:\wwwroot\m3\ai-planner.js | 大模型任务规划前端 |
| wwwroot/m3/box-inspection.js | C:\wwwroot\m3\box-inspection.js | 找箱技能：方位口令解析（东偏南20°等）→ BOX_START_V3 |
| wwwroot/m3/voice-skill-chain.js | C:\wwwroot\m3\voice-skill-chain.js | 语音技能链：机号→转向→任务三段分解（相对转角拍箱子/跟踪人） |
| wwwroot/m3/voice-person-search.js | C:\wwwroot\m3\voice-person-search.js | 方位搜人：自动跟首人+全框+点选跟踪 |
| wwwroot/m3/voice-object-search.js | C:\wwwroot\m3\voice-object-search.js | 语音目标搜索 |
| wwwroot/m3/object-search-catalog.js | C:\wwwroot\m3\object-search-catalog.js | 目标类别目录 |
| wwwroot/m3/vision-task-settings.js | C:\wwwroot\m3\vision-task-settings.js | 视觉任务参数面板 |
| wwwroot/m3/m3-root.cer | C:\wwwroot\m3\m3-root.cer | TLS 根证书（公钥，可分发） |
| frp/m3_relay.py | C:\frp\m3_relay.py | 8770 中转：设备认证、指令白名单校验、状态转发 |
| asr/ai_planner.py | C:\asr\ai_planner.py | 大模型规划服务 |
| asr/m3_web_tls.py | C:\asr\m3_web_tls.py | HTTPS 网页服务（443，登录门禁，根目录 C:\wwwroot\m3） |
| asr/m3_watchdog.py | C:\asr\m3_watchdog.py | 服务守护脚本 |

## 找箱任务链路（当前版本核心功能）

语音「X号机去东偏南20°拍箱子」→ 算法 skill（box-inspection.js 解析方位）→
`BOX_START_V3`（转向→前飞搜索）→ 找到箱子悬停 `WAIT_CONFIRM` → 网页点「确定」发
`BOX_GO` → 接近俯拍一张 → `SUCCESS`。

- **租约保活**：网页每 1s 发 `BOX_STAT` 续租；机载租约 3.5s，失联自动安全刹停（`link_lost`）。
  任务期间网页须保持前台，浏览器后台节流会导致指令断流触发保护。
- **任务控制**（需载荷 `box_pause_v1`，2026-12-18 起）：
  - 语音「暂停任务」/「恢复任务/继续任务」/「停止任务/中止任务/取消任务」，确认框开着也放行；
  - 语音面板「暂停/恢复/停止」三按钮（`window.m3BoxControl`）；
  - 暂停=原地悬停保留现场（`BOX_PAUSE`→`PAUSED`），恢复=从暂停处继续（`BOX_RESUME`），
    停止=`BOX_STOP` 彻底中止；快门触发后的收尾阶段拒绝暂停；
  - 旧载荷无 `box_pause_v1` 时仅支持停止。
- **技能链**（voice-skill-chain.js）：「3号机往右20°拍箱子」「1号机左转40°跟踪人」
  显式分解为 机号→相对转向→任务 三个 skill。

## 安全约定（重要）

以下文件含密钥/私钥，**永不入库**（已在 .gitignore 排除）：
- asr/ai_config.json（模型 token）
- asr/asr_config.json（腾讯云语音 secretid/secretkey）
- asr/cert.pem、asr/key.pem（TLS 私钥）

历史 *.bak 备份、日志不入库。服务器上 C:\asr\index.html、C:\wwwroot\m3\index_new.html
为旧版/试验副本，不作为权威源入库。

## 关联仓库

- 机载 PSDK：WSL /home/sura/work/dji_control_merged（GitHub 9528-ren/dji_control `main` 分支）
- 遥控器 App（MSDK）：构建机 /home/sura/project/zm4_build_1118_voice（GitHub `msdk` 分支）
- 部署：网页 scp 至 C:\wwwroot\m3\；载荷在妙算3设备上原生编译（TensorRT）

## 安全约定（重要）

以下文件含密钥/私钥，**永不入库**（已在 .gitignore 排除）：
- asr/ai_config.json（模型 token）
- asr/asr_config.json（腾讯云语音 secretid/secretkey）
- asr/cert.pem、asr/key.pem（TLS 私钥）

历史 *.bak 备份、日志不入库。服务器上 C:\asr\index.html、C:\wwwroot\m3\index_new.html
为旧版/试验副本，不作为权威源入库。

## 关联仓库

- 机载 PSDK：WSL /home/sura/work/dji_control_merged（GitHub 9528-ren/dji_control）
- 遥控器 App：构建机 /home/sura/project/zm4_build

## 2026-12-28 当前公网版本与 AI v5

当前公网地址：https://122.51.8.93/ 。本次同步当前服务器源码；账号、语音、模型及中继的私有配置和 TLS 私钥仍需单独配置，不保存在仓库。

- `asr/uav_v5_decision.py`、`wwwroot/m3/uav-v5-decision.schema.json`、`uav-v5-skill-map.json`：模型决策校验及技能定义。
- `wwwroot/m3/uav-v5-executor.js`：按真实载荷回执执行；支持连续位移航迹、导入与读回验证、运行标识关联及终点位置/机头核对。
- `track-library.js`：共享航迹及上传、保存、校验、执行接口。
- `uav-v5-ui.js`、`index.html`：模型规划、上传点数、读回校验、动作完成数、耗时和中止按钮。只有真实回执推进进度；未知进度显示等待。
- 点击“中止任务”会取消规划或后续动作，并发送现有 ABORT/STOP 请求。航迹退出和控制权释放均确认后显示“已确认中止”；未确认时明确提示核对遥控器，不声称飞机已静止。
- 空中 PREPARE 拒绝会显示其要求地面停机的原因；不会自动跳过或放宽飞行准入。

服务器仍使用 `C:\wwwroot\m3`、`C:\asr`、`C:\frp` 路径。模型推理由台式机服务提供，公网服务使用现有私有连接配置。App 和 PSDK 保持各自分支，不在本分支同步。

无需连接飞机的回归检查（Node.js）：

```sh
node --test tests/v5/test_progress_ui.cjs tests/v5/test_legacy_executor.cjs tests/v5/test_motion_executor.cjs tests/v5/test_motion_library.cjs
node tests/v5/test_legacy_library.cjs
```

31 项自动测试及 17 项旧航迹库检查通过。测试使用模拟接口，不操作真机。缓存版本为 `20261228-progress1`。
