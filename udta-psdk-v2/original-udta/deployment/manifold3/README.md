# 妙算 3 录像验证包 v0.1.0

本包是通过 SSH 复制到妙算 3 用户目录、用 Python 启动的应用验证包。DJI 官方资料给出的参考平台为 Linux 5.10 和 JetPack 5.1.3，实际固件与 Python 环境以设备读取结果为准。

运行链路为 MP4 解码 → YOLO26n-P2 实际检测 → 候选关联 → LETrack、SGLATrack 或 AVTrack → 带框视频和逐帧 CSV。每次进程运行一种跟踪器，便于控制实验条件。包内样例来自项目已有 DUT Anti-UAV 测试图像第 00005 至 00018 帧，以 10 FPS 封装用于冒烟测试。面向 M4E 的相机、遥测、PSDK 和 Pilot 2 接入属于后续系统联调。

本包使用 DJI 开发环境的命令行部署方式。用于 Pilot 2 安装的 DPK 是独立交付形态，需要 PSDK 应用信息和 DJI 打包流程。参考 [DJI 官方 DPK 指南](https://developer.dji.com/doc/payload-sdk-tutorial/cn/manifold-quick-start/manifold-dpk.html)。

## 连通后部署

以下命令由工程人员在确认目标 IP 和登录身份后执行。把 192.168.1.100 换成妙算 3 实际 IP。同一套依赖和权重可重复运行，可通过解压到新目录保留已有版本。

在 Ubuntu 电脑运行：

```bash
cd /home/stafff/my_work/UDTA/output/deployment
sha256sum -c udta-manifold3-v0.1.0.tar.gz.sha256
scp udta-manifold3-v0.1.0.tar.gz dji@192.168.1.100:
ssh dji@192.168.1.100
```

以下命令在妙算 3 上运行：

```bash
mkdir udta-manifold3-v0.1.0
tar -xzf udta-manifold3-v0.1.0.tar.gz -C udta-manifold3-v0.1.0
cd udta-manifold3-v0.1.0
bash probe.sh
```

`probe.sh` 读取系统、磁盘和 Python 版本，并测试 CUDA 和 torchvision CUDA 运算。在目标环境激活后重新运行此脚本，成功再继续。也可用 `PYTHON=/path/to/python bash probe.sh` 指定解释器。

### 运行依赖

使用与设备实际 JetPack、Python ABI 对应的 aarch64 CUDA 版 PyTorch，并搭配对应的 torchvision。包内提供依赖参考清单，具体 wheel 和安装路径在读取设备后确定。PC 实测使用 Python 3.10、PyTorch 2.2.2+cu121、torchvision 0.17.2+cu121 和 Ultralytics 8.4.215。OpenCV 需要支持输入解码及 MP4 编码。三个跟踪器的源码和权重、YOLO26n-P2 权重已随包提供。

### 用同一个视频跑三次

```bash
for tracker in LETrack SGLATrack AVTrack; do
  python3 replay.py --tracker "$tracker" --output "runs/$tracker" || break
done
```

默认使用包内样例，运行时传入 `--video /path/to/clip.mp4` 可换成自录视频。每次运行使用一个新的输出目录。默认每五帧检测，丢失后逐帧搜索。关联优先利用可选的遥测投影像素坐标，再结合位置和尺度连续性。无投影且无历史框时，仅在单一候选下初始化。多机下评估身份关联时，需提供标注并用 `--prior projected_centers.csv` 输入已经时间对齐的投影点，表头为 `frame,u,v`，帧号从 0 开始。模块在此版本中使用几何线索。

- `preview.mp4` 显示目标框、状态和本帧耗时。
- `frames.csv` 包含解码时延、检测及关联时延、跟踪时延和目标框坐标。检测帧的跟踪时延表示初始化耗时。
- `summary.json` 包含出框比例和录像推理 P95，默认去掉前两帧。计时从读取录像帧到生成算法输出，绘制和编码在计时之后。出框比例需要结合人工标注才能判断是否跟对。跟随成功率需要闭环试验。
- `pc-smoke.json` 记录本次 RTX 4060 功能验证结果。样例仅 14 帧，时延数据用于证明计时链路工作。妙算 3 的实测性能等待上板。

如果预检在 CUDA 或 torchvision 处失败，先查实际 JetPack 与 Python 版本是否匹配。若脚本报视频解码或编码错误，先检查设备 OpenCV 的视频后端。需要换环境时可设置解释器路径，现有系统应用通过原有方式管理。
