# Gazebo 室内避障与跟踪｜从零复现手册

这份手册以当前这台 Ubuntu 电脑和已有的 UDTA 项目为起点。全程在电脑上操作，无需连接无人机、遥控器或妙算 3。按顺序完成三件事即可：看懂已有回放、自己生成一段新回放、重跑全部 11 组并核对报告。

## 1. 在 VS Code 打开正确的文件夹

1. 打开 **Visual Studio Code**。
2. 在顶部点 **文件 → 打开文件夹**（英文菜单是 **File → Open Folder**）。
3. 选中 `/home/stafff/my_work/UDTA`，点 **打开**。如果弹出工作区信任提示，确认路径是自己的 UDTA 项目后选择信任。
4. 看左边的资源管理器。顶层应显示 **UDTA**，下面有 `gazebo_indoor`、`scripts` 和 `output` 文件夹。如果只看到一个文件，重新执行第 2 步，选整个文件夹。
5. 点 **终端 → 新建终端**（**Terminal → New Terminal**）。屏幕下方会打开一块可以输入文字的区域。
6. 将下面两行逐行复制到终端。复制后按 **Ctrl+Shift+V** 粘贴，按 **Enter** 执行。手册中的命令从代码框内复制即可。

```bash
cd /home/stafff/my_work/UDTA
pwd
```

看到 `/home/stafff/my_work/UDTA` 就到了正确位置。命令结束后，终端重新出现一行可以输入的提示符，通常以 `$` 结尾。

## 2. 先看一条已有视频，认识画面

1. 在 VS Code 顶部点 **终端 → 运行任务**（**Terminal → Run Task**）。
2. 输入并选中 **打开室内感知仿真画面（结果回放）**。会弹出独立窗口，标题是 **室内感知仿真 · 结果回放**。若窗口没出现在前面，按 **Alt+Tab** 切换。
3. 在窗口里，把 **结果** 下拉框选成 **Gazebo 避障跟踪闭环**。
4. 把 **目标** 选成 **无人机**。
5. 在 **场景** 下拉框选 **acceptance02 · 箱体阻挡**。窗口会自动循环播放。 `acceptance02` 是之前交付的批次名。
6. 如果想直接用 Ubuntu 的视频播放器，在终端运行这一行。

```bash
xdg-open /home/stafff/my_work/UDTA/output/gazebo_closed/acceptance02/drone_box/closed_loop.mp4
```

### 视频里看什么

| 位置 | 拿这条箱体视频举例 |
|---|---|
| 左边机载画面 | 这是跟随机相机看到的 RGB 彩色图像。绿色框出现时，程序在当前画面中给出了目标观测。 |
| 右边俯视图 | 蓝线是跟随机飞过的轨迹，绿线是被跟踪目标的参考轨迹。看蓝线怎样从障碍一侧绕过去，再继续向前。灰色轮廓是便于观看的场景参考，棕色点是程序用深度图识别出的占用格。 |
| 下方状态 | `SEARCH` 搜索目标，`FOLLOW` 跟随，`AVOID` 绕障，`REACQUIRE` 尝试重新捕获，`HOLD` 保持，`BRAKE` 制动。一次回放可能只出现其中几种。 |
| 下方两个距离 | `Target distance` 是两者的水平距离，`Static clearance` 是跟随机保守机体外缘到最近静态障碍的余量。两者单位都是米。 |
| 左下角 | `TRIAL PASS` 表示整组已通过。它是整段视频的最终判定。 |

视频右侧的绿线来自仿真场景，用来回放和评分。实际给跟随机发指令的是读取彩色画面、深度图和跟随机位置姿态的程序。想暂停在绕障的一刻，可用第 6 步打开视频，在播放器里点击暂停。

## 3. 检查本机环境

回到 VS Code 终端，逐条执行下面三条命令。

```bash
gz sim --versions
```

之前验收使用的是 Gazebo Harmonic，仿真版本显示 `8.15.0`。

```bash
/usr/bin/python3 -c 'from gz.transport13 import Node; from gz.msgs10 import image_pb2; import numpy, scipy; print("Gazebo Python OK")'
```

