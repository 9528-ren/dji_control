# R3 实拍后训与只读测试准备

[12 月 17 日局部复核与重选对照](../output/presence_20261217/report.md)已完成。单次切窗候选待板端复测，形状过滤不默认启用。

[12 月 17 日广角搜索窗对照与现场素材检查](../output/preflight_20261217/report.md)已完成。组合位移补偿仅供离线评估，保留在用版本。
**12 月 16 日地面采集验收更新**　见[试录报告与操作步骤](../output/r3_gate/report.md)。已恢复原版，采集专版未常驻。新数据先按[清单模板](../output/r3_gate/batch.template.json)填写实际信息，用离线标注页生成 review.jsonl，再进入下文的导入流程。不要把地面试录纳入训练。原全图服务实时性未达标。

2026-12-16。当前可进入数据导入、离线后训及回归阶段。暂不能认定后训后即可自主跟飞。保持原服务不变，AFOD 冻结。目标按[方案 A 第 15 节](plan_a_wide_follow.md)分 M4E、M400 以及 5、6 m/s 四组，广角 1×，水平约 20 米。

[最新限频与冷启动复测](../output/r3_budget/report.md)已完成。板端公开片段限频后跳过输入由 51 减到 28，匹配原身份的有效确认仍为 37 次。背景预热改善了第 869 帧重新选取的首次确认，仍在第 944 帧失锁，尚未通过冷启动和跨场景验收。

[实时视频源独立处理验证](../output/r3_isolated/report.md)完成。限频重试稳态 11.99 Hz，帧龄 P95 118.16 ms。仅验证计算负载，不计入身份保持或端到端验收。

[12 月 16 日真实图传复测](../output/r3_live_20261216/report.md)中，现有全图服务的 154 条结果全部超过叠框时限。尚未在图传链路中运行局部跟踪候选版。

[最新低对比度跟踪与持续负载结果](../output/r3_hold/report.md)显示，0007 约 12 Hz 并发复测三轮均跟至片尾，6 Hz 和 Clip 44 仍未通过。仅限只读验证。

[后续板端跟踪与全片并发实测](../output/r3_ready/motion_report.md)

## 本轮定位的问题

* 妙算 3 上的 field_server 和 guarded_uav 与工作区文件哈希不同，板端 Tracking.update 没有 edge_confirmation 参数。测试使用板上已有接口，边缘特殊确认不参与。LETrack 文件哈希一致。[环境指纹与逐帧记录](../output/r3_ready/roi.jsonl)在第 2 行记录版本。未覆盖板上代码。
* 从历史 0007 视频的 839 至 1244 帧按约 12 Hz 取 163 张，工作画布经 JPEG 96 重编码，首张用人工标注框模拟初始化，后续不给模型真值。首帧外仅 27 个时点有框。时间按录像时间戳推进，不含实时排队、全图恢复搜索、遥控器和飞控。下表按 IoU ≥0.5 计分，P95 不含第一个推理样本。不能把快速返回的空结果当成成功跟踪。

| 板端策略 | 162 次中有新确认 | 标注点匹配 | 最后确认原帧 | 全部计算 P95 |
|---|---:|---:|---:|---:|
| 原有多窗口级联，使用 R3 加速后端 |13|2/27|889|140.50 ms|
| 每帧单窗口，失配后扩大 |8|1/27|866|82.53 ms|

单窗口牺牲了确认次数，不选为默认版本。[局部回放结果](../output/r3_ready/roi_summary.json)

