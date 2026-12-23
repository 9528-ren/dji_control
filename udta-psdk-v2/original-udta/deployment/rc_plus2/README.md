# RC Plus 2 视觉跟踪 App

4E 主相机把画面交给妙算 3。板端用 manifest 固定的微调 YOLO26-P2 检测无人机，COCO YOLOv5s 提供其余 80 个类别。遥控器显示每个检测框的类别和置信度，可点选其中一个。LETrack 跟踪所选对象，板端按类别、空间连续性和外观相似性复核。COCO 框为蓝色，无人机框为绿色，锁定框为黄色。

## 0.24.4 演示候选

广角默认显示 DJI 原生图传，检测框通过元数据独立刷新。点选仍可手动使用 **同步画面**。3× 和 7× 的同步画面可能随搜索变慢。板端补丁将已点选无人机的同步预览压缩到最高宽 480 像素、JPEG 质量 62，原图仍供推理、跟踪和人工复核使用。

广角点选人员后，App 用检测框脚点、捕获时刻配对的云台姿态和飞控高度估算水平距离。飞手设定高度，地面参考采用起飞平面。开启云台随动后，可授权 **人员约 2 米跟随**。有效估算在 1.75–2.25 米时平移归零。靠近速度上限 0.35 m/s，远离速度上限 0.6 m/s。日志中的 `estimated_horizontal_distance_m` 是估算值，测距精度还需对照实测距离。

点选并复核无人机后，开启云台随动，再授权 **无人机 45° 跟飞**。模式使用已知广角或固定 3× 的 4:3 活动画幅。App 由目标位置和配对姿态计算视线相对水平面的下视俯角，保持本机高度并连续调整水平运动，围绕 45° 工作。飞控权、同一目标身份、当前有效观测及飞手接管仍参与检查。旧帧或失锁时停止平移，视觉链路长时间中断时交还飞控。

当无人机候选与消防栓框显著重叠时，该位置显示 **待核实无人机**，可打开原分辨率截图并人工确认。模型、推理阈值和自动确认逻辑沿用上一版。从实飞日志复现的样本、仿真结果和构建包见 `output/follow_demo_0244/`。当前为电脑端候选。

## 三台设备的操作入口

独立版默认用 DJI 原生视频图传在 RC Plus 2 上显示 4E 画面，MOP 传检测框、状态和点选命令。点击 **同步画面** 可切回同帧 JPEG 与目标框，再点 **流畅画面** 切回原生视频。原生图传暂不可用或画面比例不匹配时自动采用同步预览。Android 包名为 `org.udta.fieldvision`，MOP 使用已在设备上验证的 PAYLOAD 路由和通道 6470。首轮 SDK 注册使用账号申请的 Android App Key，注册缓存可用于后面离线打开。

用三台设备测试时，依次给 4E、妙算 3 和 RC Plus 2 上电，保持 4E 与遥控器正常配对。在遥控器桌面打开 **UDTA 视觉跟踪**，出现 **流畅预览** 或 **同步预览** 后点击画面目标框。点 **导出日志** 保存会话。需要用 DJI Pilot 2 录原片时，先回桌面离开视觉 App，再打开 Pilot 2。

### 云台随动