看到 `Gazebo Python OK` 表示仿真依赖能加载。

```bash
bash scripts/run_env.sh -c 'import cv2, numpy, scipy, tkinter, PIL; print("Video Python OK")'
```

看到 `Video Python OK` 表示项目里的 Python 环境能加载视频和窗口相关依赖。这里用两套 Python 是项目已有配置，照抄即可。如果有一项报错，先查第 8 节。原始 11 组产物约占 30 MB，可用 `df -h .` 查看当前盘剩余空间。

## 4. 自己新跑一组无人机跟随

这一节先跑无人机目标、正常照明、柱体挡路。请将第 1 条代码框整行复制到终端，按 Enter 后等它完成。目录名 `my_first_trial_01` 是你这次练手的名字；如果以前已成功跑过这个名字，就把本节所有命令中的 `my_first_trial_01` 一起改为 `my_first_trial_02`。

1. **启动仿真。**

   ```bash
   env OPENBLAS_NUM_THREADS=1 LP_NUM_THREADS=2 /usr/bin/python3 -u -m gazebo_indoor.closed_run --target drone --case normal --out output/gazebo_closed/my_first_trial_01/drone_normal
   ```

   这一条在后台运行 Gazebo，终端会逐步打印 `drone/normal`、场景时间和飞行状态。场景时间是模拟时间，这组为 20 秒，电脑实际耗时随机器负载而变。终端末尾会显示一行指标，找其中的 `"passed": true`。等输入提示符重新出现，再执行下一条。

2. **把刚刚记录的数据生成视频。**

   ```bash
   bash scripts/run_env.sh -m gazebo_indoor.closed_visual output/gazebo_closed/my_first_trial_01/drone_normal
   ```

   终端会打印一条以 `closed_loop.mp4` 结尾的路径。

3. **打开你新跑出来的视频。**

   ```bash
   xdg-open /home/stafff/my_work/UDTA/output/gazebo_closed/my_first_trial_01/drone_normal/closed_loop.mp4
   ```

   也可以用第 2 节的回放窗口，目标选无人机，场景选 **my_first_trial_01 · 正常照明**。如果窗口已开着，切换一次目标再切回来，刷新列表。

4. **用数字再核对一次。**

   ```bash
   cat output/gazebo_closed/my_first_trial_01/drone_normal/metrics.json
   ```

   看 `"passed": true` 和 `"contact_messages": 0`。原验收的正常照明无人机组约有 0.30 m 静态净空，跟随距离和正确观测两项均为 100%。这条命令只是查看文件，重复执行也不会启动仿真。

## 5. 重跑完整的 11 组

1. 回到同一个 VS Code 终端。确认练手的一组已经跑完，再执行下面这一行。 `my_full_run_01` 是新批次名，脚本会在这个名字下面存放你的结果。

   ```bash
   bash scripts/run_gazebo_closed.sh my_full_run_01
   ```

2. 等待终端依次打印测试进度。脚本先跑无人机的横栏和箱体，再让**无人机、小车、假人**分别跑**正常照明、低照、转弯**，合计 11 组。本机复核整批耗时约 4 分半，实际时间随负载变化。每组仿真和视频导出完成后，就会出现在自己的子文件夹。不要同时再点一次运行任务。
3. 终端打印 `output/gazebo_closed/my_full_run_01/闭环验收报告.md` 并重新出现输入提示符时，整批已生成报告。是否通过看报告内容。
4. 如果中途需要停下，在运行终端按 **Ctrl+C**。之后在项目目录执行同一条命令，脚本会跳过已有指标和视频的组，接着补齐剩余部分。要完整重跑第二遍，将批次名换成 `my_full_run_02`。如果修改了仿真代码，也用新批次名。
5. 也可以全程用 VS Code 的菜单启动整批。点 **终端 → 运行任务 → Gazebo 室内闭环验证（避障与跟踪）**。这个菜单固定使用批次名 `reproduce01`，如果此前已跑完，它会复用成果。要明确启动一个新批次，用第 1 步的命令。

