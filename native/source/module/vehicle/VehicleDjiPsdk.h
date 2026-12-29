#pragma once
#include <mutex>
#include <atomic>
#include <string>

#include "VehicleBase.h"
#include "dji_flight_controller.h"
#include "dji_network_rtk.h"
#include "dji_typedef.h"

namespace maicro {
class VehicleDjiPsdk : public VehicleBase {
public:
  VehicleDjiPsdk();
  ~VehicleDjiPsdk();

  int64_t InitVehicleObject(const ConfM3Gimbal *conf);

  int64_t StartApplication(void);

  void DeInitVehicleObject(void);

  /*******************************************************
   * 云台控制
   *******************************************************/
  int64_t ResetGimbal(E_MaicroMountPosition pos);

  int64_t RotateGimbal(E_MaicroMountPosition pos, float32_t pitch,
                       float32_t roll, float32_t yaw, float64_t time,
                       bool isRelative);

  int64_t SetGimbalMode(E_MaicroMountPosition pos,
                        E_MaicroGimbalMode gimbalMode);

  /******************************************************
   * 飞行控制
   *******************************************************/
  bool IsFlightCtrlReady(void) { return flightCtrlReady_; }
  int64_t StartFlightControl(void);
  int64_t StopFlightControl(void);
  FlightControlOwner ControlOwnerSnapshot() const override;
  int64_t FlightControlTakeoff(void);
  int64_t FlightControlLanding(void);
  int64_t FlightControlConfirmLanding(void);
  int64_t FlightControlGoHome(void);
  int64_t EmergencyBrake(void) override;
  int64_t CancelEmergencyBrake(bool force = false) override;
  int64_t FlyToPosition(const S_MaicroPosition &target,
                        float32_t minEnrouteHeight, uint8_t speed);
  uint8_t QueryFlyToMissionState(void) { return s_flyToMissionState; }
  float32_t QueryFlyToRemainDistance(void) { return s_flyToRemainDistance; }
  int64_t SetVelocityControlBody(void);
  int64_t SetVelocityControlGround(void);
  int64_t FeedVelocity(const VelocityVector &v,
                       const VelocityLimits &limits) override;

  /*******************************************************
   * 状态查询
   *******************************************************/
  int64_t QueryDroneStatus(E_MaicroFlightStatus &status);
  int64_t QueryDroneDisplayMode(uint8_t &mode);
  int64_t QueryDronePosition(S_MaicroPosition &position);
  int64_t QueryDroneRelativeHeight(float32_t &height);
  int64_t QueryDroneHeightFusion(float32_t &height);
  int64_t QueryGimbalAngles(S_MaicroGimbalAngles &angles);
  int64_t QueryTrackGimbalAngles(S_MaicroGimbalAngles &angles) override;
  uint64_t TrackGimbalSampleSequence() const override;
  int64_t QueryDroneYaw(float32_t &yawDeg);
  bool ReadTelemetry(VehicleTelemetry &out) override;
  bool ReadGroundTakeoffPoint(GroundTakeoffPoint &out) override;
  uint32_t ControlLossCount() const override;
  uint32_t ExternalControlLossCount() const override;
  int64_t QueryRtkSolution(uint8_t &solution);

  /// 数据录制钩子: 挂接 CSV 行输出并订阅 HARD_SYNC(IMU+400Hz同步时标)。
  /// 既有遥测订阅不动, 录制只是在同一回调里多写一行文件。
  int64_t StartRecordTap(RecordLineFn sink = nullptr, void *ctx = nullptr) override;
  void StopRecordTap() override;

  /// 原始雷达点云录制钩子: 录制期临时订阅 Perception 雷达数据(M400 机身
  /// 激光雷达原始点), 停止时退订。机型/固件不支持时返回非 0 并降级。
  int64_t StartLidarTap(RecordLidarFn sink, void *ctx) override;
  void StopLidarTap() override;

