# 在 VS Code 中亲自复现检测—关联—跟踪联合仿真

## 当前单机三维实验台

在 VS Code 中打开 UDTA 根目录，选择「终端 → 运行任务 → 打开无人机编队仿真实验台」。也可在项目终端执行 `python3 scripts/simulation_app.py`。

公开汇报时按 F11 或点击「全屏」，按 Esc 退出。空格播放或暂停，左右方向键逐帧。顶部工况和阶段按钮控制三个算法面板同步跳转。

1. 在「加速与高速直飞」点「高速巡航」，核对领航速度为 14 m/s。切到「连续转弯」，点「进入转弯」并播放，观察两机轨迹和期望位置的偏差。
2. 在「爬升与下降」点「高位平飞」，核对领航高度为 42 m。点击「视角」循环斜视、侧视和近俯视，或拖动时间轴比较同一时刻三种算法。
3. 要按自己的参数计算，先选「匀速直飞」，输入领航速度（例如 11.5 m/s），再点「开始仿真」。三个模型依次执行，完成后自动播放本次结果。直飞与转弯支持 2–16 m/s，加速工况可设 4–16 m/s 的巡航速度，升降工况可设 2–15 m/s 的水平速度。这些范围用于当前点质量仿真。若需要更换随机扰动，在「实验设置」修改种子。历史批次可从该处重新打开。

橙色为领航，蓝色为跟随，淡紫色菱形是跟随机应到的位置。实时误差是跟随机到该位置的三维距离，实时 IoU 是跟踪框与目标真值框的交并比。整段 P95 表示计时样本的第 95 百分位，P95 与 RMSE 汇总排除了前 2 秒。当前 P95 主要反映 RTX 4060 跟踪推理，遇到检测帧可能含标定延迟，外推帧按零记录。它不代表实机采集到控制的端到端延迟。

随机种子决定仿真中生成的遥测噪声、丢包序列和检测候选扰动。比较三种算法时，界面为同一批次使用同一个种子。用相同参数和种子可以复查扰动条件，GPU 耗时仍会波动。预置回放读取逐帧日志，开始仿真会用当前参数重新运行模拟器。运行需要项目的 CUDA 环境，失败时窗口底部会显示日志路径。遇到 `couldn't connect to display` 时请在 Ubuntu 图形桌面里的 VS Code 启动。

批量复现用 `bash scripts/run_pair_suite.sh`，随后执行 `bash scripts/run_env.sh scripts/render_pair_video.py` 生成视频。预置结果位于 `results/full_chain/pair/`。以下旧版命令用于复查历史多机场景。

工程目录为`/home/stafff/my_work/UDTA`。可以直接从VS Code启动：打开该文件夹，菜单“终端→新建终端”，下列命令都在VS Code底部终端中执行。不要点击Python文件右上角的普通Run按钮，因为它不会自动加载CUDA动态库路径；统一通过`scripts/run_env.sh`启动。

## 1. 环境检查

```bash
cd /home/stafff/my_work/UDTA
nvidia-smi
bash scripts/run_env.sh -c "import torch; print(torch.__version__, torch.cuda.is_available(), torch.cuda.get_device_name(0))"
```

预期看到RTX 4060和`CUDA True`。三个SOT源码分别在`third_party/LETrack`、`third_party/SGLATrack`、`third_party/AVTrack`；本项目统一适配入口是`scripts/model_adapter.py`，完整链路代码是`scripts/simulate_full_chain.py`。

## 2. 查看已经生成的结果

在VS Code文件树中打开：

- `output/videos/full_chain_detection_association_tracking.mp4`：一架领航机、三架跟随机，三种算法并排。
- `results/detection/summary.json`：三种检测器结果。
- `results/association/summary.json`：三种身份关联策略结果。
- `results/full_chain/aggregate.json`：联合闭环汇总。
- `results/full_chain/算法_场景_n3_s种子/frames.csv`：逐帧状态、检测调用、重捕获和误跟记录。

VS Code若不能内嵌播放MP4，可安装微软官方扩展`Media Preview`，或在终端执行：

