# person_detect

人员识别开关。`enabled` 为布尔值，省略时为 true。不取得飞行控制权。

实机调用链：模型 skill 节点 → RuntimeSkills → VisionControl.detect → `TRK,<rid>,FOLLOW_DETECT` 或 `TRK,<rid>,FOLLOW_DETECT_STOP`。

返回 accepted 仅表示请求受理，不表示模型加载完成。检测结果由 `VDET` 提供，加载和推理就绪状态查询 `FOLLOW_STAT`。关闭人员识别会结束关联的人员跟踪；独立 OBSERVE 观测可能仍保持取流。
