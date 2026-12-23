# 2026-12-21 广角人车版本

遥控器 0.24.7-msdk（39，debug，capture_only=false），妙算 3 ground-first-1221-r1。实机证据保存在项目 output/auto_1221 下。两端需配套更新。遥控器只接受 mode=live 且 camera_live=true 的 MOP 实时帧。来源检查依赖板端 live_mop_source.sh 入口，不能检测上游错误接线或证明画面逐帧同步。

广角默认人车优先，原生预览上叠加识别框。可切到搜机再切回。仍可手动点选。跟踪人和跟踪车分别等待唯一人员或唯一车辆（car、truck、bus），10 秒超时。同类多个改为手选。连续三次新观测需置信度至少 0.55、估算帧龄低于 400 ms、相邻框 IoU 至少 0.30。仅确认一次锁定。解除后重新选择。云台随动与飞行授权独立。

车辆仅广角。框宽或高占有效画面对应边达到 12% 时停止，阈值可调。速度上限 0.6 m/s。视角接近正下方且居中或框触边也会停止。参数未经车辆实飞标定。未验证实际制动、速度匹配或移动遮挡后的身份。

## 验证记录

- mixed.jsonl 是早期静态图片链路试验，曾将回放框叠到空房间原生画面。多人不选，单公交车 1121 条跟踪，解除收到 200。测试脚本与图片已从板端版本移除。此记录仅用于定位问题，不能代表现场检测。
- empty.jsonl 是现场空场两按钮检查。ground2.jsonl 含搜机切换。regression.log 是 JVM 自动选择、框停止、控制与身份回归。
- persist.txt 记录板端服务持久配置。board.txt 和 final.jsonl 会话一致。服务重启通过，未做本次断电试验。
- final.jsonl 为安装后 32.29 秒实景空场，330 帧，10.19 Hz，估算观测帧龄中位 227 ms，P95 294 ms。预览尺寸确认前曾出现 2631 ms 的纹理更新间隔，确认后最大 84 ms。没有锁定、云台开启和飞行指令。未测镜头到显示屏的物理延迟。

## 回退

停桨后移除板端用户服务 udta-mop-field.service.d 中的 99-auto1221.conf，保留 95-udta-idle.conf，执行 systemctl --user daemon-reload 和 systemctl --user restart udta-mop-field。遥控器配套备份在 output/center_stop/deployed/center-0.24.6-msdk.apk。回退后核对版本、会话和实时流。
