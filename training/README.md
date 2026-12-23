# Qwen3-1.7B 技能规划器微调说明（`v10` / `v11`）

本文档记录 `planner-sim` 分支本次新增的本地 `Qwen3-1.7B-emerge-planner-v9-Q8_0.gguf` 技能规划微调链路、改动内容、复现命令及评估结果。

## 1. 本次改动清单

新增文件（均未修改现有运行时配置与代码）：

| 文件 | 说明 |
| --- | --- |
| `prompts/skill-compact-system.txt` | `v10` 精简系统 Prompt（759 字符，229 tokens） |
| `prompts/skill-compact-system-v11.txt` | `v11` 精简系统 Prompt（984 字符，349 tokens），补齐八方位罗盘角、正方形拆分、预设技能/通用编队与 `rotate`/`directional_recon` 区分规则 |
| `training/gguf_to_hf_qwen3.py` | 将本地 `Q8_0`/`F16`/`F32` `qwen3` GGUF 反量化导出为 BF16 Hugging Face 权重，并仅从 GGUF 元数据离线重建 ByteLevel BPE `tokenizer.json`（无需联网下载） |
| `training/build_skill_dataset.py` | 生成覆盖 13 个技能 + 7 个基础飞行动作 + `multi_step` + `negative`（共 20 类）的去重 SFT 数据集；每条正/负样本均经 `skill.planner.validate_steps()` 与 `validate_intent()` 校验。`--v11` 模式支持 clean labels、扩充负样本与 `--exclude-meta` 零泄漏排除 |
| `training/train_mlx_lora.py` | 基于 `mlx_lm` 的精确 prompt-masking LoRA 训练脚本（绕开 `mlx_lm 0.29.1` `CompletionsDataset` bug），限制 Metal 缓存为 256 MB 并在 report/eval 时清理缓存 |
| `training/fuse_and_export_gguf.py` | 将训练好的 MLX LoRA 适配器（`scale * B^T @ A^T`）直接融合回未量化的 BF16 HF 基座，避免二次量化误差 |
| `training/mlx_to_peft_lora.py` | 将 MLX `adapters.safetensors` 转为 Hugging Face PEFT 格式，供 `llama.cpp` 的 `convert_lora_to_gguf.py` 导出 GGUF LoRA 补丁 |
| `models/lora/qwen3-1.7b-skills-v11-lora-f16.gguf` | **`v11` LoRA `F16` 增量补丁**（`34,892,064` B / **`33.28 MiB`**，仅融合整包的 1/52.6，可随 Git 直接分发并由 `llama-server --lora` 直接加载） |
| `training/eval_skill_gguf.py` | 通过本地 `llama-server` 在 **RAW `json_object` 模式**（关闭正则 Schema 强约束）下评估导出 GGUF 的 Exact / Schema / Intent 准确率与平均时延 |
| `training/README.md` | 本说明文档 |

### 未修改 / 未提交内容
- 未改动 `cfg/skill_planner.json`、`cfg/skill_planner.local.json`、`skill/prompts.py` 和 `prompts/skill-system.txt`（不影响 `skill/tests/test_prompts.py`）。
- 原基座 `Qwen3-1.7B-emerge-planner-v9-Q8_0.gguf`（SHA-256 `d04f0452fe0c9b7f5c5911be005f8a4a3e19fb358d3a65fc92d7c5d6a0aa1c75`）保持未动。
- 本地大权重产物不纳入 Git：`dist/qwen3-1.7b-skills-v10-Q8_0.gguf`、`dist/qwen3-1.7b-skills-v11-Q8_0.gguf`（`/dist/` 已被 `.gitignore` 忽略）及本地 VLM 目录 `Qwen_4B_Q8_0/`。

## 2. `v10` → `v11` 主要改进

