# flight_depart

升高完成后按机号飞至固定场地终点。固定航向33°，场地地面基准以上7米，先到前方约17.32米中间点，再到前方约27.32米终点。站位侧向偏移按role为-5/0/+5米。不是以当前起飞点为原点的通用前进。

必填 `role`，仅1、2、3，必须由用户指定，并与适配器绑定机号一致。

模型节点：`{"skill":"flight_depart","args":{"role":1}}`。可用外层 `ids:[机号]` 指定目标，每次调用只支持一架。

调用链：模型 skill 节点 → RuntimeSkills → PresetFlightControl → `TRK,<rid>,VOICE,DEPART,<request_id>,<role>`。

request_id 由执行层生成或宿主显式传入32位小写十六进制ID，不由模型填写；相同任务核对状态时沿用ID。传输超时不自动重发。使用严格 VOICE 而非可抢占部分阶段检查的 VOICE_LATEST。

回执保留机载 stage、request_id、detail；请求受理不等于动作完成。查询 `TRK,<rid>,VOICE,STATUS`。失败或中断不自动进入下一阶段；准备/升高分别以 PREPARED/READY 结束，出发/变阵为 COMPLETE，停止为 HELD。

固定场地参数和1/2/3号角色由主仓库控制，技能不会改写。每架飞机独立执行自身脚本，无机间同步承诺。