本机 CPU 以连续 LETrack 预测引导 480 窗口。独立预测在 27 点中匹配 20 点，检测候选匹配 21 点、1 个未匹配。第 1214 帧预测中心偏移约 76 像素，第 1229 帧超过 400 像素。只允许同帧检测重叠、未过期、未失锁时给出支持；300 ms 没有新证据后仅供重选，禁止以旧框续期。未建模本机计算等待，以上只是定位诊断。严格支持仅匹配 2/27，另有 18 个匹配处于待复核状态。尝试把两路弱框一致也算作证据，首次出现重选提示从第 884 帧推迟至第 909 帧，仍需重选。该分支只保留为诊断，最终脚本只记录弱框，不能刷新身份。[严格结果](../output/r3_ready/local_guided_summary.json) · [弱框试验](../output/r3_ready/joint_summary.json) · [审查逻辑](../deployment/rc_plus2/board/r3_review.py)

### FRED 公开样本的误提示与召回

7 段 147 帧，145 个标注目标。板端运行加速版、现有候选验证和独立单帧获取过滤。未输入人员检测结果，未测真正界面显示。在有目标帧中也可能出现未匹配框。

| 阶段 | 命中 | 未匹配框 | 22 帧空场有框帧 |
|---|---:|---:|---:|
| 原始候选 |14|146|11|
| 验证后 |14|4|0|
| 单帧获取过滤后 |14|4|0|

综合 P95 为 678.79 ms，单独验证 P95 为 258.93 ms。下一步应优先补齐弱目标训练信号，避免在锁定路径同步运行全图验证。保留原方案的失锁重选要求。以上为空场抽样，不形成每分钟误报统计。[实测记录](../output/r3_ready/verify_public.jsonl) · [统计](../output/r3_ready/public_summary.json)

## 新数据工作流

以下命令从项目根目录执行。用新目录保存每次试验，禁止混用旧引擎。现有依赖在项目虚拟环境和本地 ONNX 依赖目录内。

```bash
export PYTHONPATH=output/afod_20261215/deps:output/afod_20261215:.
export OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=2
.venv/bin/python -B -m scripts.plan_a_r3_ingest batch.json output/new_flights
.venv/bin/python -B -m scripts.plan_a_r3_dataset output/new_flights/dataset
.venv/bin/python -B -m scripts.plan_a_r3_train --train output/new_flights/dataset --out output/new_r3
```

batch.json 是数组，每个归档一行对象，路径相对 batch.json。示例仅示字段，训练需两机型各自 D 与 V 的正样本和独立空场。项目 D01–D04 训练、V01–V02 调参、T01–T03 单独封存。地点、源录像、像素哈希跨组重复直接拒绝。另需人工核查近重复、同架次其他视角和误标。预留不同场地，严禁将历史诊断样本或 T 改名为 D。

```json
[{"leader":"M4E","run_id":"E-D01","group":"D01","site":"A","camera":"wide_1x","archive":"E-D01/board","field_log":"E-D01/field.jsonl","reviews":"E-D01/review.jsonl"}]
```

review.jsonl 按实际 board_id、seq 和 index.jsonl 中 work 的 sha256 填写。坐标为 1280×960 去补边后工作画布原坐标，右下角不含。每行标出全部可辨无人机。人工复审确实无目标才可用 empty 和空数组。未知、争议、遮挡不清不导入。保留原归档，训练只导入已选标注帧。完整测试还需要独立身份、位置和时间真值。

```json
{"board_id":"example","seq":123,"pixel_sha256":"替换为工作帧像素摘要","reviewer":"标注员","reviewed":true,"state":"visible","boxes":[[510,350,530,365]]}
```

导入工具逐帧复解 H.264 并校对工作帧、日志和标注。留足无损 PNG 空间。生成全图、320/480/640 局部及原尺度分块，剔除截断标注的裁剪。对填充、未知帧、重复源帧、校验失配、训练文件被改等拒绝继续。默认 5 轮、640 输入、batch 8、AdamW、初始学习率 0.00006，继承现有 R3 权重并校验。参数为起点，用 V 比较原版与候选。导出双头、主干、共享特征和混合精度副本，在 CPU 上用三组输入核对拆分前后输出，不能替代有真值的模型评估。

### 板端独立验证