```bash
xdg-open output/videos/full_chain_detection_association_tracking.mp4
```

## 3. 单独验证三个跟踪器

以下命令使用同一个YOLO26n-P2实测标定检测前端、同一个多线索身份关联器和同一个转弯场景，只替换SOT核心：

```bash
bash scripts/run_env.sh scripts/simulate_full_chain.py --model LETrack --detector yolo26n_p2 --scenario turn --seed 0 --followers 3 --seconds 15 --run-id my_LETrack_turn
bash scripts/run_env.sh scripts/simulate_full_chain.py --model SGLATrack --detector yolo26n_p2 --scenario turn --seed 0 --followers 3 --seconds 15 --run-id my_SGLATrack_turn
bash scripts/run_env.sh scripts/simulate_full_chain.py --model AVTrack --detector yolo26n_p2 --scenario turn --seed 0 --followers 3 --seconds 15 --run-id my_AVTrack_turn
```

结果在`results/full_chain/my_算法_turn`。终端末尾的`summary.json`字段含义：`visible_iou_mean`越高越好；`formation_rmse_m`越低越好；`association_accuracy`越高越好；`reacquisitions`表示重捕获次数；`identity_switch_frames`表示框更贴近干扰机的帧数；`latency_p95_ms`越低越好。`formation_success`只判断编队与间距，`visual_success`判断IoU和误跟，只有二者都成立时`follow_success`才为真。

## 4. 验证遮挡和相似目标干扰

```bash
bash scripts/run_env.sh scripts/simulate_full_chain.py --model AVTrack --detector yolo26n_p2 --scenario occlusion --seed 2 --followers 3 --seconds 15 --run-id my_AVTrack_occlusion
bash scripts/run_env.sh scripts/simulate_full_chain.py --model AVTrack --detector yolo26n_p2 --scenario distractor --seed 2 --followers 3 --seconds 15 --run-id my_AVTrack_distractor
```

遮挡段为5.0至6.5秒。查看CSV中的`state`列，应能看到`TRACK→COAST→REACQUIRE→TRACK`；`detector_called=1`只应出现在SEARCH或REACQUIRE。`chosen_source`是离线评价标签，选择器本身不会读取该字段。

## 5. 一键重跑九个展示试验和视频

```bash
bash scripts/run_full_chain.sh
```

它顺序运行3个模型×3个场景，随后重新汇总并编码H.264视频。不要同时开多个GPU训练/仿真进程，否则时延不可比。再次执行会覆盖同名九个结果；如需保留旧结果，先复制`results/full_chain`到新的归档目录。

## 6. 重跑身份关联试验

```bash
bash scripts/run_env.sh scripts/association_benchmark.py
```

输出为`results/association/runs.csv`和`summary.json`。该试验是可重复的蒙特卡洛关联测试，不是实际视频ReID结果。

## 7. 重跑检测器

数据已经准备好时，依次执行：

```bash
bash scripts/run_env.sh scripts/train_detector.py yolo11n --epochs 10
bash scripts/run_env.sh scripts/train_detector.py yolo26n_p2 --epochs 10
bash scripts/run_env.sh scripts/train_detector.py rfdetr_nano --epochs 10
```

三项总耗时较长，RF-DETR明显慢于YOLO。若从原始DUT数据重新转换，先运行`bash scripts/run_env.sh scripts/prepare_dut_detection.py`。固定依赖见`requirements-detector-lock.txt`，不要随意升级Torch，因为三套SOT上游代码依赖当前版本。

## 8. 正确理解视频

视频的领航机和三架跟随机位置来自闭环日志，不为展示做平滑。圆环颜色表示视觉跟踪质量；底部显示每架跟随机的SEARCH/TRACK/COAST/REACQUIRE状态；累计指标直接从逐帧CSV计算。闭环检测候选是DUT真实测试指标标定的统计重放，SOT网络则实际处理每帧合成RGB。该视频用于比较算法错误如何传递到编队，不代表已完成大疆实机或照片级仿真。