1. **精简 Prompt 补齐关键规则**（`prompts/skill-compact-system-v11.txt`，229 → 349 tokens）：
   - 补回八方位罗盘映射：`北0/东北45/东90/东南135/南180/西南225/西270/西北315`；
   - 显式规定 `relative_move` 全枚举方向与「正方形拆 `forward/right/backward/left` 四步」；
   - 区分 `rotate(heading_deg)`（「回到/朝向/面向正方位」）与 `directional_recon(heading_deg)`；
   - 区分 `flight_ascend`（非 `relative_move`）、`formation_vertical`（预设上下变阵，非 `formation`）、`formation_origin`（预设归位，非返航）以及 `escort` 不同领机拆多节点。
2. **数据质量与分布修复**（`training/build_skill_dataset.py --v11`）：
   - 修复单机 `formation_front`、`formation_vertical`、`formation_origin` 在旧版本中随机 50/50 填 `args={"role": id}` vs `args={}` 的标签噪声，统一为确定性的 `args={}`（`skill/runtime.py` 默认使用 `self.aircraft_id`；`flight_depart` 仍强制保留 `role=ids[0]`）；
   - 将唯一负样本（否定句、拍照录像/云台/变焦、经纬度/POI/目标物、状态提问、非法机号 4/5/6、闲聊等）从 60 条扩充至 170+ 条；
   - 加强薄弱类别采样：`directional_recon`、`escort`（含链式伴飞）、`formation`（`vertical`/`column`）、`relative_move`（正方形与八个绝对方向）、`rotate`（绝对朝向）、`flight_ascend`/`flight_depart`/`formation_vertical`/`formation_origin`、`multi_step`；
   - 新增 `--exclude-meta`，确保 `v11` 训练集与验证集和 `v10` 的 246 条旧测试集及 `script/verify_skill_planner.py` 的 12 条核心用例 **0 重叠**。
3. **训练覆盖度提升**：
   - `v10` 仅跑 400 iters（约覆盖 1,968 条训练集 20%）；
   - `v11` 跑满完整 1 epoch（1,714 条样本，`iters=1714`, `batch_size=1`, `grad_accum=4`, `rank=16`, `scale=2.0`, `num_layers=28`, `lr=2e-4`, `grad_checkpoint=True`）。

## 3. 绝对方向判断链路说明

执行端已具备完整的绝对方向闭环能力，**不依赖图像或大模型猜测物理北方**：
- **飞控真值**：`module/vehicle/VehicleDjiPsdk.cc` 订阅 DJI PSDK 50 Hz 四元数 `DJI_FC_SUBSCRIPTION_TOPIC_QUATERNION`（NED 坐标系），解算罗盘航向角 `yawDeg`（北 0° / 东 90° / 南 180° / 西 270°，顺时针）。
- **执行转换**：
  - `relative_move` 绝对方向（`north`…`northwest`）：`skill/command_params.py` + `skill/plan_execution.py` 直接取地面 NEU 单位向量 `GROUND_DIRECTION_VECTORS`，不经 `yaw` 旋转直接换算经纬度航点；相对方向（`forward/backward/left/right`）则按 `pose['yaw']` 旋转。
  - `rotate(heading_deg)`：直接将 `heading_deg % 360` 作为 `target_yaw`。
  - `directional_recon(heading_deg)`：经 `FOLLOW_RECON` 下发至 `module/controller/ReconPreparation.h`（及 `BoxSearchMission.h`），按 `remainder(heading - yawDeg, 360)` 转向目标罗盘方向，有云台时再按 `remainder(heading - gimbal.yaw, 360)` 对齐云台后扫视搜索。
- **规划层职责**：1.7B 模型仅负责将中文口令的方向词映射为标准字段与角度值。

## 4. 评估结果对比（RAW `json_object` 模式，未开正则 Schema 强约束）