本机生成新候选专属构建脚本，使用原已固定主机密钥的临时直连。以下仅用于连接就绪、地面空闲的同一台设备。每步成功后再继续，重建耗时可能超过十分钟。构建日志含大段编码，请重定向到新文件。

```bash
set -e
model=output/new_r3/export
.venv/bin/python -B -m scripts.plan_a_r3_bundle "$model" --builder "$model/build.py"
python3 output/r3_20261216/extended.py "$model/build.py" > "$model/build.jsonl"
.venv/bin/python -B -m scripts.plan_a_r3_bundle "$model" --bind "$model/build.jsonl"
.venv/bin/python -B output/r3_ready/frames.py
for task in roi guided verify_public soak; do
  .venv/bin/python -B output/r3_ready/pack.py "$task" "$model"
  python3 output/r3_20261216/extended.py "$model/${task}_payload.py" > "$model/${task}.jsonl"
done
```

回放默认仍使用固定的历史 0007、FRED 和板上地面录像进行回归，不能代替新架次 V/T 评分。候选包只更换检测网络，保留板端 R3 原阈值和原验证器。无需遥控器。已验证原权重重新导出以及 1 轮合成样本训练导出，合成样本仅用于连通性检查，禁止选用其权重。新候选引擎构建及回放尚未实测。

## 还需验证的项目

| 模块 | 建议通过条件及现状 |
|---|---|
| 人工首选 | 每机型 12 次中至少 11 次在 5 秒内完成，误锁 0。当前只用标注模拟首选，缺真实点击和时间戳。 |
| 身份与连续保持 | 可见段每 100 ms 计一个格，正确覆盖 ≥95%，错误身份与旧帧续期为 0。当前历史段未通过。 |
| 时延 | ≥10 Hz 独立有效更新，间隔和采集到决策 P95 ≤150 ms，无更新最长 ≤300 ms。需遥控器同钟测量。全图 400 ms 叠框时限不能替代该标准。 |
| 距离与速度 | 水平距离相对误差 P95 ≤10%，17–23 m 内绝对误差 P95 ≤2 m，径向相对速度误差 P95 ≤0.8 m/s。缺两机独立真值、机型与广角标定。 |
| 失效与重入 | 预测、过期、身份争议不刷新确认。失锁必须人工重选。需结合 S6 离画、重入、断流、重启、错误目标逐项复核。 |
| 稳定性 | 已完整读取 6504 个包，6499 帧有效、5 个无图像包。更长时间内存温升和负载仍需验证。真实图传、控制响应和制动试验另行验收。 |

离线评分命令为 `.venv/bin/python -m scripts.plan_a_r3_windows visible.jsonl`。每个可见窗口以 100 ms 网格提交全部时点，漏检也要有 missing 行，不能仅交命中帧。每格最多计一个新观测，valid_tick_hz 是保守下界，完整原始日志需另算实际更新率。使用同一单调时基，decision_ms 落入当前格，uncertainty_ms 计入帧龄。只处理可见保持窗口，不能作为自动放飞许可。另用 scripts/plan_a_field_batch.py 检查归档、实测地速与距离分档。

```json
{"leader":"M400","run_id":"M-V01","window":"S3","speed_bin":5,"tick_ms":1000,"visible":true,"state":"supported","board_id":"example","seq":123,"identity_ok":true,"source_clock_synced":true,"independent_detection":true,"capture_ms":950,"decision_ms":1010,"uncertainty_ms":5,"iou":0.8,"range_m":21,"truth_m":20,"radial_error_mps":0.4}
```

[46 项测试](../output/r3_ready/tests.log) · [输入验包](../scripts/plan_a_r3_ingest.py) · [数据处理](../scripts/plan_a_r3_dataset.py) · [训练导出](../scripts/plan_a_r3_train.py) · [引擎绑定](../scripts/plan_a_r3_bundle.py) · [按窗计分](../scripts/plan_a_r3_windows.py)
