# formation_origin

固定上下队形归位到出发完成后的初始编队站位。不是返航至地面起飞点，不降落。

可选 `role`，仅1、2、3；省略时沿用出发锁定角色，显式填写时须与适配器机号一致。

模型节点：`{"skill":"formation_origin","args":{}}`。可用外层 `ids:[机号]` 指定目标，每次调用只支持一架。

调用链：模型 skill 节点 → RuntimeSkills → PresetFlightControl → `TRK,<rid>,VOICE,FORM_ORIGIN,<request_id>[,<role>]`。

request_id 由执行层生成或宿主显式传入32位小写十六进制ID，不由模型填写；相同任务核对状态时沿用ID。传输超时不自动重发。使用严格 VOICE 而非可抢占部分阶段检查的 VOICE_LATEST。

回执保留机载 stage、request_id、detail；请求受理不等于动作完成。查询 `TRK,<rid>,VOICE,STATUS`。失败或中断不自动进入下一阶段；准备/升高分别以 PREPARED/READY 结束，出发/变阵为 COMPLETE，停止为 HELD。

固定场地参数和1/2/3号角色由主仓库控制，技能不会改写。每架飞机独立执行自身脚本，无机间同步承诺。