| 模型 / Prompt | 测试集 | Exact 完全匹配 | Schema 合法 | Intent 合法 | 平均时延 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 原 `v9` + 完整 Prompt（7032 字符） | 119 条 | `18/119` (15.1%) | `57/119` (47.9%) | `35/119` (29.4%) | `1909.1 ms` |
| 原 `v9` + `v10` Prompt（760 字符） | 246 条 | `23/246` (9.35%) | `127/246` (51.6%) | `112/246` (45.5%) | `2249.2 ms` |
| `v10` + `v10` Prompt（760 字符） | 246 条 | `158/246` (64.2%) | `217/246` (88.2%) | `184/246` (74.8%) | `872.7 ms` |
| **`v11` + `v11` Prompt（984 字符）** | **246 条（旧共享，0 重叠）** | **`235/246` (95.53%)** | **`245/246` (99.59%)** | **`245/246` (99.59%)** | **`866.5 ms`** |
| **`v11` + `v11` Prompt（984 字符）** | **213 条（新留出）** | **`208/213` (97.65%)** | **`211/213` (99.06%)** | **`211/213` (99.06%)** | **`812.8 ms`** |
| **`v11` + `v11` Prompt（984 字符）** | **12 条核心用例** | **`11/12` (91.67%)** | **`12/12` (100%)** | **`12/12` (100%)** | **`801.9 ms`** |
| **`v9` + `v11` LoRA `F16` 补丁（33.28 MiB）** | **213 条（新留出）** | **`208/213` (97.65%)** | **`211/213` (99.06%)** | **`211/213` (99.06%)** | **`643.5 ms`** |
| **`v9` + `v11` LoRA `F16` 补丁（33.28 MiB）** | **12 条核心用例** | **`11/12` (91.67%)** | **`12/12` (100%)** | **`12/12` (100%)** | **`574.8 ms`** |

已入库的 LoRA 增量补丁（SHA-256）：
- `models/lora/qwen3-1.7b-skills-v11-lora-f16.gguf`（`34,892,064` B / `33.28 MiB`）：`4b21c0512172abd81931d21bc37e293005d8b2474c16327990b5fd61833b0041`

本地完整融合产物 SHA-256（未入库）：
- `dist/qwen3-1.7b-skills-v10-Q8_0.gguf`（1,743.77 MiB）：`0052f9ce50ba4c5ab897f7329eb8148a2a6c230ca1697f3fa0f460dd17053914`
- `dist/qwen3-1.7b-skills-v11-Q8_0.gguf`（1,743.77 MiB）：`eebe5f08dcf04954434646822fe66039502e1298482b99cdc3b80c3cc494a020`

### 剩余极少数边界情况
- 核心 12 条用例中唯一字面差异为「以2号为领机，1号和3号左右伴飞，间距4米」输出等价的 `side: "both"`（`verify_skill_planner.py` 语义校验直接接受）。
- 旧 246 条测试集中的非字面匹配主要为 4 条旧数据集随机 `role` 标签差异、3 条等价 `escort` `side: "both"`、2 条缺机号返回空计划 `[]`，以及 2 条 `person_follow` 小瑕疵（未指定目标时填 `target_id: null`，以及误将 `三号机` 填入 `target_id: 3`）。
- 新 213 条测试集中的 5 条非字面匹配：2 条 `directional_recon` 多填了默认 `speed_mps`、1 条 `person_follow` 多机混写被拆节点并拒绝、1 条 `让4号机降落` 输出 `ids:[4]`（被 `invalid_model_aircraft` 拦截）、1 条等价 `escort` `side: "both"`。

## 5. 复现步骤

### 直接使用仓库里的 `v11` LoRA 补丁（无需重新训练）

前提：本地已有原 `v9` 基座 `Qwen3-1.7B-emerge-planner-v9-Q8_0.gguf`（SHA-256 `d04f0452fe0c9b7f5c5911be005f8a4a3e19fb358d3a65fc92d7c5d6a0aa1c75`）。

```bash
# 运行时直接挂载（每次启动服务带上 --lora，不修改原 v9 文件）
llama-server \
  -m /path/to/Qwen3-1.7B-emerge-planner-v9-Q8_0.gguf \
  --lora models/lora/qwen3-1.7b-skills-v11-lora-f16.gguf \
  -c 2048 -ngl 99 --parallel 1 -t 4 \
  --reasoning off --reasoning-budget 0 \
  --chat-template-kwargs '{"enable_thinking":false}'
```

