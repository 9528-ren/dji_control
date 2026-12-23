# 空对空无人机跟随调研与可复现仿真

当前任务为一领航、一跟随。操作步骤见 [复现指南](docs/manual_verification.md)。更新后的 Word 报告位于 `output/word/single_follower_report.docx`，48 秒三维视频位于 `output/videos/single_follower_3d.mp4`。

任务确认见 [docs/requirements.md](docs/requirements.md)；现行报告正文见 [单跟随机部署可行性评估](docs/single_follower_report.md)，历史多机算法调研见 [技术底稿](docs/research_report.md)。

## 仿真实验台

在 VS Code 打开项目根目录，选择 **终端 → 运行任务 → 打开无人机编队仿真实验台**，也可在 Ubuntu 图形桌面的终端运行：

```bash
python3 scripts/simulation_app.py
```

实验台读取九组单机预置日志，支持切换高速、转弯与升降场景，跳转飞行阶段，切换三维视角，同步播放和逐帧查看。可以修改随机种子，点击「重跑三种算法」。重跑需要项目的 CUDA 环境和跟踪权重，批次日志写入 `results/full_chain/app_runs/`，可从界面重新打开。预置结果回放仅需要 Python 3、Tkinter 和图形桌面。

重新运行九组单机试验并生成三维视频：

```bash
bash scripts/run_pair_suite.sh
bash scripts/run_env.sh scripts/render_pair_video.py
```

视频并排回放LETrack、SGLATrack、AVTrack的真实闭环日志，以第三人称视角显示一架领航机、三架跟随机、目标编队位置、实时误差与对比指标。

联合闭环使用 DUT 实测指标标定检测候选，执行多线索身份关联与官方跟踪器推理，动力学采用点质量模型。下面的 96 次套件是历史首帧给框实验。联合闭环请运行 `bash scripts/run_full_chain.sh`。

## 历史多机套件复现

从本目录执行（不连接无人机；GPU需在可见NVIDIA设备的终端中运行）：

```bash
cd /home/stafff/my_work/UDTA
bash scripts/run_env.sh scripts/simulate.py --model LETrack --scenario occlusion --followers 3 --seed 0 --seconds 15 --run-id my_letrack_occlusion --video
bash scripts/run_env.sh scripts/run_suite.py
bash scripts/run_env.sh scripts/summarize.py
.venv/bin/python scripts/verify_results.py
.venv/bin/python scripts/export_videos.py
.venv/bin/python scripts/test_sim.py
```

完整套件96次试验，默认已有summary.json就跳过；需要重跑时使用新的run-id，或备份后移走对应结果目录。不要让多个GPU试验同时运行，否则时延结果不可比。

## 文件入口

- `scripts/simulate.py`：领航轨迹 → 合成相机 → 真实跟踪器 → 广播/视觉融合 → 点质量控制 → 逐帧日志。
- `scripts/model_adapter.py`：每个官方项目单独进程加载；严格匹配官方权重，不用随机初始化冒充模型。
- `scripts/run_suite.py`：固定3个随机种子、两种跟随数量、六类场景，逐个执行。
- `scripts/summarize.py`：读取日志生成CSV、汇总Markdown、对比图。
- `scripts/test_sim.py`：相机投影、遮挡、IoU和限幅的独立检查。
- `third_party/`：官方源码快照；SGLATrack修复PyTorch2兼容性（torch._six.string_classes → (str,)）；AVTrack的DeiT推理分支跳过多余的ImageNet权重下载，随后仍严格加载完整官方跟踪权重。
- `models/`：官方权重；来源及SHA256见 `sources/manifest.json`。
- `results/<试验名>/`：summary.json、frames.csv、run.log及选择性保存的视频。
- `output/pdf/`：排版后的中文报告。

## 环境说明

实际环境：Ubuntu / Python3.10.12 / PyTorch2.2.2+cu121 / torchvision0.17.2 / timm0.9.16 / OpenCV4.10.0 / NumPy1.26.4。
本机磁盘有限，因此复用已安装的 `/usr/local/cuda-12.2` 中CUDA/cuDNN；单独安装NCCL。`run_env.sh`设置的是本机路径。正常的新机器可以安装官方完整PyTorch GPU依赖，无需复用本机CUDA目录，但请预留至少10GB工作空间。

新环境安装参考（**不要在当前空间紧张的环境重复安装**）：

```bash
python3 -m venv .venv
.venv/bin/pip install torch==2.2.2 torchvision==0.17.2
.venv/bin/pip install -r requirements.txt
```

视频转码使用imageio-ffmpeg自带独立可执行文件；系统/usr/local/bin/ffmpeg缺少动态库，故不使用。PDF使用reportlab和中文字体。当前依赖全量快照见 `sources/environment.txt`；部分系统包来自Ubuntu，不能把快照当成跨平台通用锁文件。

## 修改工况

命令行可改 `--distance`、`--followers`、`--seconds`、`--scenario`、`--seed`。其他参数（相机、噪声、延迟、控制增益、门限）在simulate.py中明确写出；改动后应为所有模型重新跑相同套件，记录版本。

论文里的“成功AUC”、本实验的“IoU≥0.5帧比例”和“编队跟随成功次数”是三种不同指标。实测FPS不是妙算3上的FPS；仿真速度没有自动反馈成相机/通信时延。

## 故障定位

先看试验目录的run.log。若报CUDA不可用，检查同一终端的nvidia-smi；沙箱隔离会造成GPU不可见。若提示模型缺失，检查models目录与manifest哈希。模型能单帧运行而闭环漂移时，先对照目标框、accepted门限和广播中断时间；不要只调控制增益掩盖跟踪错误。

完整自动发现、失跟后重捕获、真实RGB验证、妙算3 TensorRT部署、DJI机型动力学以及PSDK联调均未完成。本工程不发送任何实机控制命令。