## 6. 打开你的验收报告并逐项核对

1. 在 VS Code 左侧依次展开 **output → gazebo_closed → my_full_run_01**（如果用菜单运行，则打开 **reproduce01**）。
2. 点开 **闭环验收报告.md**，鼠标点一下报告正文，再按 **Ctrl+Shift+V** 打开排版后的预览。如果资源管理器没有及时更新，也可在终端运行 `cat output/gazebo_closed/my_full_run_01/闭环验收报告.md`。
3. 先看开头。完整通过时应显示 **已记录 11 组，通过 11 组**。
4. 再检查表中每一行。原验收的跟随距离达标率为 **93.5%–100%**，正确观测率为 **97.1%–100%**，各组静态接触为 **0**，最小静态净空约 **0.24 m**。复现时用下表门槛判定，参考数字只用于对照。

| 检查项 | 本版通过条件 | 怎么理解 |
|---|---|---|
| 接触消息 | 0 | 没有记录到跟随机碰到静态障碍。 |
| 最小静态净空 | 至少 0.15 m | 全程最危险的一刻仍要留出规定余量。 |
| 完成绕行 | 是 | 出现绕障动作，并且飞过障碍后的验收位置。只停在障碍前不会得分。 |
| 跟随距离达标率 | 至少 75% | 从第 3 秒起统计，有至少四分之三的画面处于 1.3–3.2 m 水平跟随距离内。 |
| 正确观测率 | 至少 75% | 从第 3 秒起统计，当前画面估计的目标位置与仿真参考位置的水平误差不超过 0.65 m，未观测到目标的帧也计入分母。 |

5. 抽看三类目标。用第 2 节的回放窗口，在 **场景** 里选带自己批次名的条目。建议依次查看无人机箱体阻挡、地面小车低照、假人目标转弯，分别确认绕障、低光照观测和转弯跟随。
6. 想查看单组更多细节时，打开该组的目录。 `closed_loop.mp4` 是回放，`metrics.json` 是总分，`trace.jsonl` 是逐帧状态和距离，`world.log` 是 Gazebo 日志，`world.sdf` 是这个房间、障碍和传感器的配置，`manifest.json` 记录目标、场景和参与验收的源码指纹。

可在新标签页打开原报告，对着自己的报告看同一行。 [原始验收报告](/home/stafff/my_work/UDTA/output/gazebo_closed/acceptance02/闭环验收报告.md)

编写手册时也按同一脚本，用新批次重跑了 11 组，全部通过，11 个视频均可解码。 [手册复核批次报告](/home/stafff/my_work/UDTA/output/gazebo_closed/manual_doc_check_01/闭环验收报告.md)

## 7. 想换一个场景单独跑

重复第 4 节，将命令里的 `--target`、`--case` 和三条命令里的输出路径一起改掉。目录名用 **目标英文_场景英文**，回放窗口才能识别。每一次新尝试使用一个新批次名。如果只想重看同一组，直接打开原来的视频即可。

| 你想换什么 | 命令中可用的值 |
|---|---|
| 目标 | `drone` 无人机，`cart` 小车，`mannequin` 假人 |
| 场景 | `normal` 正常照明，`dim` 低照，`turn` 转弯，`box` 箱体，`rail` 横栏 |

比如只验证小车低照，在终端执行这三条。第二条要等第一条结束，第三条要等视频生成。

```bash
env OPENBLAS_NUM_THREADS=1 LP_NUM_THREADS=2 /usr/bin/python3 -u -m gazebo_indoor.closed_run --target cart --case dim --out output/gazebo_closed/my_cart_dim_01/cart_dim
bash scripts/run_env.sh -m gazebo_indoor.closed_visual output/gazebo_closed/my_cart_dim_01/cart_dim
xdg-open /home/stafff/my_work/UDTA/output/gazebo_closed/my_cart_dim_01/cart_dim/closed_loop.mp4
```

整批验收中的箱体与横栏专项针对无人机目标。场景和目标轨迹由这一版的仿真脚本预设，回放窗口用来选看已生成的结果。