配合 `prompts/skill-compact-system-v11.txt` 使用。注意：该 `F16` 补丁在 213 条新留出测试集和 12 条核心用例上与融合版 `v11` 得分完全一致（`208/213` Exact、`211/213` Schema/Intent、`12/12` 核心语义通过）。

### 从头训练与导出

在具备 `mlx_lm`、`transformers`、`torch`、`safetensors`、`gguf-py` 与 `llama-quantize` 的 Apple Silicon 环境中执行（以下用 `$WORK` 表示临时工作目录，`$BASE_GGUF` 表示基座 `v9` GGUF，`$LLAMA_CPP` 表示 `llama.cpp` 源码目录，`$PY` 表示 MLX Python 解释器）：

```bash
# 1. 基座 GGUF -> BF16 HF（保持 tie_word_embeddings=True 与 Qwen3ForCausalLM 架构声明）
$PY training/gguf_to_hf_qwen3.py --gguf "$BASE_GGUF" --out "$WORK/base_hf"

# 2. 量化临时 4-bit MLX 训练基座（8 GB 内存下稳定训练的关键）
$PY -m mlx_lm convert --hf-path "$WORK/base_hf" --mlx-path "$WORK/base_mlx_q4" -q --q-bits 4

# 3. 构建 v11 数据集（可选通过 --exclude-meta 排除评估集防泄漏）
python3 training/build_skill_dataset.py \
  --out "$WORK/data_v11" --seed 1101 \
  --system-prompt-file prompts/skill-compact-system-v11.txt \
  --v11

# 4. 完整 1 epoch MLX LoRA 微调（8 GB M3 实测：batch_size=1 + grad_checkpoint=True，峰值显存 2.688 GB）
$PY training/train_mlx_lora.py \
  --model "$WORK/base_mlx_q4" \
  --data "$WORK/data_v11" \
  --adapter-path "$WORK/adapter_v11_q4" \
  --iters 1714 --batch-size 1 --grad-accum 4 --lr 2e-4 \
  --rank 16 --scale 2.0 --num-layers 28 --max-seq-length 520 \
  --steps-per-report 50 --steps-per-eval 200 --val-batches 16 --save-every 400 \
  --grad-checkpoint --seed 1101

# 5. 融合回未量化 BF16 HF 并转换量化为 Q8_0 GGUF
$PY training/fuse_and_export_gguf.py \
  --base-hf "$WORK/base_hf" \
  --adapter-dir "$WORK/adapter_v11_q4" \
  --out-hf "$WORK/fused_v11_hf"
PYTHONPATH="$LLAMA_CPP/gguf-py" $PY "$LLAMA_CPP/convert_hf_to_gguf.py" \
  "$WORK/fused_v11_hf" --outfile "$WORK/fused_v11_bf16.gguf" --outtype bf16
llama-quantize "$WORK/fused_v11_bf16.gguf" dist/qwen3-1.7b-skills-v11-Q8_0.gguf Q8_0

# 6. RAW json_object 评估
python3 training/eval_skill_gguf.py \
  --gguf dist/qwen3-1.7b-skills-v11-Q8_0.gguf \
  --test-meta "$WORK/data_v11/test_meta.jsonl" \
  --system-prompt-file prompts/skill-compact-system-v11.txt \
  --port 18794 --ctx 2048 --alias v11-eval \
  --out "$WORK/eval_v11.json"
```

## 6. 8 GB M3 实测训练基准

- `batch_size=1` + `grad_checkpoint=True`：峰值显存 `2.437–2.688 GB`，约 `0.45 it/s`（零 swap，推荐）。
- `batch_size=2` + `grad_checkpoint=True`：峰值显存 `3.135 GB`，`0.212 it/s`（吞吐略低且内存占用更高）。
- `batch_size=1` + 关闭 `grad_checkpoint`：峰值显存 `4.480 GB`（8 GB 机器上长样本余量过小）。
- `v11`（1,714 条，`Val loss`: `2.241 → 0.001` @ Iter 1600 / `0.007` @ Iter 1714）总训练耗时 `1h08m`。

## 7. 后续接入项目运行建议

