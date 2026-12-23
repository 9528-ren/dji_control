# 室内感知仿真准备包

这部分只验证感知链路，不包含飞行控制、避障规划或 DJI SDK 控制。它为每个场景同时生成输入视频、逐帧真值、语义图、实例图、米制深度图和目标的遮挡状态。

## 已覆盖的因素

- 目标类型：无人机、地面小车、假人
- 目标运动：横移、加速横移、转向、升降、出画、短暂停止后再运动
- 静态环境：墙、地面、天花板、柱子、箱体和细横栏
- 相机变化：固定、转动、平移和视差
- 光照与成像：正常照明、低照与传感器噪声、局部眩光和饱和、LED 逐行频闪、暗亮切换与自动曝光恢复、定向运动拖影
- 视觉难度：低纹理、相似外形干扰、遮挡后重现、边缘截断、低分辨率和低帧率
- 负样本：空场景，用于统计误检

`imaging.py` 中的参数是可重复的受控扰动，不能替代 M4E 相机的实测曝光、读出时间和噪声标定。场景渲染使用简化几何和 z-buffer，深度定义为相机光轴方向的米制距离。

## 生成准备数据

```bash
cd /home/stafff/my_work/UDTA
.venv/bin/python -m indoor_sim.prepare list
.venv/bin/python -m indoor_sim.prepare generate \
  --case combined --target drone --fps 20 --seconds 4 \
  --width 640 --height 360 --out output/indoor_preparation/drone_combined
```

`--target` 可以是 `drone`、`cart` 或 `mannequin`。输出目录不能预先存在，以免覆盖已有实验。

每帧真值的关键字段如下。

- `visible_bbox_xywh` 是当前可见像素框
- `amodal_bbox_xywh` 是目标在画面内的完整投影框，遮挡帧仍然保留
- `visibility` 取 `visible`、`partial`、`occluded`、`out_of_view` 或 `absent`
- `obstacles` 包含静态障碍类别、实例框、可见像素数、光轴距离和最近距离
- `semantic_path`、`instance_path`、`depth_path` 和 `amodal_path` 指向逐帧 PNG

## 评价接口

```bash
.venv/bin/python -m indoor_sim.evaluate \
  output/indoor_preparation/drone_combined/truth.jsonl \
  --frames path/to/tracker/frames.csv \
  --output output/indoor_preparation/drone_combined/metrics.json
```

跟踪指标包括可见帧框召回、可见与完整投影 IoU、遮挡后连续正确重捕获、误跟诊断和延迟 P95。静态障碍可以额外传入目标框 JSONL、二值障碍掩膜、类别掩膜和 uint16 毫米深度图，评价接口会输出类别精确率、召回率、轮廓 F1、深度覆盖率和 MAE。

## 室内端到端验证

在项目根目录运行 `bash scripts/run_indoor_benchmark.sh`。首次运行使用本机 CUDA 和已有权重。重复启动时，矩阵入口核对场景清单，推理入口跳过已发布结果。每个推理序列先写到暂存目录，解码和评分完成后才发布。运行器逐场景输出进度，失败时保留先前已完成的序列。

24 个场景覆盖 70 个目标与场景组合，升降仅适用于无人机。每段 4 秒，常规设置 480×270、12 fps。低帧率为 6 fps，低分辨率为 240×136。每种组合使用同一段视频比较三种跟踪器。已有 48 帧遮挡样例直接复用。

无人机使用 DUT 权重 YOLO26n-P2，小车使用 YOLO11n 的 car 类代理，假人使用 person 类代理。检测置信度为 0.25。无外部位置先验，唯一候选可初始化，此后用位置和尺度连续性关联，每 5 帧复检。跟踪器接收 RGB 和检测框。零召回可能发生在初始化阶段，可查看 `summary.json` 中的 detector_bound_frames、tracked_frames 及逐帧 CSV。

静态障碍基线从视频的像素色度、连通域及形状推断柱子、箱体和横栏，使用类别标称高度和相机焦距估算距离。颜色规则和尺寸来自合成场景设计，适用性限于该场景；裁切、色偏及尺寸差异会引入系统误差。评分阶段读取真值。类别 4、5、8 分别对应柱、箱、栏。深度误差需结合有效像素覆盖率解读。

输出目录 `output/indoor_benchmark` 内的 tracking.csv 和 obstacles.csv 汇总每个场景。每个跟踪器目录保存叠框视频、帧日志和指标。obstacles 下保存类别图、毫米深度及实例框。目录 indoor_preparation 中早期的 drone_occlusion/metrics.json 属于真值回放自检，固定计时 12.5 ms。

若中断，先查看项目目录内最新日志和已有结果文件。读取 cases.json 成功后直接续跑已缺失的序列。无需清理 /tmp 或重建已有序列。若修改权重或配置，应使用独立输出目录保存新实验。

## 实机验证前的室内感知交付版

在 VS Code 中选择 **终端 → 运行任务 → 启动室内感知实时仿真**。窗口默认启动，绿色框为运动目标，蓝框为静态障碍，框旁的米数是估计的光轴距离。停止后可改变目标、场景、运动倍率、轨迹、光照和相机模式，再点击开始。选择 **打开室内感知仿真画面（结果回放）** 可以按算法及新布局播放评分时保存的画面。

运行 **验证室内感知交付版（可续跑）** 复核完整矩阵，等价于从工程根目录运行 `bash scripts/run_indoor_release.sh`。实验输出在 `output/indoor_release`，包含模型、验收报告、逐场景 CSV、逐帧预测、掩膜、深度和视频。原三种跟踪器的对照数据保存在 `output/indoor_benchmark`。第一轮专用模型和其独立测试场景在 `output/indoor_final`，终轮验证直接复用相同输入。

交付版使用轻量编码器与解码器预测目标及障碍的像素类别，随机森林根据面积、形状和网络置信度筛选连通区域，通过上一帧的位置关联目标。无人机和假人没有匹配结果时分别调用 DUT 无人机权重和 person 检测器重新识别。小车使用专用合成类别。输入是无标记 RGB，目标类别由操作者指定。

接入实拍视频时，可使用下面的离线入口。首次回放可省略标定文件，输出包含像素框。给定标定才输出满足接地几何条件的距离。时间戳文件为含 time_s 列的 CSV，每帧一个采集时刻（秒）；缺省使用视频声明的恒定帧率。预测日志按帧记录 camera_status，异常帧目标框为空。冻结提示也可能来自正常的完全静止画面。

```bash
bash scripts/run_env.sh -m indoor_sim.camera_replay recording.mp4 --target cart --output predictions.jsonl
```

可选参数为 `--timestamps times.csv --calibration camera.json`。标定描述的是与视频分辨率一致、已经去畸变的画面，字段为 width、height、fy、cy、height_m 和 pitch_down_deg。焦距和主点使用像素单位，向下俯仰为正，假定横滚为零、地面平整、安装高度和姿态恒定。飞行时动态姿态仍需与图像时间戳同步。有效范围内的误差与无距离输出比例需要同时核对。

双目专项使用仿真的理想同步双目输入，对照覆盖率、绝对误差和高估风险。实机需要真实双目输入、标定及同步，详见验收报告。

Gazebo Harmonic 的独立复测与复现步骤见 [Gazebo 室内感知评估](../gazebo_indoor/README.md)。
