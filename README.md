# server 分支 — 网页控制台与服务器端代码

本分支存放腾讯云 Windows 服务器（115.159.157.186）上的网页/服务端权威代码快照，
目录结构与服务器一致，便于比对与回滚。首次入库：2026-12-14。

## 目录与服务器映射

| 分支路径 | 服务器路径 | 说明 |
|---|---|---|
| wwwroot/m3/index.html | C:\wwwroot\m3\index.html | 公网控制台：航迹编排、语音编队、机间距离监控 |
| wwwroot/m3/ai-planner.js | C:\wwwroot\m3\ai-planner.js | 大模型任务规划前端 |
| wwwroot/m3/box-inspection.js | C:\wwwroot\m3\box-inspection.js | 箱体巡检航迹 |
| wwwroot/m3/m3-root.cer | C:\wwwroot\m3\m3-root.cer | TLS 根证书（公钥，可分发） |
| frp/m3_relay.py | C:\frp\m3_relay.py | 8770 中转：设备认证、指令校验、状态转发 |
| asr/ai_planner.py | C:\asr\ai_planner.py | 大模型规划服务 |
| asr/m3_web_tls.py | C:\asr\m3_web_tls.py | HTTPS 网页服务 |
| asr/m3_watchdog.py | C:\asr\m3_watchdog.py | 服务守护脚本 |

## 安全约定（重要）

以下文件含密钥/私钥，**永不入库**（.gitignore 已排除）：
- asr/ai_config.json（模型 token）
- asr/asr_config.json（腾讯云语音 secretid/secretkey）
- asr/cert.pem、asr/key.pem（TLS 私钥）

历史 *.bak 备份、日志不入库。服务器上 C:\asr\index.html、C:\wwwroot\m3\index_new.html
为旧版/试验副本，不作为权威源。

## 分支关系

- 本分支为**独立根提交**（服务器代码与机载 C++ 工程无共同历史），只在本分支演进。
- 机载 PSDK 见 `main` / `psdk-400` / `psdk-m4e`；遥控器 App 见 `msdk`。