如需将 `v11` 设为默认规划模型：
1. 在 `skill/prompts.py` 与 `skill/planner.py` 中增加配置驱动的精简 Prompt 开关（保留默认 `execution_prompt()` 以兼容 `skill/tests/test_prompts.py`）；
2. 更新 `cfg/skill_planner.json` / `cfg/skill_planner.local.json` 的模型路径、alias 与 `model_sha256`（注意 `Planner.health()` 校验 `n_params == 1720574976` 与 `ftype == 'Q8_0'`）；
3. 运行单元测试与真实规划校验：
   ```bash
   PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s skill/tests -p 'test_*.py'
   PYTHONDONTWRITEBYTECODE=1 python3 script/verify_skill_planner.py
   ```

## 8. `v12` 增量微调记录（基于 `v11`，不含无主语正样本）

针对 `v11` 在 100 条口语指令测试中暴露的短板（根本原因之一是旧版 `skill/planner.py` 的 `validate_intent` 曾在构建 `v11` 数据时静默过滤了大量 `停止跟踪`/`结束侦察` 样本），基于 `dist/qwen3-1.7b-skills-v11-Q8_0.gguf` 完成增量 LoRA 微调（`training/build_skill_dataset.py --v12`）：

- **数据与训练**：`train: 836`、`valid: 97`、`test: 97`（严格排除全部 110 条评测指令；无主语 `person_detect` 正样本为 `0`），复用 `prompts/skill-compact-system-v11.txt`。`iters=836`、`batch_size=1`、`grad_accum=4`、`rank=16`、`scale=2.0`、`num_layers=28`、`lr=8e-5`、`grad_checkpoint=True`、`seed=1201`；耗时 `29m56s`，`Val loss: 0.059 → 0.001`。
- **产物与 SHA-256**：
  - `dist/qwen3-1.7b-skills-v12-Q8_0.gguf`（本地融合整包，未入库）：`2badfdd5e9fc8ae0a6cb0e7a4102536d851a3486e2532ef3df310cec203f2c55`
  - `models/lora/qwen3-1.7b-skills-v12-lora-f16.gguf`（`33M` / 392 张量，`v11 → v12` 增量补丁）：`a8f741f094ea571a6de06fcdf31353aebe34192b4c74dc9f7d0e1ca4221ba79e`
- **评估结果**：

| 模式 | 测试集 | 通过 / 指标 | `visual_stop` | `以2号机为基准进行前后编队` | 平均时延 |
| --- | --- | --- | ---: | --- | ---: |
| `v12` 融合版（RAW） | 97 条新留出 | Exact `95/97` (97.94%)，Schema/Intent `97/97` (100%) | — | — | `734.0 ms` |
| `v12` 融合版（RAW，无 Schema） | 100 条 | `97/100`（实质 `99/100`，仅 `#91` 误判） | **`6/6`** | `column` ✅ | `741.3 ms` |
| `v12` 融合版（静态 Schema，无 `INTENT_WORDS`） | 100 条 | `97/100`（实质 `99/100`） | **`6/6`** | `column` ✅ | `758.3 ms` |
| **`v12` 融合版（完整 `Planner`）** | **100 条** | **`98/100`**（剩余 2 条均为安全拦截，实质 **`100/100`**） | **`6/6`** | **`column` ✅** | **`656.0 ms`** |
| **`v9` + `--lora v11,v12`（RAW）** | **100 条** | **`97/100`**（与融合版完全一致） | **`6/6`** | **`column` ✅** | **`703.5 ms`** |

- **双补丁挂载启动示例**（与 `v12` 融合版一致）：
  ```bash
  llama-server \
    -m /path/to/Qwen3-1.7B-emerge-planner-v9-Q8_0.gguf \
    --lora models/lora/qwen3-1.7b-skills-v11-lora-f16.gguf,models/lora/qwen3-1.7b-skills-v12-lora-f16.gguf \
    -c 2048 -ngl 99 --parallel 1 -t 4 \
    --reasoning off --reasoning-budget 0 \
    --chat-template-kwargs '{"enable_thinking":false}'
  ```