## 8. 遇到错误时按现象排查

| 现象 | 先做这个 |
|---|---|
| 找不到 `scripts/run_gazebo_closed.sh`，或出现 `No module named gazebo_indoor` | 在终端输入 `pwd`，如果路径不对，重新执行第 1 节的 `cd` 命令。 |
| 运行时没有弹出 Gazebo 画面 | 正常。脚本在后台渲染和飞行。等终端出现 `closed_loop.mp4`，再用第 2 或第 4 节打开。 |
| `Select a new output directory` | 单组输出目录已经存在。把该节所有命令中的练手批次名改成新名字，再运行。 |
| `This Gazebo run is already active` | 同批任务已经在跑。看 VS Code 终端面板中原来的运行终端。不要删除锁文件。 |
| 回放提示没有可播放的结果 | 确认 **结果** 选的是闭环，目标和目录匹配，且这一组的 `closed_loop.mp4` 已生成。切换目标刷新列表，或直接用 `xdg-open` 打开。 |
| `gz: command not found`、`No module named gz`，或者提示找不到 `.venv/bin/python` | 截图第 3 节失败的那条命令和报错。前两种指向系统 Gazebo 环境，后一种指向项目虚拟环境。当前这台电脑已经有这两套环境。 |
| `error in getifaddrs`、`Unable to connect to Gazebo` 或 `Sensor pair or odometry missing` | 保留终端最后的错误和日志，改用本机 Ubuntu 桌面的普通终端，从第 1 节执行 `cd`，再试第 4 节的一组。当前机器上受限的工具终端可能挡住 Gazebo 的本地通信。 |
| 终端 5 分钟没有任何新输出 | 先截下最后几行，记下批次名和最后一个目标/场景。按 **Ctrl+C** 一次。批量任务用同一命令续跑已完成的组。若停在同一组，保留两次错误并先检查单组，避免重复启动整批。 |
| 视频生成了，但 Ubuntu 默认播放器提示编码不支持 | 先用 VS Code 的**结果回放**任务，它用项目内的 OpenCV 解码。 |
| 有一组写着未通过 | 打开该组的 `metrics.json`，用第 6 节判断是哪一项未达标，打开该组回放和 `trace.jsonl` 找过程。保留结果用于对照。 |

如果某组在生成结果目录之前就报错，程序通常会把 Gazebo 日志尾部打印在报错前。请把终端里的**启动命令、最后一个场景名、最后几行错误**一起保存，便于定位是哪一步失败。

## 9. 用一句话讲清楚程序做了什么

Gazebo 模拟室内相机和无人机运动 → 程序从彩色图找目标、用深度估计距离并标出障碍 → 计算绕障和跟随指令 → Gazebo 控制器让跟随机飞起来 → 程序把每一帧写入记录，再生成视频和验收表。源码可从这三个入口看起。

- [closed_run.py](/home/stafff/my_work/UDTA/gazebo_indoor/closed_run.py) 启动并连接 Gazebo，读取相机和里程计，发送速度指令，记录和评分。
- [guidance.py](/home/stafff/my_work/UDTA/gazebo_indoor/guidance.py) 用 RGB-D 检测目标、估计位置、判断前方可通行情况，在跟随、绕障和制动等行为之间切换。
- [run_gazebo_closed.sh](/home/stafff/my_work/UDTA/scripts/run_gazebo_closed.sh) 按固定顺序跑 11 组，生成各组视频和汇总报告。

报告里有三个常见词。**RGB-D** 是彩色图加深度图，深度图提供画面中各处的距离。**里程计** 提供跟随机自己的位置和朝向。**闭环** 表示每次算出的指令会改变跟随机的运动，下一帧相机画面也随之改变，程序再根据新画面继续计算。

这套复现的结论适用于当前 Gazebo 场景。当前版使用预先选择的目标类别、仿真的深度与里程计，以及预设飞行高度和房间纵向方向。4E + 妙算 3 的相机输入、板端时延、PSDK 控制和接管需要在对应设备上验证。
