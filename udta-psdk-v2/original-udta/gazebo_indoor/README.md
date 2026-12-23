# 用 Gazebo 复现实机前的室内感知评估

本项目在 Ubuntu 上使用 Gazebo Harmonic（Gazebo Sim 8.15.0）、OGRE2 和系统 Python 3。采集进程使用系统的 `python3-gz-msgs10`、`python3-gz-transport13` 和 NumPy，感知与评分使用项目已有的 `.venv`。SDF 场景只使用本地几何图元，运行时无需下载模型。感知侧复用原交付版的分割模型、随机森林、YOLO 补检和跟踪代码，启动时按原模型清单核对权重。

安装 Gazebo 时使用对应 Ubuntu 版本的 [官方 Harmonic 安装指南](https://gazebosim.org/docs/harmonic/install_ubuntu/)。机器已有 Gazebo 时，以下两条命令可确认版本和绑定。

```bash
gz sim --versions
/usr/bin/python3 -c 'from gz.transport13 import Node; from gz.msgs10 import image_pb2; import numpy'
```

从项目根目录执行。在 VS Code 中也可选择「终端 → 运行任务 → Gazebo 室内感知评估」。

```bash
cd /home/stafff/my_work/UDTA
bash scripts/run_env.sh -u -m gazebo_indoor.run
```

默认覆盖无人机、小车和假人，每种目标分别运行柱体遮挡、低照、拖影、低机位近障和空场，共 15 组。每组 40 帧，视频为 480×270、10 FPS。已有完整结果会被跳过，中断后用原命令接着跑。要从头独立复现一次，指定新的运行编号。要快速复核，可限制场景和目标。

```bash
bash scripts/run_env.sh -u -m gazebo_indoor.run --run-id reproduce01
bash scripts/run_env.sh -u -m gazebo_indoor.run --run-id quick01 --case occlusion --target drone
```

| 用途 | 默认目录 |
|---|---|
| 原始画面、真值、SDF 和 Gazebo 日志 | `output/gazebo_indoor/sequences/<目标>_<场景>/` |
| 算法叠框回放 | `output/indoor_release/gazebo_harmonic/<目标>_<场景>/preview.mp4` |
| 指标报告和逐场景数据 | `output/indoor_release/gazebo_harmonic/Gazebo复测报告.md` 和 `逐场景结果.csv` |

在 VS Code 运行「打开室内感知仿真画面（结果回放）」，将「结果」切换为「Gazebo 复测」，即可查看默认批次。
指定运行编号后，输入和结果的子目录名均为 `gazebo_harmonic_<运行编号>`。回放视频里绿色框表示目标观测、橙色表示短时补跟、蓝色是障碍框。若要看场景几何，在图形桌面用 `gz sim output/gazebo_indoor/sequences/drone_occlusion/world.sdf` 打开；运动由采集脚本逐帧推进，完整轨迹请看回放。

采集通过 Gazebo Transport 和 OGRE2/EGL 完成，沙箱可能拦截本地通信或渲染设备。正常 Ubuntu 桌面终端运行即可。若报错，终端会输出失败阶段与 Gazebo 日志尾部。每个序列在全部数据校验完成后才发布。

三路传感器使用同一姿态和时间戳。第二次仿真去除场景障碍，按相同轨迹渲染完整目标轮廓。算法的视觉输入为 RGB。近障组使用已知机位高度估距。Gazebo 分割和深度用于独立评分。低照调整场景灯光，拖影使用 RGB 后处理。场景用几何模型和脚本轨迹验证视觉感知，硬件成像、PSDK、妙算 3 时延和飞控闭环需在对应设备及环境上另行验证。

参考 [Gazebo Sensors](https://gazebosim.org/libs/sensors/) 和 [Gazebo 无窗口渲染](https://gazebosim.org/api/sim/7/headless_rendering.html)。

## 避障与跟踪同时运行的闭环仿真

在 VS Code 中选择 **终端 → 运行任务 → Gazebo 室内闭环验证（避障与跟踪）**。该任务先运行无人机目标的横栏与箱体阻挡专项，再按正常照明、低照和转弯运行无人机、小车和假人三类目标。验收结果、回放和逐帧记录在 `output/gazebo_closed/reproduce01/`。重复运行会跳过已有完整结果。复用同一个运行编号时请保持算法和场景代码一致。

也可以从工程根目录执行，第二次独立复现时使用新的运行编号。

```bash
bash scripts/run_gazebo_closed.sh reproduce02
```

只运行一组无人机目标时使用下面两条命令。使用系统 Python 的 Gazebo Harmonic 绑定和 NumPy、SciPy 运行仿真，用工程虚拟环境生成视频。

```bash
env OPENBLAS_NUM_THREADS=1 LP_NUM_THREADS=2 /usr/bin/python3 -u -m gazebo_indoor.closed_run \
  --target drone --case normal --out output/gazebo_closed/drone-check
bash scripts/run_env.sh -m gazebo_indoor.closed_visual output/gazebo_closed/drone-check
```

也可用 VS Code 任务「打开室内感知仿真画面（结果回放）」，将「结果」切换为「Gazebo 避障跟踪闭环」，选择已完成的批次和场景。

`closed_loop.mp4` 左侧是机载 RGB 和当帧目标观测框，右侧蓝线是跟随机的 Gazebo 里程计轨迹，绿线是目标评分轨迹，浅棕色点是从深度识别的占用格。灰色轮廓是场景几何参考。下方同步显示跟随距离、净空和当前状态。避障、跟随、悬停和制动均在逐帧日志中记录。

控制根据相机图像和深度、跟随机里程计实时计算。目标测试轨迹由 Gazebo 时钟驱动，跟随机接受速度指令，由 Gazebo 多旋翼控制器和转子模型计算运动。本地模型和避障范围见 [Gazebo 多旋翼控制文档](https://gazebosim.org/api/sim/8/classgz_1_1sim_1_1systems_1_1MulticopterVelocityControl.html)。

### 方案对照

| 方案 | 可用于本任务的环节 | 本轮采用情况 |
|---|---|---|
| [EGO-Planner](https://github.com/ZJU-FAST-Lab/ego-planner) | 根据深度和位姿规划多旋翼局部轨迹 | 参考感知、建图与规划分层，当前固定高度场景使用可逐帧检查的占用栅格和 A* |
| [Fast-Tracker](https://github.com/ZJU-FAST-Lab/Fast-tracker) | 在障碍环境中根据目标观测预测运动并自主跟踪 | 参考短时运动预测和重新观测；当前使用 RGB-D 几何和外观约束，搭配基于历史位置的搜索 |
| [PX4 + Gazebo](https://docs.px4.io/v1.16/en/sim_gazebo_gz/index) | 使用软件飞控和带深度相机的机型进行飞控级测试 | 当前测试使用 Gazebo 自带多旋翼和转子模型，作为感知与规划的闭环验证底座 |

### 额外的障碍专项

正常照明、低照和转弯组的堵路障碍为柱体。单独运行时将 `--case` 设为 `box` 或 `rail`，可复现箱体或带立柱的横栏阻挡。选用新的输出目录，并用相同命令生成视频。
