# 项目提示词

此目录位于 `dji_control` 根目录，不需要 `m400/`。`skill/prompts.py` 从这里读取文本，保留原有 Python 常量和组合函数；下次启动进程时读取修改后的文件。

| 文件 | 用途 |
| --- | --- |
| `skill-system.txt` | 当前13技能执行接口的规划约束；由 `execution_prompt()` 组合技能目录使用 |
| `basic-prompt.txt` | 基础动作与视觉技能规划 |
| `group-header.txt`、`group-rules.txt`、`swarm-prompt-addendum.txt` | 编队、伴飞和多机参数规则 |
| `m400-scope-rules.txt`、`m400-square-example.txt`、`m400-compact-prompt-template.txt`、`m400-retry-feedback.txt` | 原M400完整规划器的范围约束、正方形示例、模板与重试反馈 |
| `m4e-compact-prompt.txt`、`m4e-arrival-prompt.txt` | M4E规划与到达判定 |
| `intent-prompt.txt` | 单步起降意图识别 |
| `bench-intent-prompt-addendum.txt`、`bench-sequence-prompt-addendum.txt` | 台架意图与顺序规则 |
| `reference/M400-Qwen-Prompts.txt` | 之前的完整原始导出，含历史提示词及Schema，原样保留 |
| `reference/parking-scene-system.txt` | 之前的停车场找车系统提示词，原样保留供参考 |

`reference/manifest.json` 保存原始参考文件的SHA-256与字节数。历史导出包含多套任务和Schema，不作为单条系统提示词加载。当前技能API不执行历史提示词中提及的任意导航、条件循环或拍照动作。

```python
from skill.prompts import DEVICE_PROMPT, execution_prompt
from skill.registry import execution_schema

system_message = execution_prompt()
response_schema = execution_schema()
```

`execution_prompt()` 保留原 `SWARM_BASIC_PROMPT` 的编排方式，并追加 `skill-system.txt` 的13技能接口约束。当前自然语言服务直接使用该提示词和原用户句子，每次提交只进行一次Qwen推理；Schema按本次明确提到的技能类别与机号进一步收窄，无效输出不执行、不重试，也不用规则计划替代。

`GET /api/skills/prompts` 提供系统提示词与基础执行Schema。`./script/start_web_demo.command` 同时启动原Qwen权重与网页技能服务，网页可自然语言生成计划、预览并确认执行。模型输出不能跳过确认直接发送到设备；云端语音识别仍未接入。