  /**
   * 负载网络 RTK 机载服务状态(见 E_DjiNetworkRtkOnboardState, 2=DJI_TRANSFER
   * 传输中)。 返回 -1 表示"从未收到回调上报", 即该机型不带负载网络RTK 或 RTK
   * 源在别处 (遥控器/D-RTK2)。调用方不得把 -1 当作 RTK 故障。
   */
  int64_t QueryNetworkRtkState(uint8_t &state) {
    uint8_t v = s_netRtkState.load();
    if (v == kNetRtkUnknown)
      return -1;
    state = v;
    return 0;
  }

private:
  /*******************************************************
   * 内部回调
   *******************************************************/
  // joystick控制权变更回调
  static T_DjiReturnCode FlightControlJoystickCtrlAuthSwitchEventCallback(
      T_DjiFlightControllerJoystickCtrlAuthorityEventInfo eventData);

  // 飞往指定点任务状态回调
  static T_DjiReturnCode
  FlyToMissionInfoCallback(T_DjiFlightControllerOpenMis eventData);

  // 负载网络 RTK 状态回调(只写原子量, 不做任何阻塞操作)
  static void NetworkRtkStateCallback(E_DjiNetworkRtkOnboardState state);

  // 挂载位置转换
  static E_DjiMountPosition
  MountPositionConvert(E_MaicroMountPosition position);

  /**
   * 自动探测大疆相机云台所在的挂载口。
   * 逐口调用 DjiCameraManager_GetCameraConnectStatus 查询连接状态, 并用
   * GetCameraType 排除掉我们自己(本载荷以 DJI_CAMERA_TYPE_PSDK 注册,
   * 也会报告"已连接", 不排除就会选中自身)。
   * 返回 MAICRO_MOUNT_POSITION_UNKNOWN 表示没有任何相机在位。
   * 探测期间不发送任何飞行指令, 不改变机身状态。
   */
  E_MaicroMountPosition DetectGimbalMountPos(void);

  /**
   * 云台操作前置检查: 无相机在位时只警告一次并返回 false,
   * 避免按键被反复触发时刷满 0x000000E1 错误日志。
   */
  bool EnsureGimbalAvailable(const char *op);

private:
  /*******************************************************
   * 初始化设置
   *******************************************************/
  int64_t InitVehiclePsdk(const ConfM3Gimbal *conf);

  int64_t InitVehicleModule(void);

  int64_t InitVehicleSubscription(void);

private:
  bool gimbalReady_ = false;
  std::mutex trackCameraMutex_;
  bool trackCameraReady_ = false;
 public:
  int64_t StartTrackPhoto() override;
  int TrackPhotoState() override;
  CameraTargetRange ReadCameraTargetRange() override;
  int64_t CancelAutoLanding() override;
 private:
  bool fcSubscriptionReady_ = false;
  bool flightCtrlReady_ = false;
  /** 录制期临时订阅的 HARD_SYNC(400Hz) 是否由本实例持有, Stop 时退订 */
  bool hardSyncSubscribed_ = false;
  /** M400 等不支持 HARD_SYNC 的机型: 录制期临时订阅的原始加速度/角速度
   * (各50Hz, FRD 机体系) 是否由本实例持有, Stop 时退订 */
  bool imuRawAccelSubscribed_ = false;
  bool imuRawGyroSubscribed_ = false;
  /** 录制期临时订阅的 Perception 原始雷达是否由本实例持有, Stop 时退订 */
  bool lidarSubscribed_ = false;
  /** 无相机云台时的提示已发过, 后续同类失败降级为 DEBUG 不刷错误日志 */
  bool gimbalNoCameraWarned_ = false;
  /** 上次探测本身失败(如相机管理模块初始化失败), 结果不可信, 不能当成"无相机" */
  bool gimbalProbeInconclusive_ = false;

  /** PSDK 急停已下发但尚未取消。飞控在此状态下禁止水平摇杆动作, 因此任何
   * 恢复飞行的路径都要先 CancelEmergencyBrake。 */
  std::atomic<bool> emergencyBrakeLatched_{false};

  static std::atomic<uint8_t> s_flyToMissionState;
  static std::atomic<float32_t> s_flyToRemainDistance;

  /** "从未收到网络RTK状态上报"的哨兵值(E_DjiNetworkRtkOnboardState 合法值为
   * 0~6) */
  static const uint8_t kNetRtkUnknown = 0xFF;
  static std::atomic<uint8_t> s_netRtkState;
};
} // namespace maicro