在 **流畅预览** 中点选目标，看到黄色锁定框后，点 **云台随动 关** 启用。App 按目标横向偏差请求偏航，按纵向偏差请求俯仰。左右随动以云台相对机头的角度回读为依据，首版软件范围为 ±22°。读数缺失或 SDK 拒绝左右指令时，俯仰随动仍可工作。左右只调整云台。靠近画面中央、身份正在重新确认或目标框过期时暂停相应的转动指令。丢锁后显示 **云台等待锁定**。导出的日志中，`gimbal_pitch` 记录两轴指令和 SDK 应答，`gimbal_response` 记录实测姿态。 [Matrice 4 云台规格](https://enterprise.dji.com/matrice-4-series/specs)

### 镜头与自动飞行

通过 **广角／长焦** 请求 MSDK 切换视频源。0.23.0 保留广角入口，新增固定 3× 无人机的同帧 JPEG 控制路径：必须满足镜头倍率回读、画面比例一致、已人工点选确认、`uav_roi_v1` 当前帧复核及 450 ms 时效。7× 和未知倍率不启用自动跟飞。3× 云台步长按标称 35°/84° 视场缩小，实机响应与精确标定仍需验证。切换前退出自动移动并清空遥控器的锁定状态。

点选目标看到黄色锁定框后，开启云台随动。开关记录启用意图，合格观测到达后才下发云台动作。当前云台与平移动作用各自的画面时效，姿态和身份仍需通过检查。平移授权前由飞手手动起飞并设定本机高度；点选目标本身只启动视觉跟踪和人员被动测距。

地面验证身份恢复时，先点选人员蓝框，确认黄色锁定框和“跟踪中”状态出现，再保持约 5 秒。人员走出画面至少 12 秒后返回，等待约 10 秒，期间不要重新点选。保持云台随动关闭，不授权平飞。核对日志中的原 `track_id` 是否保留，以及返回后是否以同一 ID 恢复 `tracking`。始终处于 `idle` 的记录只能证明检测工作，不能作为重识别通过的证据；此步骤也不验证飞控权限或实际飞行。

人员重识别保留首次参照，并最多增加 4 张持续跟踪期间验证过的姿态参照。新增参照要求独立人员、稳定位置与模型一致性、颜色符合原目标且纹理仍能直接匹配首次参照；失锁、恢复候选或人员交叠时不学习。恢复时每个候选须在同一张参照上同时通过颜色距离和纹理几何复核，候选唯一且连续 3 帧确认后才恢复。颜色相似或只有一人入画都不足以恢复锁定。

需要诊断复核延迟时，可在启动板端服务前设置 `UDTA_FOLLOW_TRACE_DIR`。该开关默认关闭，每进程最多保存 450 张原分辨率无损 PNG、实际检测和跟踪器提议及复核数值；点选参考图也单独保留。图像只用于复现本次跟踪故障。`recovery_diagnostics` 日志记录各参照的颜色距离、纹理匹配数和几何内点数。用 `python -m deployment.rc_plus2.tests.replay_follow_trace 轨迹目录 --baseline 旧field_server.py --output 对照结果.json` 可比较关联逻辑，回放复用记录的模型输出，不代表完整推理或实际飞行评估。

### 0.22.4 基础修复（2026-12-10）

正常平移指令按实际调用间隔限制速度向量变化，当前候选值为 0.4 m/s²；观测失效、失锁等待和安全退出仍立即发零速。延迟等待分支清除历史速度，避免新图到达后瞬间恢复大速度。该参数通过离线回归，机身抖动改善程度待实飞确认。

未锁定时，原生预览中的检测框年龄达到 400 ms，会自动改用同帧同步画面供点选。目标被确认且画面年龄不大于 300 ms 后自动返回流畅预览。手动选择同步画面仍优先，自动飞行期间不主动进入这个点选模式。点选时暂停后续画面轮询，板端点选参考图发布后的保留期限为 2 秒，按原序号和原目标 ID 取图；运动仍须通过 450 ms 新鲜观测检查。

同步 JPEG 与元数据均包含实时 `source_age_ms` / `board_wait_ms`。新增 `aircraft_motion` 记录机身实际 NED 速度、姿态及数据年龄，`flight_command` 分别记录限幅前、下发和实际反馈速度。只读监听随飞行监控启停；没有监控的预览会话不能当作机身响应验证。

水平 2 米人员距离控制仍未接入。0.23.0 的 3× 无人机入口已接入，尚未通过实飞动作验收。相关几何关系仍需实际镜头、地面高度参考和脚部可见性标定。地面预览与点选测试不代表实飞通过。复现与证据见 `output/field_review_20261210/person_2m/`，新增大文件在电脑 `/media/stafff/data2/UDTA_validation/`；板端更新与备份在 `/open_app/m3_home_archive/udta_indoor_bench/`，不写入 `/home/dji`。

### 0.23.1 无人机线索复核与选中后局部复核

R3 原始候选保留到日志；独立公开模型仅用于自动确认，每帧最多复核置信度最高的 4 条线索，未通过不当作背景。自动确认框为绿色。默认隐藏其余候选；在 **广角／长焦 → 显示待确认线索** 打开琥珀色框，点框查看源分辨率冻结截图，确认是真机再点 **确认为无人机**。参考图最多有效 8 秒，弹窗最多 6 秒；过期后重新点选。人工确认只启动图像跟踪，平飞仍需独立授权。人工确认数量不得计入模型自动检测指标。

点选无人机后，R3 改用以最后复核框为中心的 320→480→640 自适应局部搜索，返回框始终位于原图坐标。小目标颜色变化时，仅在短时连续、检测与 LETrack 中心一致、候选唯一、外观差异仍在边界内时维持关联。检测掉点不发布锁定/控制观测。大幅转镜、长时丢失或身份歧义保持未确认，不擅自将新目标当作原目标。

0.23.1 修复源图复核弹窗把确认按钮挤出屏幕的问题。板端 `0.23.0-board2` 在已选无人机时将传回的预览宽度限制为 640，检测、跟踪、框坐标和冻结原图仍保留源分辨率。地面 3× 静止真机约 56 秒、353 帧保持同一身份（预览宽度 960 时）；计算中位数 88.6 ms，端到端中位数 336 ms，P95 413 ms。最后的预览压缩补丁在同源图上将 JPEG 字节数中位值减少约 53%，补丁后的真实目标端到端时延仍待复测。

2026-12-10 妙算 3 CUDA 离线回放：82 帧，约 6 fps 逻辑时间；其中 28 帧有历史标注，25 帧正确锁定，3 帧失锁，无锁定框定位到错误位置。含 COCO、R3 局部检测、LETrack、JPEG 的计算中位数约 95 ms，P95 310 ms；不含取流、传输和遥控器 UI 延迟，不代表实飞通过。实验及部署清单在 `output/uav_follow_fix_20261210/`。

MOP 服务工作期间会暂停原有航点测试服务和 USB 台架相机服务。退出 MOP 服务后，启动前原本运行的服务会恢复。妙算 3 的维护命令：

```bash
systemctl --user status udta-mop-field.service
systemctl --user stop udta-mop-field.service
systemctl --user start udta-mop-field.service
```

当前视觉跟踪入口需要在妙算重启后自动运行：

```bash
systemctl --user enable --now udta-mop-field.service
systemctl --user is-enabled udta-mop-field.service
systemctl --user is-active udta-mop-field.service
```

后两项应分别为 `enabled`、`active`。2026-12-08 实机发现该服务处于 `disabled/inactive`，开机仅运行旧航点/语音服务，遥控器反复记录“等待妙算 3 的 MOP 通道”。恢复现有视觉服务后，6470 通道和广角检测元数据恢复，广角→长焦→广角复测通过。长焦使用遥控器原生预览，不能用它有画面来判断妙算检测链路正常。再次出现这一症状时，优先查上述服务状态和最新 `logs/mop-bridge-*.log` 中的 `mop_listen`、`mop_frame`，再查相机与解码。服务自启动配置已核对，断电重启后的恢复仍需单独验证。

独立版 APK 依赖 Android 35 构建平台、Gradle 8.9、JDK 17 和 DJI MSDK 5.20.1。构建时以本地文件注入 App Key。已有台架版本可按后面的命令重建。

```bash
cd /home/stafff/my_work/UDTA
bash deployment/rc_plus2/msdk/build-local.sh
```

- [DJI MSDK 项目配置](https://developer.dji.com/doc/mobile-sdk-tutorial/en/Mobile-SDK/quick-start/user-project-caution.html)
- [DJI MOP 双端接口](https://developer.dji.com/doc/mobile-sdk-tutorial/en/Mobile-SDK/tutorials/sdk-interconnection.html)

## 当前台架使用方法

1. 连接 4E 和妙算 3，再用 USB 将遥控器连接到电脑。按下方台架命令启动两段端口转发。
2. 在遥控器打开 **UDTA 视觉跟踪**，点 **连接设置**，输入台架地址 `http://127.0.0.1:8765` 和妙算 3 的连接码。
3. 出现 **实时** 状态后，点画面里的人或无人机框。确认锁定后显示黄色框。缺少可靠观测时隐藏不可靠框并保留原锁定身份，等待重新确认；手动解除或重新点选才清除身份。同类外观高度相似时，身份连续性需要额外实测。
4. 点 **导出日志**，选择目录并保存。App 日志记录画面序号、目标类别、框、置信度、板端耗时、点选应答和连接状态。把 JSONL 和 Pilot 2 原片一起带回。
5. 按主页离开 App，再打开 Pilot 2 录像。遥控器停止请求画面约四秒后，板端开始释放相机，恢复原有服务。

## APK 构建和安装

本机使用 Android API 33、Build Tools 33.0.2、JDK 17 和 Android 调试签名。安装到 RC Plus 2 的是调试版，支持 ADB 读回本 App 的日志。

```bash
cd /home/stafff/my_work/UDTA
JAVA_HOME="$HOME/Android/jdk17" bash deployment/rc_plus2/android/build.sh
adb install -r output/deployment/udta-field-vision.apk
adb shell am start -n org.udta.fieldvision/.FieldVision
```

USB 台架测试用电脑转发，遥控器连接地址为 `http://127.0.0.1:8765`。电脑终端 A 用已授权的 SSH 会话连接板端：

```bash
ssh -N -L 127.0.0.1:18765:127.0.0.1:8765 dji@妙算3实际地址
```

电脑终端 B 执行：

```bash
adb reverse tcp:8765 tcp:18765
adb shell run-as org.udta.fieldvision ls -t files/sessions
```

读回最近的 App 日志：

```bash
APP=org.udta.fieldvision
LOG=$(adb shell "run-as $APP sh -c 'ls -t files/sessions | head -1'" | tr -d '\r')
adb exec-out run-as "$APP" cat "files/sessions/$LOG" >rc-field-review.jsonl
```

## 妙算 3 维护

板端服务随系统用户服务启动。有授权客户端请求画面时才打开相机。板端目录保存本机生成的连接码，初次配置用自己的 SSH 终端查看。

```bash
cd /open_app/m3_home_archive/udta_indoor_bench/2026-12-02/field_vision_v1
systemctl --user status udta-field-vision.service
hostname -I
cat connection-code
ls -lt logs | head
systemctl --user restart udta-field-vision.service
```

本机 MOP 服务通过用户服务配置启用 ONNX Runtime 1.16.3 CUDA，四个 ONNX 模型在接收画面前预热。日志中的 `cuda_ready` 表示已启用，`cuda_fallback` 表示初始化遇到问题并改走 CPU。正式服务的 24 帧 4E 实时抽查中，板端处理耗时中位数为 61.1 毫秒，P95 为 73.8 毫秒。这次抽查未锁定目标。两类检测加 LETrack 在同一段录像上的中位数为 71.0 毫秒，P95 为 80.6 毫秒。MOP 目标框约每秒更新 6 次，原生视频台架实测为 1920×1080、30 帧/秒。原生视频和目标框分别传输，应用用内容区域和数据时效做校验。同步预览把画面与框封装在同一帧。

板端的 `logs/field-*.jsonl` 记录相机、点选、处理帧和服务状态，`logs/live.*/camera.log` 记录 PSDK 取流，`logs/live.*/decoder.log` 记录解码。遥控器长时间等待画面时，先查板端有没有 `camera_open`。遥控器日志和板端日志可用帧号对照。顶部毫秒数是板端算法处理耗时，现场完整显示延迟还包括取图、编码和传输。

源码入口为 `android/FieldVision.java` 和 `board/field_server.py`。LETrack 的板端推理见 `board/letrack_runtime.py`，模型导出与 GPU 编译见 `board/export_models.py`、`board/build_engines.py`，相机由 `board/live_source.sh` 打开。MOP 数据桥见 `board/mop_bridge.c`，遥控器的 MSDK 初始化和可靠通道见 `msdk/src/main/java/org/udta/fieldvision/MsdkRuntime.java`。
