# person_follow

通过主仓库 VisualFollowMission 跟踪人员，技能层不重写控制回路。

参数：`target_id` 可选且只能来自用户指定的当前人员编号；`speed_mps` 为 0.2–2，默认 0.5 米/秒；`height_fraction` 为 0.15–0.65，默认 0.35。省略 target_id 时仅允许一个有效人员，多人要求指定编号。

实机调用链：模型 skill 节点 → RuntimeSkills → VisionControl.follow → `TRK,<rid>,FOLLOW_START,<epoch>,<id>,<speed>,<height_fraction>`。

适配层先查询 FOLLOW_STAT，再读取新鲜 VDET：必须推理就绪、epoch 一致、帧年龄加本地等待不超过1200毫秒、目标存在。不会使用主仓库自动择优选人的简写接口。飞机在空中、任务互斥、控制权和底层反馈由主仓库再次校验。不会自动起飞或降落。

accepted 不等于开始运动或完成。返回 lease_id；原操作会话需每3秒以内调用 heartbeat(session_id, lease_id)，推荐1秒。会话或代次不匹配、超时、后端非跟踪状态时不续租；主仓库5秒租约到期自行收尾。适配层不在后台自动续租，跨客户端排他权不由该协议保证。
