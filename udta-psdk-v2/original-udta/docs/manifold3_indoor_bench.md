# 妙算 3 台架检查表｜室内避障与跟踪

用同一份数据，在 Ubuntu 电脑和妙算 3 上运行当前 Gazebo 闭环版的核心算法。离线程序读文件、计算并写结果，没有飞控接口。先完成台架回放，再做实际传感器的只读检查。这张表的上板项目等待设备到场后填写。

## 0. 设备到场前，在电脑上确认文件

在 VS Code 点 **终端 → 新建终端**，复制命令时按 **Ctrl+Shift+V** 粘贴，每行按一次 **Enter**。下面标为电脑终端的命令在本机执行。标为妙算 3 终端的命令在 SSH 登录成功后执行。

- [ ] 准备妙算 3、带网口的 USB-C 拓展坞、网线和合适的供电。使用拓展坞台架连接时，按大疆硬件指南确认拓展坞的 PD 供电。
- [ ] 电脑上确认压缩包和校验文件在同一目录。下面命令应显示文件名和 `OK`。

```bash
cd /home/stafff/my_work/UDTA/output/deployment
sha256sum -c udta-manifold3-indoor-v0.1.0.tar.gz.sha256
```

样例是 **无人机目标＋箱体阻挡**，包含 200 组 Gazebo 机载输入和原仿真每一帧的参考输出。台架程序复用同一份 `Guidance` 代码，只需 Python 3、NumPy 和 SciPy，可在 CPU 上运行。压缩包中的 `sample` 已备好，可以直接复核。

### 可选，在电脑上先跑一遍已打包的版本

这段使用独立的临时目录，方便练习。把下面四行按顺序执行。

```bash
cd /home/stafff/my_work/UDTA/output/deployment
PC_CHECK_DIR=$(mktemp -d /tmp/udta-indoor-pc.XXXXXXXX)
tar -xzf udta-manifold3-indoor-v0.1.0.tar.gz -C "$PC_CHECK_DIR"
cd "$PC_CHECK_DIR/udta-manifold3-indoor-v0.1.0"
```

```bash
PYTHON=/usr/bin/python3 bash probe.sh
env OPENBLAS_NUM_THREADS=1 /usr/bin/python3 -u replay.py --out runs/pc_01
```

成功时终端会打印 `"frames": 200`、`"mismatch_frames": 0` 和 `"matches_reference": true`。结果也写在当前目录的 `runs/pc_01/summary.json`。

## 1. 通电、联网、登录

