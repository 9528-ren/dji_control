# UDTA 12 月 21 日离线验收基线

2026-12-22 · 使用已保存的 JSONL 和录像做本地核对。

## 核对结果

| 材料 | 遥控器版本 | 已覆盖 | 结果 |
|---|---|---|---|
| 实飞组合日志 | 0.24.11-msdk | 广角，人员、汽车和卡车锁定 | 板端 5,659 帧，遥控器 5,406 帧。两端可配对 5,321 帧，检查的检测框、锁定目标、身份和状态逐帧完全一致。 |
| 实飞退出事件 | 0.24.11-msdk | 已记录的退出原因 | 共 11 条，其中达阈值 4 条、观测持续失效 2 条、飞手停止 2 条、画面或锁定重置 2 条、手动切换 1 条。 |
| 停桨地面日志 | 0.24.12-msdk | 广角预览 | 275 条已消费观测均可与本机帧记录配对。应用记录的估算帧龄 P95 为 301 ms，计算采用最近秩法。 |
| 广角录像 | 同日实飞材料 | 全段解码 | C++ 工具解码 12,367 帧，与容器声明一致，尺寸均为 1,440 × 1,080。 |

配对键为板端会话、帧号和解码单调时钟。实飞日志中，板端另有 338 帧没有对应遥控器记录，遥控器另有 85 帧晚于板端日志末尾。板端文件最后一行 JSON 被截断。报告保留这些缺口，字段一致率仅针对已配对帧。

停桨记录没有锁定或跟飞事件。所检查的实飞组合没有 0.24.12、固定 3× 或无人机锁定样本。这次核对验证的是历史日志之间的一致性。缺少独立标注和新 PSDK 产物，无法据此判定检测准确率、跟踪质量或移植行为一致性。

## 复现

### C++ 回放工具

V2 中的 `udta_replay` 已实现 JSONL 回放部分。它读取保存好的记录，输出帧配对、字段差异、帧龄和退出事件序列。用 x86_64 上的 GCC 11.4、CMake 3.22 和 json-c 0.15 构建，CTest 通过。对历史实飞与停桨样本，C++ 与下方 Python 脚本的统计一致。该检查覆盖已记录的输出，视频推理和 PSDK 执行环节未纳入。

从 UDTA 根目录运行。

```bash
replay_build="$(mktemp -d /tmp/udta-replay.XXXXXXXX)"
cmake -S deployment/udta_psdk -B "$replay_build"
cmake --build "$replay_build" --parallel 2
ctest --test-dir "$replay_build" --output-on-failure

"$replay_build/udta_replay" \
  --board output/flight_1221_threshold/board.jsonl \
  --rc output/flight_1221_threshold/rc/udta-rc-1797838567511.jsonl

"$replay_build/udta_replay" --rc output/flight_1221_threshold/ground/new.jsonl
```

### 录像解码

在本机有两套 OpenCV 和 FFmpeg。下列命令为这一次构建选用 Ubuntu 自带的匹配库，其他机器可按环境选择对应的 OpenCV 安装。日志回放的默认构建不需要 OpenCV。

```bash
video_build="$(mktemp -d /tmp/udta-video.XXXXXXXX)"
(
  export LD_LIBRARY_PATH=/usr/lib/x86_64-linux-gnu
  cmake -S deployment/udta_psdk -B "$video_build" \
    -DUDTA_REPLAY_WITH_VIDEO=ON \
    -DOpenCV_DIR=/usr/lib/x86_64-linux-gnu/cmake/opencv4 \
    -DCMAKE_EXE_LINKER_FLAGS=-Wl,-rpath-link,/usr/lib/x86_64-linux-gnu
  cmake --build "$video_build" --parallel 2
  "$video_build/udta_replay" --video output/flight_1221_threshold/camera-wide.mp4
)
```

解码器报告了 25 次位置时间重复和 1 次回退。验收采用实际解码帧数。若要验证检测输出与原始画面逐帧对应，仍需同源帧号或可核实的共同时间基准。

### Python 核对脚本

脚本读取保存好的记录，输出统计与文件 SHA-256。

```bash
python3 deployment/rc_plus2/tests/audit_recorded_observations.py \
  --board output/flight_1221_threshold/board.jsonl \
  --rc output/flight_1221_threshold/rc/udta-rc-1797838567511.jsonl

python3 deployment/rc_plus2/tests/audit_recorded_observations.py \
  --rc output/flight_1221_threshold/ground/new.jsonl
```

另用本地临时样本验证重复帧、缺少标识、截断行、跨会话记录及身份字段变化。重复键标为歧义，排除出逐帧比较。

## 原版本地回归

用 JDK 17 和项目缓存的 Android、MSDK 编译依赖运行现有测试。Java 测试以本地 SDK 替身执行，回放输出 19 个结果，脚本正常退出。预览时效及异步预览套件共执行 4 项测试，全数通过。所有结果均对应当前 UDTA 原版。

```bash
replay_checks="$(mktemp -d /tmp/udta-jvm-replay.XXXXXXXX)"
UDTA_MSDK_TOOLCHAIN=/media/stafff/data2/UDTA_validation/toolchain_20261210 \
  UDTA_FOLLOW_TEST_DIR="$replay_checks" \
  bash deployment/rc_plus2/tests/run_person_follow_replay.sh

.venv/bin/python -m unittest \
  deployment.rc_plus2.tests.test_preview_freshness \
  deployment.rc_plus2.tests.test_deferred_preview
```
