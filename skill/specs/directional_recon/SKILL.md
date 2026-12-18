# directional_recon

按罗盘方位原地寻找人员，锁定后进入主仓库人员跟踪。

必填 `heading_deg`：0 ≤ 角度 < 360；北0、东90、南180、西270。缺少方向时拒绝，不猜方向。可选 `speed_mps`（0.2–2，默认0.5）和 `height_fraction`（0.15–0.65，默认0.35）。

实机调用链：模型 skill 节点 → RuntimeSkills → VisionControl.recon → `TRK,<rid>,FOLLOW_RECON,<heading>,<speed>,<height_fraction>`。

只封装基础原地搜索接口，不调用会向前平移搜索的 FOLLOW_RECON_V2。主仓库负责空中状态、共享工作线程与控制权校验。不自动起降。受理后通过返回的 lease_id 由原操作会话每3秒以内续租，推荐1秒；规则同 person_follow。