- [ ] 用拓展坞把妙算 3 接到实验室局域网。Ubuntu 电脑也接入同一个局域网。首次台架优先用拓展坞供电和以太网，具体接线见大疆指南。 [大疆硬件连接指南](https://developer.dji.com/doc/payload-sdk-tutorial/en/manifold-quick-start/manifold-connect.html)
- [ ] 按现场网络管理方式，从路由器的已连接设备或 DHCP 租约列表确认妙算 3 的实际 IP，记下设备用户名。SSH 账号使用交接给你的账号。下文用 `MANIFOLD` 保存连接地址。
- [ ] 在**电脑终端 A**输入下面第一行。出现提示后输入 `用户名@实际IP`。再连 SSH。首次提示信任主机时，先确认地址和主机身份。输密码时屏幕不会显示字符。

```bash
read -rp '输入妙算 3 的 用户名@实际IP：' MANIFOLD
ssh -o ConnectTimeout=5 "$MANIFOLD"
```

登录后运行：

```bash
hostname
uname -m
```

- [ ] 用设备实际主机名和架构核实已经进入板子。妙算 3 预期显示 `aarch64`。在终端 A 输入 `exit` 回到电脑。超时先检查供电、网口和 DHCP IP。若是 `Permission denied`，检查账号与登录凭据。
- [ ] 如果 SSH 未连通，记录错误原文、确认过的 IP 和时间。问题先定位在连接层。 [大疆开发环境与 SSH 指南](https://developer.dji.com/doc/payload-sdk-tutorial/en/manifold-quick-start/manifold-development.html)

## 2. 把离线包传到妙算 3

继续在已退出 SSH 的**电脑终端 A**执行：

```bash
cd /home/stafff/my_work/UDTA/output/deployment
scp udta-manifold3-indoor-v0.1.0.tar.gz udta-manifold3-indoor-v0.1.0.tar.gz.sha256 "${MANIFOLD}:"
ssh -o ConnectTimeout=5 "$MANIFOLD"
```

确认进入**妙算 3 的 SSH 终端**后，以下命令逐行运行。

```bash
cd ~
sha256sum -c udta-manifold3-indoor-v0.1.0.tar.gz.sha256
```

- [ ] 看到 `OK` 后再解压。若校验失败，重新传输并核对。同名目录若已解压，可直接进入已有目录。

```bash
tar -xzf udta-manifold3-indoor-v0.1.0.tar.gz
cd udta-manifold3-indoor-v0.1.0
mkdir -p logs
```

## 3. 检查环境并做第一轮上板离线回放

下面依然在**妙算 3 的 SSH 终端**操作。运行环境检查，并把输出存成文件。

```bash
set -o pipefail
bash probe.sh 2>&1 | tee logs/board_env.txt
```

- [ ] 看到 `Indoor replay dependencies OK`，并记录架构、系统、剩余空间以及 Python、NumPy、SciPy 版本。若报 `No module named numpy` 或 `scipy`，先确认设备交付的 Python 环境。用其解释器所在路径设置 `PYTHON` 重新检查，依赖版本以设备实际环境为准。
- [ ] 运行样例。若环境检查用了其他解释器路径，将下面的 `python3` 换成同一路径。每次跑用一个新的输出目录，第二遍可把 `board_01` 改成 `board_02`。

```bash
env OPENBLAS_NUM_THREADS=1 python3 -u replay.py --out runs/board_01 2>&1 | tee logs/board_01_console.txt
```

- [ ] 打印 `"frames": 200`，且 `"mismatch_frames": 0`、`"matches_reference": true`。这表示每帧状态、目标框一致，目标位置、建议速度和偏航角速度在指定数值容差内。
- [ ] 抄下 `guidance_ms` 里的 `median`、`p95` 和 `max`。`p95` 表示 95% 的帧耗时不高于这个值。样例为 10 Hz，两帧相隔 100 ms。该计时只涵盖核心算法，实机接入后还要另测相机、数据传输、同步和控制的总延迟。
- [ ] 若报告有不一致，保留本轮的 `summary.json` 和 `frames.jsonl`。前者给出不同帧数，后者每帧有 `mismatch_fields` 可以查是目标框、状态、速度还是位置出现差异。若中途报错，先看 `logs/board_01_console.txt`。

## 4. 台架只读检查真实传感器

这一步分别确认测试要用的**实际相机、深度来源和机体位姿来源**。录下设备型号、订阅接口、实测分辨率和帧率、时间戳单位及坐标系。

- [ ] 外部相机若为 Linux UVC，接上后在板端运行 `ls -l /dev/video*` 查看节点。若已安装 `v4l2-ctl`，再用 `v4l2-ctl --list-devices` 确认节点属于哪只相机。USB 或视频节点出现后，再用相机的只读采集工具保存一段画面。其他外部相机用其对应 SDK。
- [ ] 确认深度来源。外部 RGB-D 相机需实际读到彩色帧和对齐的深度帧。若走 4E 的 PSDK 机身感知接口，先验证灰度图流并确认可用的相机参数，再验证立体深度生成。大疆文档要求在飞行状态或 Assistant 2 仿真飞行状态取飞机感知流。现场尚未具备条件时，把这一项记为待验证。 [大疆 PSDK 感知数据说明](https://developer.dji.com/doc/payload-sdk-tutorial/en/advanced-function/perception-data.html)
- [ ] 确认位姿来源。先读带时间戳的位置与姿态并记录样例。后续核对相机内外参、机体坐标系、深度定义和时间对齐。固定样例内的 20 ms 对齐检查是本轮录制的约定，实机阈值等输入链路测完再定。
- [ ] 记录三路是否都取得实际样本。能读到 RGB 时，可以单独做图像检查。拿到 RGB、深度和位姿后，再做这一版完整算法的实际输入回放。板端离线通过后，实机控制适配及其联调仍是后续工作。

## 5. 把结果留给自己或同事

在妙算 3 已确认目录中查看文件：

```bash
ls -lh logs/board_env.txt logs/board_01_console.txt runs/board_01/
```

如需取回电脑，先执行 `exit` 退出 SSH，再在**电脑终端 A**运行：

```bash
mkdir -p /home/stafff/my_work/UDTA/output/deployment/indoor_board_results
scp "${MANIFOLD}:udta-manifold3-indoor-v0.1.0/logs/board_env.txt" "${MANIFOLD}:udta-manifold3-indoor-v0.1.0/logs/board_01_console.txt" "${MANIFOLD}:udta-manifold3-indoor-v0.1.0/runs/board_01/summary.json" "${MANIFOLD}:udta-manifold3-indoor-v0.1.0/runs/board_01/frames.jsonl" /home/stafff/my_work/UDTA/output/deployment/indoor_board_results/
```

| 必留记录 | 填写结果 |
|---|---|
| 板端系统、Python 和依赖版本 | |
| 包校验是否通过 | |
| 处理帧数和不同帧数 | |
| 核心算法耗时中位数、P95 和最大值（ms） | |
| RGB、深度、位姿各自的采集结果与文件位置 | |
| 未完成项及错误原文 | |

## 维护入口

项目目录里的 `gazebo_indoor.closed_run --record-replay` 负责额外保存仿真采集数据。板端运行入口是包内 `replay.py`，它把样例交给 `gazebo_indoor/guidance.py`，再逐帧对照参考输出。需要重新做样例时，从项目根目录运行以下两条命令并使用新的目录名和包名。

```bash
env OPENBLAS_NUM_THREADS=1 LP_NUM_THREADS=2 /usr/bin/python3 -u -m gazebo_indoor.closed_run --target drone --case box --record-replay --out output/gazebo_closed/board_fixture_02/drone_box
bash deployment/manifold3_indoor/build.sh output/gazebo_closed/board_fixture_02/drone_box udta-manifold3-indoor-v0.1.1
```
