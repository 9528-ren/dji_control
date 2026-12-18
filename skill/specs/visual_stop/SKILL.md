# visual_stop

停止人员跟踪／定向侦察并关闭人员识别。args 必须为空对象。

实机调用链：模型 skill 节点 → RuntimeSkills → VisionControl.stop → 依次发送 `TRK,<rid>,FOLLOW_STOP` 和 `TRK,<rid>,FOLLOW_DETECT_STOP`。第一条失败仍尝试第二条；任一回执未确认则返回 stop_unconfirmed，不报告成功。立即撤销本适配器的心跳所有权，清除缓存检测快照。

不发送起飞、返航或降落，不停止独立 OBSERVE 观测或 BOX 找箱任务。无队列自动清理承诺：宿主调度器应取消尚未投递的视觉计划。accepted 仅表示两个停止请求均受理，最终控制权释放以机载状态为准。

预设飞行脚本停止使用 flight_stop。
