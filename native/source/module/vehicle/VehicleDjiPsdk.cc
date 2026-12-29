#include <algorithm>
#include <cstdlib>
#include <cmath>
#include "VehicleDjiPsdk.h"
#include "GroundTakeoffTracker.h"
#include "controller/GimbalModePolicy.h"

#include <unistd.h>
#include <math.h>
#include <string.h>

#include <chrono>
#include <mutex>
#include <atomic>
#include <thread>
#include <cstdarg>
#include <cstdio>

#include "MaicroLogger.inl"
#include "conf/ConfM3Gimbal.h"
#include "dji_aircraft_info.h"
#include "dji_camera_manager.h"
#include "dji_core.h"
#include "dji_fc_subscription.h"
#include "dji_gimbal_manager.h"
#include "dji_liveview.h"
#include "dji_perception.h"
#include "dji_high_speed_data_channel.h"
#include "dji_psdk/dji_psdk_api.h"

#define RAD2DEG(x) ((x) * 180.0 / M_PI)
#define DEG2RAD(x) ((x) * M_PI / 180.0)

namespace maicro {
namespace {
using TelemetryClock = std::chrono::steady_clock;

template <class T> struct TelemetrySlot {
  T data{};
  T_DjiDataTimestamp timestamp{};
  TelemetryClock::time_point received{};

  bool Fresh(TelemetryClock::time_point now) const {
    return received != TelemetryClock::time_point{} &&
           now - received <= std::chrono::milliseconds(600);
  }
  uint32_t AgeMs(TelemetryClock::time_point now) const {
    if (received==TelemetryClock::time_point{}) return UINT32_MAX;
    return static_cast<uint32_t>(std::chrono::duration_cast<std::chrono::milliseconds>(now-received).count());
  }
};

std::mutex telemetryMutex;
TelemetrySlot<T_DjiFcSubscriptionFlightStatus> slotFlightStatus;
TelemetrySlot<T_DjiFcSubscriptionDisplaymode> slotDisplayMode;
TelemetrySlot<T_DjiFcSubscriptionPositionFused> slotPosition;
TelemetrySlot<T_DjiFcSubscriptionAltitudeFused> slotAltitude;
TelemetrySlot<T_DjiFcSubscriptionQuaternion> slotAttitude;
TelemetrySlot<T_DjiFcSubscriptionRtkPositionInfo> slotRtkSolution;
TelemetrySlot<T_DjiFcSubscriptionRtkPosition> slotFleetRtkPosition;
// RTK_POSITION_INFO 话题偶发垃圾字节(外场实测 sol=192/26/139/246 等非法值, 伴随 fixed=0),
// 直接透传会让 App/网页 RTK 指示在黄绿之间狂跳。只放行协议合法解值;
// 非法帧在 2s 内保持上一合法值去抖, 超时归 0(无解), 避免瞬时垃圾造成指示跳变。
// telemetryMutex 由调用方持有(ReadTelemetry/QueryRtkSolution)。
bool RtkSolutionLegal(uint8_t value) {
  return value == 0 || value == 1 || value == 2 || value == 4 || value == 5 ||
         value == 16 || value == 34 || value == 50;
}
uint8_t lastLegalRtkSolution = 0;
TelemetryClock::time_point lastLegalRtkAt{};
uint8_t SanitizeRtkSolution(uint8_t value, TelemetryClock::time_point now) {
  if (RtkSolutionLegal(value)) {
    lastLegalRtkSolution = value;
    lastLegalRtkAt = now;
    return value;
  }
  if (lastLegalRtkAt != TelemetryClock::time_point{} &&
      now - lastLegalRtkAt <= std::chrono::milliseconds(2000))
    return lastLegalRtkSolution;
  return 0;
}
TelemetrySlot<T_DjiFcSubscriptionGimbalAngles> slotTrackGimbalAngles;
// Optional, observational only: unsupported diagnostics never alter flight admission.
TelemetrySlot<T_DjiFcSubscriptionControlDevice> slotDiagControl;
TelemetrySlot<T_DjiFcSubscriptionRCWithFlagData> slotDiagRc;
TelemetrySlot<T_DjiFcSubscriptionVelocity> slotDiagVelocity;
TelemetrySlot<T_DjiFcSubscriptionAvoidData> slotDiagAvoid;
uint32_t landingCount = 0;
GroundTakeoffTracker groundTracker;
// telemetryMutex is held by every caller.
void ObserveGroundPosition() {
  const auto now=TelemetryClock::now();
  if(!slotFlightStatus.Fresh(now))return;
  const auto &p=slotPosition.data;
  S_MaicroPosition position{RAD2DEG(p.longitude),RAD2DEG(p.latitude),p.altitude,p.visibleSatelliteNumber};
  groundTracker.Observe(static_cast<E_MaicroFlightStatus>(slotFlightStatus.data),landingCount,position,
    slotPosition.Fresh(now),std::chrono::duration_cast<std::chrono::milliseconds>(now.time_since_epoch()).count());
}
std::atomic<uint32_t> controlLossCount{0};
std::atomic<uint32_t> externalControlLossCount{0};
std::atomic<int> observedControlOwner{-1};
std::atomic<uint64_t> authorityObservationSequence{0};
std::mutex authorityObservationMutex;

template <class T>
bool StoreTelemetrySlot(TelemetrySlot<T> &slot, const uint8_t *data, uint16_t bytes,
                     const T_DjiDataTimestamp *timestamp) {
  if (!data || !timestamp || bytes < sizeof(T))
    return false;
  if (slot.received != TelemetryClock::time_point{} &&
      slot.timestamp.millisecond == timestamp->millisecond &&
      slot.timestamp.microsecond == timestamp->microsecond)
    return false;
  memcpy(&slot.data, data, sizeof(T)); // 兼容 SDK 末尾带对齐填充的数据
  slot.received = TelemetryClock::now();
  slot.timestamp = *timestamp;
  return true;
}

// ---- 数据录制钩子(RecorderService) ----
// 录制关闭时 recordSink 为空, 回调只多一次原子读, 热路径语义不变。
// 行格式统一: pc_ms,pc_us,wall_us,<通道字段...>
//   pc_ms/pc_us = PSDK 飞控时钟(跨通道对齐主键);
//   wall_us     = 本机单调钟微秒(采样时刻, 供外推 GPS 周/外接雷达对齐)。
std::atomic<VehicleBase::RecordLineFn> recordSink{nullptr};
std::atomic<void *> recordCtx{nullptr};

int64_t RecordWallUs() {
  return std::chrono::duration_cast<std::chrono::microseconds>(
             std::chrono::steady_clock::now().time_since_epoch())
      .count();
}

// 通道编号与 record/RecorderService.h 的 RecChannel 一一对应。
enum {
  kRecImu = 0, kRecQuat, kRecGimbal, kRecPos,
  kRecRtkPos, kRecRtkInfo, kRecGps, kRecFrames, kRecChCount
};

void EmitRecordLine(int channel, const char *line) {
  auto fn = recordSink.load(std::memory_order_relaxed);
  if (fn) fn(recordCtx.load(std::memory_order_relaxed), channel, line);
}

void RecordFormatted(int channel, const T_DjiDataTimestamp *ts, int64_t wallUs,
                     const char *fmt, ...) {
  // 通用前缀 + 通道字段一次成型, 避免两次 fputs。
  char prefix[64];
  snprintf(prefix, sizeof(prefix), "%u,%u,%lld,", ts->millisecond,
           ts->microsecond, (long long)wallUs);
  char body[320];
  va_list ap;
  va_start(ap, fmt);
  vsnprintf(body, sizeof(body), fmt, ap);
  va_end(ap);
  char line[400];
  snprintf(line, sizeof(line), "%s%s\n", prefix, body);
  EmitRecordLine(channel, line);
}

template <class T, TelemetrySlot<T> *Slot>
T_DjiReturnCode OnTelemetryTopic(const uint8_t *data, uint16_t bytes,
                             const T_DjiDataTimestamp *timestamp) {
  std::lock_guard<std::mutex> lock(telemetryMutex);
  StoreTelemetrySlot(*Slot, data, bytes, timestamp);
  ObserveGroundPosition();
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

// 录制版回调: 先按原语义存槽, 再把同一样本格式化成 CSV 行落盘。
// 存槽失败(重复帧/字节不足)时不落盘, 保证文件与遥测槽一致。
template <class T, TelemetrySlot<T> *Slot, int Channel,
          void (*Fmt)(const T &, const T_DjiDataTimestamp *, int64_t)>
T_DjiReturnCode OnRecordedTopic(const uint8_t *data, uint16_t bytes,
                                const T_DjiDataTimestamp *timestamp) {
  const int64_t wallUs = RecordWallUs();
  bool stored = false;
  {
    std::lock_guard<std::mutex> lock(telemetryMutex);
    stored = StoreTelemetrySlot(*Slot, data, bytes, timestamp);
    ObserveGroundPosition();
  }
  if (stored && recordSink.load(std::memory_order_relaxed) && data &&
      timestamp && bytes >= sizeof(T)) {
    T v{};
    memcpy(&v, data, sizeof(T));
    Fmt(v, timestamp, wallUs);
  }
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

void FmtQuat(const T_DjiFcSubscriptionQuaternion &v,
             const T_DjiDataTimestamp *ts, int64_t wall) {
  RecordFormatted(kRecQuat, ts, wall, "%.6f,%.6f,%.6f,%.6f", v.q0, v.q1,
                  v.q2, v.q3);
}
void FmtGimbal(const T_DjiFcSubscriptionGimbalAngles &v,
               const T_DjiDataTimestamp *ts, int64_t wall) {
  RecordFormatted(kRecGimbal, ts, wall, "%.4f,%.4f,%.4f", v.x, v.y, v.z);
}
void FmtPos(const T_DjiFcSubscriptionPositionFused &v,
            const T_DjiDataTimestamp *ts, int64_t wall) {
  // 融合位置原始单位是弧度, 落盘统一转成度, 与 RTK 通道一致。
  RecordFormatted(kRecPos, ts, wall, "%.9f,%.9f,%.3f,%u",
                  v.longitude * 180.0 / M_PI, v.latitude * 180.0 / M_PI,
                  v.altitude, (unsigned)v.visibleSatelliteNumber);
}
void FmtRtkPos(const T_DjiFcSubscriptionRtkPosition &v,
               const T_DjiDataTimestamp *ts, int64_t wall) {
  RecordFormatted(kRecRtkPos, ts, wall, "%.9f,%.9f,%.3f", v.longitude,
                  v.latitude, v.hfsl);
}
void FmtRtkInfo(const T_DjiFcSubscriptionRtkPositionInfo &v,
                const T_DjiDataTimestamp *ts, int64_t wall) {
  // 原始解值照录(不去抖): 重建后处理需要真实观测, 去抖只用于 UI 指示。
  RecordFormatted(kRecRtkInfo, ts, wall, "%u", (unsigned)v);
}
void FmtGps(const T_DjiFcSubscriptionGpsDetails &v,
            const T_DjiDataTimestamp *ts, int64_t wall) {
  RecordFormatted(kRecGps, ts, wall, "%.2f,%.2f,%.0f,%.1f,%.1f,%.1f,%u,%u,%u",
                  v.hdop, v.pdop, v.fixState, v.vacc, v.hacc, v.sacc,
                  (unsigned)v.gpsSatelliteNumberUsed,
                  (unsigned)v.glonassSatelliteNumberUsed,
                  (unsigned)v.totalSatelliteNumberUsed);
}

// GPS_DETAILS 独立回调: 不进遥测槽(飞控不消费), 只落盘。
T_DjiReturnCode OnGpsDetailsTopic(const uint8_t *data, uint16_t bytes,
                                  const T_DjiDataTimestamp *timestamp) {
  if (!recordSink.load(std::memory_order_relaxed) || !data || !timestamp ||
      bytes < sizeof(T_DjiFcSubscriptionGpsDetails))
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
  T_DjiFcSubscriptionGpsDetails v{};
  memcpy(&v, data, sizeof(v));
  FmtGps(v, timestamp, RecordWallUs());
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

// HARD_SYNC 独立回调: 不进遥测槽(飞控决策不消费它), 只落盘。
// ts.time2p5ms*2.5ms + time1ns 即 400Hz 硬件同步脉冲时标, 供外接雷达对齐。
T_DjiReturnCode OnHardSyncTopic(const uint8_t *data, uint16_t bytes,
                                const T_DjiDataTimestamp *timestamp) {
  if (!recordSink.load(std::memory_order_relaxed) || !data || !timestamp ||
      bytes < sizeof(T_DjiFcSubscriptionHardSync))
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
  T_DjiFcSubscriptionHardSync v{};
  memcpy(&v, data, sizeof(v));
  const int64_t wallUs = RecordWallUs();
  RecordFormatted(kRecImu, timestamp, wallUs,
                  "%u,%u,%u,%u,%u,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,"
                  "%.6f,%.6f",
                  (unsigned)v.ts.time2p5ms, (unsigned)v.ts.time1ns,
                  (unsigned)v.ts.resetTime2p5ms, (unsigned)v.ts.index,
                  (unsigned)v.ts.flag, v.q.q0, v.q.q1, v.q.q2, v.q.q3, v.a.x,
                  v.a.y, v.a.z, v.w.x, v.w.y, v.w.z);
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

// ---- M400 IMU 替代通道 ----
// M400 固件不提供 HARD_SYNC(订阅返回 0xE0=UNSUPPORTED_COMMAND, 官方数据订阅
// 表 M400 列为不支持)。改用 ACCELERATION_RAW + ANGULAR_RATE_RAW(各最大50Hz,
// IMU 中心机体系 FRD, 单位 m/s^2 与 rad/s), 两话题同频同拍, 按 PSDK 时间戳
// 配对后合成一行 IMU。姿态四元数复用既有 QUATERNION 50Hz 订阅的最新样本
// (slotAttitude, 同为机体系 NED), 与两路 raw 同拍。
// 行格式(与 HARD_SYNC 行区分: 首字段 -1 表示无硬件同步时标):
//   pc_ms,pc_us,wall_us,-1,0,0,0,0,q0,q1,q2,q3,ax_g,ay_g,az_g,gx,gy,gz
// ax_g = 原始加速度 / 9.80665, 与 HARD_SYNC 行同单位, 下游 bag 换算逻辑复用。
namespace {
std::mutex imuRawMutex;
bool imuRawAccelValid = false, imuRawGyroValid = false;
uint32_t imuRawAccelMs = 0, imuRawAccelUs = 0;
uint32_t imuRawGyroMs = 0, imuRawGyroUs = 0;
T_DjiVector3f imuRawAccel{}, imuRawGyro{};
uint64_t imuRawAccelCount = 0, imuRawGyroCount = 0, imuRawPairedCount = 0;

// M400 回调时间戳是 PSDK 本地时间(各话题独立打戳, 非飞控同拍时钟),
// 两路同拍时间戳不会完全相等: 按半周期(10ms)容差配对, 取较晚样本时标。
// 超差视为不同拍, 保留缓存等下一样本覆盖。
void EmitImuRawIfPairedLocked() {
  if (!imuRawAccelValid || !imuRawGyroValid) return;
  const int64_t aUs = (int64_t)imuRawAccelMs * 1000 + imuRawAccelUs;
  const int64_t gUs = (int64_t)imuRawGyroMs * 1000 + imuRawGyroUs;
  const int64_t d = aUs - gUs;
  if (d > 10000 || d < -10000) return;
  if (!recordSink.load(std::memory_order_relaxed)) return;
  T_DjiDataTimestamp ts{};
  if (aUs >= gUs) {
    ts.millisecond = imuRawAccelMs;
    ts.microsecond = imuRawAccelUs;
  } else {
    ts.millisecond = imuRawGyroMs;
    ts.microsecond = imuRawGyroUs;
  }
  float q0 = 1.f, q1 = 0.f, q2 = 0.f, q3 = 0.f;
  {
    std::lock_guard<std::mutex> lock(telemetryMutex);
    if (slotAttitude.received != TelemetryClock::time_point{}) {
      q0 = slotAttitude.data.q0; q1 = slotAttitude.data.q1;
      q2 = slotAttitude.data.q2; q3 = slotAttitude.data.q3;
    }
  }
  const double g = 9.80665;
  RecordFormatted(kRecImu, &ts, RecordWallUs(),
                  "-1,0,0,0,0,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,%.6f,"
                  "%.6f",
                  q0, q1, q2, q3, imuRawAccel.x / g, imuRawAccel.y / g,
                  imuRawAccel.z / g, imuRawGyro.x, imuRawGyro.y, imuRawGyro.z);
  ++imuRawPairedCount;
  imuRawAccelValid = imuRawGyroValid = false;
}
}  // namespace

T_DjiReturnCode OnImuRawAccelTopic(const uint8_t *data, uint16_t bytes,
                                   const T_DjiDataTimestamp *timestamp) {
  if (!recordSink.load(std::memory_order_relaxed) || !data || !timestamp ||
      bytes < sizeof(T_DjiFcSubscriptionAccelerationRaw))
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
  T_DjiFcSubscriptionAccelerationRaw v{};
  memcpy(&v, data, sizeof(v));
  std::lock_guard<std::mutex> lock(imuRawMutex);
  imuRawAccel = v;
  imuRawAccelMs = timestamp->millisecond;
  imuRawAccelUs = timestamp->microsecond;
  imuRawAccelValid = true;
  ++imuRawAccelCount;
  EmitImuRawIfPairedLocked();
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

T_DjiReturnCode OnImuRawGyroTopic(const uint8_t *data, uint16_t bytes,
                                  const T_DjiDataTimestamp *timestamp) {
  if (!recordSink.load(std::memory_order_relaxed) || !data || !timestamp ||
      bytes < sizeof(T_DjiFcSubscriptionAngularRateRaw))
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
  T_DjiFcSubscriptionAngularRateRaw v{};
  memcpy(&v, data, sizeof(v));
  std::lock_guard<std::mutex> lock(imuRawMutex);
  imuRawGyro = v;
  imuRawGyroMs = timestamp->millisecond;
  imuRawGyroUs = timestamp->microsecond;
  imuRawGyroValid = true;
  ++imuRawGyroCount;
  EmitImuRawIfPairedLocked();
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

T_DjiReturnCode OnFlightStatusTopic(const uint8_t *data, uint16_t bytes,
                              const T_DjiDataTimestamp *timestamp) {
  std::lock_guard<std::mutex> lock(telemetryMutex);
  auto previous = slotFlightStatus.data;
  if (!StoreTelemetrySlot(slotFlightStatus, data, bytes, timestamp))
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
  if (previous == MAICRO_FLIGHT_STATUS_IN_AIR &&
      (slotFlightStatus.data == MAICRO_FLIGHT_STATUS_ON_GROUND ||
       slotFlightStatus.data == MAICRO_FLIGHT_STATUS_STOPED)) {
    ++landingCount;
  }
  ObserveGroundPosition();
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

T_DjiReturnCode OnDisplayModeTopic(const uint8_t *data, uint16_t bytes,
                                 const T_DjiDataTimestamp *timestamp) {
  bool changed = false;
  int previous = -1, current = -1, status = -1;
  {
    std::lock_guard<std::mutex> lock(telemetryMutex);
    if (slotDisplayMode.received != TelemetryClock::time_point{})
      previous = slotDisplayMode.data;
    if (StoreTelemetrySlot(slotDisplayMode, data, bytes, timestamp)) {
      current = slotDisplayMode.data;
      changed = previous != current;
      if (slotFlightStatus.Fresh(TelemetryClock::now())) status = slotFlightStatus.data;
    }
  }
  // Logging stays outside the snapshot lock and only runs on mode changes.
  if (changed) {
    MAICRO_INFO("VOICE_MODE_DIAG_V1 transition previous=%d display_mode=%d flight_status=%d",
                previous, current, status);
  }
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

void LogJoystickExecution(float x,float y,float z,float yaw,T_DjiReturnCode rc) {
  static std::mutex diagnosticMutex;
  static TelemetryClock::time_point last{};
  static uint64_t sequence=0;
  std::lock_guard<std::mutex> serial(diagnosticMutex);++sequence;
  const auto now=TelemetryClock::now();
  if(!rc && last!=TelemetryClock::time_point{} && now-last<std::chrono::seconds(1))return;
  last=now;
  T_DjiFcSubscriptionControlDevice control{};T_DjiFcSubscriptionRCWithFlagData sticks{};
  T_DjiFcSubscriptionVelocity velocity{};T_DjiFcSubscriptionAvoidData avoid{};
  int mode=-1;uint32_t controlAge,rcAge,velocityAge,avoidAge;
  {std::lock_guard<std::mutex> lock(telemetryMutex);
    control=slotDiagControl.data;sticks=slotDiagRc.data;velocity=slotDiagVelocity.data;avoid=slotDiagAvoid.data;
    controlAge=slotDiagControl.AgeMs(now);rcAge=slotDiagRc.AgeMs(now);
    velocityAge=slotDiagVelocity.AgeMs(now);avoidAge=slotDiagAvoid.AgeMs(now);
    if(slotDisplayMode.Fresh(now))mode=slotDisplayMode.data;
  }
  MAICRO_INFO("SDK_JOYSTICK_DIAG_V1 seq=%llu sent_xyz=%.3f,%.3f,%.3f yaw_rate=%.3f sdk_rc=0x%llX owner_event=%d mode=%d",
    (unsigned long long)sequence,(double)x,(double)y,(double)z,(double)yaw,(unsigned long long)rc,observedControlOwner.load(),mode);
  MAICRO_INFO("SDK_JOYSTICK_DIAG_V1 topic_owner_raw=%u reason=%u age=%u rc_sticks=%.3f,%.3f,%.3f,%.3f rc_age=%u velocity_raw=%.3f,%.3f,%.3f health=%u velocity_age=%u",
    control.controlAuthority,control.controlAuthorityChangeReason,controlAge,(double)sticks.pitch,(double)sticks.roll,(double)sticks.yaw,(double)sticks.throttle,rcAge,
    (double)velocity.data.x,(double)velocity.data.y,(double)velocity.data.z,velocity.health,velocityAge);
  MAICRO_INFO("SDK_JOYSTICK_DIAG_V1 obstacle_m_frblud=%.2f,%.2f,%.2f,%.2f,%.2f,%.2f health_frblud=%u,%u,%u,%u,%u,%u age=%u (sensor distances are not an FC restriction-reason code)",
    (double)avoid.front,(double)avoid.right,(double)avoid.back,(double)avoid.left,(double)avoid.up,(double)avoid.down,
    avoid.frontHealth,avoid.rightHealth,avoid.backHealth,avoid.leftHealth,avoid.upHealth,avoid.downHealth,avoidAge);
}
} // namespace

std::atomic<uint8_t> VehicleDjiPsdk::s_flyToMissionState(0);
std::atomic<float32_t> VehicleDjiPsdk::s_flyToRemainDistance(0);
// 0xFF = 从未收到上报(哨兵), 语义同 kNetRtkUnknown;
// 这里用字面量而非引用该常量, 避免静态常量被 ODR-use 而缺类外定义导致链接失败。
std::atomic<uint8_t> VehicleDjiPsdk::s_netRtkState(0xFF);

void VehicleDjiPsdk::NetworkRtkStateCallback(
    E_DjiNetworkRtkOnboardState state) {
  // 回调运行在 SDK 收发线程, 只写原子量, 不做任何阻塞操作
  s_netRtkState.store((uint8_t)state);
  MAICRO_INFO("network rtk onboard state -> %d (2=transfer)", (int)state);
}

template <typename T>
static int64_t GetTopicValue(E_DjiFcSubscriptionTopic topic, T &value) {
  T_DjiDataTimestamp timestamp = {0};
  T_DjiReturnCode returnCode = DjiFcSubscription_GetLatestValueOfTopic(
      topic, (uint8_t *)&value, sizeof(T), &timestamp);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_DEBUG("get value of topic %d error, 0x%08llX", (int)topic,
                 returnCode);
    return -1;
  }
  return 0;
}

VehicleDjiPsdk::VehicleDjiPsdk() {}

VehicleDjiPsdk::~VehicleDjiPsdk() { DeInitVehicleObject(); }

int64_t VehicleDjiPsdk::InitVehicleObject(const ConfM3Gimbal *conf) {
  mainCameraMountPos_ = (E_MaicroMountPosition)conf->gimbalMountPos;

  if (InitVehiclePsdk(conf)) {
    MAICRO_ERROR("Init vehicle psdk failed...");
    return -1;
  }
  MAICRO_INFO("Init vehicle psdk success...");

  // 云台探测必须在 DjiCore 初始化之后: 之前调用 DjiCameraManager_Init 必然返回
  // 未初始化错误(0xEE), 会把确实挂着相机的机型(如 M4E)误判成"无相机"并永久关掉云台。
  //
  // gimbal_mount_pos=0 -> 自动探测(推荐): 换机身/换插口都无需改配置。
  // 手动指定 1~5 -> 尊重配置, 但仍探测一次确认相机在位, 避免向空口发指令。
  if (mainCameraMountPos_ == MAICRO_MOUNT_POSITION_UNKNOWN) {
    MAICRO_INFO("gimbal_mount_pos=0, auto-detecting camera gimbal port...");
    mainCameraMountPos_ = DetectGimbalMountPos();
    gimbalAvailable_ = (mainCameraMountPos_ != MAICRO_MOUNT_POSITION_UNKNOWN);
  } else {
    MAICRO_INFO("gimbal_mount_pos=%d (manually configured), verifying camera "
                "presence...",
                (int)mainCameraMountPos_);
    E_MaicroMountPosition detected = DetectGimbalMountPos();
    if (detected == mainCameraMountPos_) {
      gimbalAvailable_ = true;
    } else if (detected != MAICRO_MOUNT_POSITION_UNKNOWN) {
      MAICRO_WARN("gimbal_mount_pos configured as %d but camera detected on "
                  "enum %d; using detected value",
                  (int)mainCameraMountPos_, (int)detected);
      mainCameraMountPos_ = detected;
      gimbalAvailable_ = true;
    } else if (gimbalProbeInconclusive_) {
      // 探测本身失败(相机管理模块初始化失败), 结果不可信: 手动配置的挂载口照常启用,
      // 否则 M4E 这类确实有相机的机型会因探测失败而永久失去云台控制。
      MAICRO_WARN("gimbal probe inconclusive, trusting configured mount pos %d",
                  (int)mainCameraMountPos_);
      gimbalAvailable_ = true;
    } else {
      MAICRO_WARN("gimbal_mount_pos configured as %d but no camera gimbal "
                  "detected on any port; gimbal control disabled",
                  (int)mainCameraMountPos_);
      gimbalAvailable_ = false;
    }
  }
  MAICRO_INFO("gimbal mount pos = %d, gimbal available = %s",
              (int)mainCameraMountPos_, gimbalAvailable_ ? "yes" : "no");

  if (InitVehicleModule()) {
    MAICRO_ERROR("Init vehicle module failed...");
    return -2;
  }

  if (fcSubscriptionReady_ && InitVehicleSubscription()) {
    MAICRO_ERROR("Init vehicle subscription failed, flight control disabled");
    flightCtrlReady_ = false;
  }

  if (!flightCtrlReady_) {
    MAICRO_ERROR("flight control NOT ready, takeoff/landing/fly-to/go-home "
                 "unavailable, gimbal control still works");
  }
  return 0;
}

int64_t VehicleDjiPsdk::StartApplication(void) {
  T_DjiReturnCode returnCode = DjiCore_ApplicationStart();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("start sdk application error, 0x%08llX", returnCode);
    return -1;
  }
  MAICRO_INFO("start sdk application success");
  // 图传初始化已按 11/24 成功版本移回 InitVehicleModule(), 此处不再重复调用。
  return 0;
}

void VehicleDjiPsdk::DeInitVehicleObject(void) {
  { std::lock_guard<std::mutex> lock(trackCameraMutex_);
    if (trackCameraReady_) { DjiCameraManager_DeInit(); trackCameraReady_=false; }
  }

  if (flightCtrlReady_) {
    CancelEmergencyBrake();
    DjiFlightController_AntiRegisterOpenMisInfoCallBack();
    DjiFlightController_DeInit();
    flightCtrlReady_ = false;
  }
  if (fcSubscriptionReady_) {
    DjiFcSubscription_DeInit();
    fcSubscriptionReady_ = false;
  }
  if (gimbalReady_) {
    DjiGimbalManager_Deinit();
    gimbalReady_ = false;
  }
}

/*******************************************************
 * 云台控制
 * 前置条件: gimbalAvailable_ 为真(自动探测到相机, 或配置手动指定且在位)。
 * 机身没挂相机时直接返回失败并只警告一次, 避免每次按键都刷
 * 0x000000E1(模块不存在)错误日志, 也避免调用方误以为操作已生效。
 *******************************************************/
bool VehicleDjiPsdk::EnsureGimbalAvailable(const char *op) {
  if (gimbalAvailable_)
    return true;
  if (!gimbalNoCameraWarned_) {
    gimbalNoCameraWarned_ = true;
    MAICRO_WARN("no DJI camera gimbal present (probe found none); gimbal "
                "control disabled, first caller was %s. Flight control "
                "(takeoff/landing/move/go-home/track) is unaffected.",
                op ? op : "unknown");
  } else {
    MAICRO_DEBUG("gimbal %s skipped: no camera gimbal present",
                 op ? op : "unknown");
  }
  return false;
}

int64_t VehicleDjiPsdk::ResetGimbal(E_MaicroMountPosition pos) {
  if (!EnsureGimbalAvailable("recenter"))
    return -1;
  return DjiGimbalManager_Reset(MountPositionConvert(pos),
                                DJI_GIMBAL_RESET_MODE_PITCH_AND_YAW);
}

int64_t VehicleDjiPsdk::RotateGimbal(E_MaicroMountPosition pos, float32_t pitch,
                                     float32_t roll, float32_t yaw,
                                     float64_t time, bool isRelative) {
  if (!EnsureGimbalAvailable("rotate"))
    return -1;
  T_DjiGimbalManagerRotation dji_rotation;
  memset(&dji_rotation, 0, sizeof(dji_rotation));
  dji_rotation.pitch = pitch;
  dji_rotation.roll = roll;
  dji_rotation.yaw = yaw;
  dji_rotation.time = time;
  dji_rotation.rotationMode = isRelative
                                  ? DJI_GIMBAL_ROTATION_MODE_RELATIVE_ANGLE
                                  : DJI_GIMBAL_ROTATION_MODE_ABSOLUTE_ANGLE;
  return DjiGimbalManager_Rotate(MountPositionConvert(pos), dji_rotation);
}

int64_t VehicleDjiPsdk::SetGimbalMode(E_MaicroMountPosition pos,
                                      E_MaicroGimbalMode gimbalMode) {
  if (!EnsureGimbalAvailable("set mode"))
    return -1;
  T_DjiReturnCode returnCode = DjiGimbalManager_SetMode(
      MountPositionConvert(pos), (E_DjiGimbalMode)gimbalMode);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("set gimbal mode failed, 0x%08llX", returnCode);
  }
  return returnCode;
}

/******************************************************
 * 飞行控制
 *******************************************************/
int64_t VehicleDjiPsdk::StartFlightControl(void) {
  CancelEmergencyBrake();
  uint64_t before;
  {std::lock_guard<std::mutex> lock(authorityObservationMutex);before=authorityObservationSequence.load();}
  T_DjiReturnCode returnCode =
      DjiFlightController_ObtainJoystickCtrlAuthority();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Obtain joystick authority failed, error code: 0x%08llX",
                 returnCode);
    return -1;
  }
  // Do not retain a stale RC owner after an obtain ACK without its event.
  // Missing observation is UNKNOWN, never a successful manual handover.
  {std::lock_guard<std::mutex> lock(authorityObservationMutex);
    if(authorityObservationSequence.load()==before) observedControlOwner.store(-1);
  }
  MAICRO_INFO("Obtain joystick authority success");
  return 0;
}

int64_t VehicleDjiPsdk::StopFlightControl(void) {
  CancelEmergencyBrake();
  T_DjiReturnCode returnCode =
      DjiFlightController_ReleaseJoystickCtrlAuthority();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Release joystick authority failed, error code: 0x%08llX",
                 returnCode);
    return -1;
  }
  MAICRO_INFO("Release joystick authority success");
  return 0;
}

FlightControlOwner VehicleDjiPsdk::ControlOwnerSnapshot() const {
  switch (observedControlOwner.load()) {
    case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC: return FlightControlOwner::RC;
    case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_MSDK: return FlightControlOwner::MSDK;
    case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_INTERNAL: return FlightControlOwner::INTERNAL;
    case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK: return FlightControlOwner::PSDK;
    default: return FlightControlOwner::UNKNOWN;
  }
}

int64_t VehicleDjiPsdk::FlightControlTakeoff(void) {
  CancelEmergencyBrake();
  T_DjiReturnCode returnCode = DjiFlightController_StartTakeoff();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Request to take off failed, error code: 0x%08llX",
                 returnCode);
    return -1;
  }
  return 0;
}

int64_t VehicleDjiPsdk::FlightControlLanding(void) {
  CancelEmergencyBrake();
  T_DjiReturnCode returnCode = DjiFlightController_StartLanding();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Start landing failed, error code: 0x%08llX", returnCode);
    return -1;
  }
  return 0;
}

int64_t VehicleDjiPsdk::FlightControlConfirmLanding(void) {
  T_DjiReturnCode returnCode = DjiFlightController_StartConfirmLanding();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Start confirm landing failed, error code: 0x%08llX",
                 returnCode);
    return -1;
  }
  return 0;
}

int64_t VehicleDjiPsdk::EmergencyBrake(void) {
  // Pre-latch BEFORE the SDK call: on ACK timeout or transient link error the
  // flight controller may still have latched Emergency Brake (locking out all
  // horizontal pitch/roll even on physical RC sticks while vertical throttle
  // remains active). Keeping emergencyBrakeLatched_ true guarantees subsequent
  // recovery / handover paths always send CancelEmergencyBrakeAction().
  emergencyBrakeLatched_.store(true);
  const auto rc = DjiFlightController_ExecuteEmergencyBrakeAction();
  if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_WARN("Execute emergency brake returned 0x%08llX (kept latched for safe unlatch)",
                (unsigned long long)rc);
  }
  return static_cast<int64_t>(rc);
}

int64_t VehicleDjiPsdk::CancelEmergencyBrake(bool force) {
  if (!force && !emergencyBrakeLatched_.load()) return 0;
  T_DjiReturnCode rc = DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
  for (int attempt = 0; attempt < 5; ++attempt) {
    rc = DjiFlightController_CancelEmergencyBrakeAction();
    if (rc == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      emergencyBrakeLatched_.store(false);
      MAICRO_INFO("emergency brake cancelled (attempt=%d, force=%d), horizontal control restored",
                  attempt + 1, force ? 1 : 0);
      return 0;
    }
    MAICRO_WARN("Cancel emergency brake attempt %d/5 failed, error code: 0x%08llX",
                attempt + 1, (unsigned long long)rc);
    if (attempt < 4) {
      std::this_thread::sleep_for(std::chrono::milliseconds(100));
    }
  }
  MAICRO_ERROR("Cancel emergency brake exhausted retries, error code: 0x%08llX",
               (unsigned long long)rc);
  return static_cast<int64_t>(rc);
}

int64_t VehicleDjiPsdk::FlightControlGoHome(void) {
  CancelEmergencyBrake();
  T_DjiReturnCode returnCode = DjiFlightController_StartGoHome();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Start go home failed, error code: 0x%08llX", returnCode);
    return -1;
  }
  return 0;
}

int64_t VehicleDjiPsdk::FlyToPosition(const S_MaicroPosition &target,
                                      float32_t minEnrouteHeight,
                                      uint8_t speed) {
  CancelEmergencyBrake();
  T_DjiFlightControllerStartMissionReq req;
  T_DjiFlightControllerStartMissionRsp rsp;
  memset(&req, 0, sizeof(req));
  memset(&rsp, 0, sizeof(rsp));

  req.version = 1;
  req.operation = 0; // 新任务
  req.mea = minEnrouteHeight;
  req.fly_vel = speed;
  req.goal_num = 1;
  // PSDK 要求弧度
  req.cmd_mode_point_info[0].lat = DEG2RAD(target.latitude);
  req.cmd_mode_point_info[0].lon = DEG2RAD(target.longitude);
  req.cmd_mode_point_info[0].alt = target.altitude;

  MAICRO_INFO("fly to position: lat %.8f, lon %.8f, alt %.2f (ellipsoid), "
              "mea %.1f, speed %u",
              target.latitude, target.longitude, target.altitude,
              minEnrouteHeight, speed);

  T_DjiReturnCode returnCode =
      DjiFlightController_SetModeStartMission(req, &rsp);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("start fly to mission failed, error code: 0x%08llX",
                 returnCode);
    return -1;
  }
  if (rsp.ret_code != 0) {
    MAICRO_ERROR("start fly to mission rejected, ret: %u, error code: %u",
                 rsp.ret_code, rsp.error_code);
    return -2;
  }
  MAICRO_INFO("start fly to mission success, code name: %u", rsp.code_name);
  return 0;
}

int64_t VehicleDjiPsdk::SetVelocityControlBody(void) {
  // 参照 fangxian-M4 VehicleDjiPsdk::SetFlightCtrlMode(VELOCITY_BODY):
  // 水平/垂直速度控制 + 角速率 + 机体坐标系 + 稳定模式
  T_DjiFlightControllerJoystickMode joystickMode = {
      DJI_FLIGHT_CONTROLLER_HORIZONTAL_VELOCITY_CONTROL_MODE,
      DJI_FLIGHT_CONTROLLER_VERTICAL_VELOCITY_CONTROL_MODE,
      DJI_FLIGHT_CONTROLLER_YAW_ANGLE_RATE_CONTROL_MODE,
      DJI_FLIGHT_CONTROLLER_HORIZONTAL_BODY_COORDINATE,
      DJI_FLIGHT_CONTROLLER_STABLE_CONTROL_MODE_ENABLE,
  };
  DjiFlightController_SetJoystickMode(joystickMode);
  MAICRO_INFO("set joystick velocity control mode, body coordinate");
  return 0;
}

int64_t VehicleDjiPsdk::SetVelocityControlGround(void) {
  // 地面坐标系 NEU: x 北为正, y 东为正. RTK返航按北向/东向误差闭环飞回
  T_DjiFlightControllerJoystickMode joystickMode = {
      DJI_FLIGHT_CONTROLLER_HORIZONTAL_VELOCITY_CONTROL_MODE,
      DJI_FLIGHT_CONTROLLER_VERTICAL_VELOCITY_CONTROL_MODE,
      DJI_FLIGHT_CONTROLLER_YAW_ANGLE_RATE_CONTROL_MODE,
      DJI_FLIGHT_CONTROLLER_HORIZONTAL_GROUND_COORDINATE,
      DJI_FLIGHT_CONTROLLER_STABLE_CONTROL_MODE_ENABLE,
  };
  DjiFlightController_SetJoystickMode(joystickMode);
  MAICRO_INFO("set joystick velocity control mode, ground coordinate");
  return 0;
}

int64_t VehicleDjiPsdk::FeedVelocity(const VelocityVector &v,
                                    const VelocityLimits &limits) {
  float32_t x = v.x, y = v.y, z = v.z, yaw = v.yaw;

  if (limits.requireFinite) {
    // 脚本飞行包络: 遥测异常可能算出 NaN/Inf, 整条拒绝下发。
    if (!std::isfinite(x) || !std::isfinite(y) || !std::isfinite(z) ||
        !std::isfinite(yaw))
      return -1;
  }

  if (limits.vectorHorizontal) {
    // 合速度限幅: 超限时等比缩放 x/y, 保持航向不变。
    const double horizontal = std::hypot(x, y);
    if (horizontal > limits.horizontalMax) {
      const double scale = limits.horizontalMax / horizontal;
      x *= scale;
      y *= scale;
    }
    z = std::max(-limits.verticalMax, std::min(limits.verticalMax, z));
    yaw = std::max(-limits.yawRateMax, std::min(limits.yawRateMax, yaw));
  } else {
    // 逐轴独立限幅。**保持既有三元表达式写法**: fabs(x)<h 为假时取
    // (x>0 ? h : -h), 对 NaN 会落到 -h。这与"先判 isfinite 再钳位"
    // 不是等价变换, 既有平移/返航/航迹依赖此行为, 不在此擅自更改。
    const float32_t h = limits.horizontalMax;
    const float32_t zMax = limits.verticalMax;
    const float32_t yMax = limits.yawRateMax;
    x = fabs(x) < h ? x : (x > 0 ? h : -h);
    y = fabs(y) < h ? y : (y > 0 ? h : -h);
    z = fabs(z) < zMax ? z : (z > 0 ? zMax : -zMax);
    yaw = fabs(yaw) < yMax ? yaw : (yaw > 0 ? yMax : -yMax);
  }

  T_DjiFlightControllerJoystickCommand command = {x, y, z, yaw};
  // 急停闩锁解除前的任何非零动作都会被飞控拒绝(水平通道被锁)。在真正下发
  // 运动指令前先解锁, 避免"接手后只能升降"。
  if (emergencyBrakeLatched_.load() &&
      (x != 0.0f || y != 0.0f || z != 0.0f || yaw != 0.0f)) {
    if (CancelEmergencyBrake() != 0) return -1;
  }
  const T_DjiReturnCode rc = DjiFlightController_ExecuteJoystickAction(command);
  LogJoystickExecution(x,y,z,yaw,rc);
  if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_DEBUG("execute joy stick action failed, error code: 0x%08X", rc);
    return -1;
  }
  return 0;
}



/*******************************************************
 * 状态查询
 *******************************************************/
int64_t VehicleDjiPsdk::QueryDroneStatus(E_MaicroFlightStatus &status) {
  T_DjiFcSubscriptionFlightStatus flightStatus = 0;
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_STATUS_FLIGHT, flightStatus)) {
    return -1;
  }
  status = (E_MaicroFlightStatus)flightStatus;
  return 0;
}

int64_t VehicleDjiPsdk::QueryDroneDisplayMode(uint8_t &mode) {
  T_DjiFcSubscriptionDisplaymode displayMode = 0;
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_STATUS_DISPLAYMODE,
                    displayMode)) {
    return -1;
  }
  mode = displayMode;
  return 0;
}

int64_t VehicleDjiPsdk::QueryDronePosition(S_MaicroPosition &position) {
  T_DjiFcSubscriptionPositionFused positionFused;
  memset(&positionFused, 0, sizeof(positionFused));
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_POSITION_FUSED, positionFused)) {
    return -1;
  }
  position.latitude = RAD2DEG(positionFused.latitude);
  position.longitude = RAD2DEG(positionFused.longitude);
  position.altitude = positionFused.altitude;
  position.satelliteNum = positionFused.visibleSatelliteNumber;
  return 0;
}

int64_t VehicleDjiPsdk::QueryDroneRelativeHeight(float32_t &height) {
  T_DjiFcSubscriptionAltitudeFused altitudeFused = 0;
  T_DjiFcSubscriptionAltitudeOfHomePoint homePointAltitude = 0;
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_ALTITUDE_OF_HOMEPOINT,
                    homePointAltitude) ||
      GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_ALTITUDE_FUSED, altitudeFused)) {
    return -1;
  }
  height = altitudeFused - homePointAltitude;
  return 0;
}

int64_t VehicleDjiPsdk::QueryDroneHeightFusion(float32_t &height) {
  T_DjiFcSubscriptionHeightFusion heightFusion = 0;
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_HEIGHT_FUSION, heightFusion)) {
    return -1;
  }
  height = heightFusion;
  return 0;
}

int64_t VehicleDjiPsdk::QueryGimbalAngles(S_MaicroGimbalAngles &angles) {
  T_DjiFcSubscriptionGimbalAngles gimbalAngles;
  memset(&gimbalAngles, 0, sizeof(gimbalAngles));
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES, gimbalAngles)) {
    return -1;
  }
  angles.pitch = gimbalAngles.x;
  angles.roll = gimbalAngles.y;
  angles.yaw = gimbalAngles.z;
  return 0;
}
int64_t VehicleDjiPsdk::QueryTrackGimbalAngles(S_MaicroGimbalAngles &angles) {
  std::lock_guard<std::mutex> lock(telemetryMutex);
  if (!slotTrackGimbalAngles.Fresh(TelemetryClock::now())) return -1;
  const auto value=slotTrackGimbalAngles.data;
  angles.pitch=value.x; angles.roll=value.y; angles.yaw=value.z;
  return 0;
}

uint64_t VehicleDjiPsdk::TrackGimbalSampleSequence() const {
  std::lock_guard<std::mutex> lock(telemetryMutex);
  if (slotTrackGimbalAngles.received==TelemetryClock::time_point{}) return 0;
  return std::chrono::duration_cast<std::chrono::microseconds>(
      slotTrackGimbalAngles.received.time_since_epoch()).count();
}

int64_t VehicleDjiPsdk::QueryDroneYaw(float32_t &yawDeg) {
  // 四元数转欧拉角取 z 分量, 公式同 PSDK 官方 sample
  T_DjiFcSubscriptionQuaternion quat;
  memset(&quat, 0, sizeof(quat));
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_QUATERNION, quat)) {
    return -1;
  }
  double q2sqr = (double)quat.q2 * quat.q2;
  double t0 =
      -2.0 * ((double)quat.q2 * quat.q2 + (double)quat.q3 * quat.q3) + 1.0;
  double t1 = 2.0 * ((double)quat.q1 * quat.q2 + (double)quat.q0 * quat.q3);
  double yawRad = atan2(t1, t0);
  yawDeg = (float32_t)(RAD2DEG(yawRad));
  if (yawDeg < 0)
    yawDeg += 360.0f;
  return 0;
}

bool VehicleDjiPsdk::ReadTelemetry(VehicleTelemetry &out) {
  std::lock_guard<std::mutex> lock(telemetryMutex);
  const auto now = TelemetryClock::now();
  const bool complete=slotFlightStatus.Fresh(now) && slotDisplayMode.Fresh(now) &&
      slotPosition.Fresh(now) && slotAltitude.Fresh(now) && slotAttitude.Fresh(now);
  out.flightStatusFresh=slotFlightStatus.Fresh(now);
  out.displayModeFresh=slotDisplayMode.Fresh(now);
  out.positionAgeMs=slotPosition.AgeMs(now);
  out.attitudeAgeMs=slotAttitude.AgeMs(now);
  out.rtkAgeMs=slotRtkSolution.AgeMs(now);
  // Individual ages are diagnostic, never permission to fly a stale frame.

  out.attitudeValid = false;
  const auto q = slotAttitude.data;
  const double norm = q.q0 * q.q0 + q.q1 * q.q1 + q.q2 * q.q2 + q.q3 * q.q3;
  if (!std::isfinite(norm) || norm < 0.8 || norm > 1.2)
    return false;
  const double x = 1.0 - 2.0 * (q.q2 * q.q2 + q.q3 * q.q3);
  const double y = 2.0 * (q.q1 * q.q2 + q.q0 * q.q3);
  out.yawDeg = static_cast<float32_t>(RAD2DEG(atan2(y, x)));
  const double sinPitch = 2.0 * (q.q0 * q.q2 - q.q3 * q.q1) / norm;
  out.pitchDeg = static_cast<float32_t>(RAD2DEG(asin(std::max(-1.0, std::min(1.0, sinPitch)))));
  const double rollY = 2.0 * (q.q0 * q.q1 + q.q2 * q.q3);
  const double rollX = norm - 2.0 * (q.q1 * q.q1 + q.q2 * q.q2);
  out.rollDeg = static_cast<float32_t>(RAD2DEG(atan2(rollY, rollX)));
  out.attitudeValid = slotAttitude.Fresh(now);
  out.status = static_cast<E_MaicroFlightStatus>(slotFlightStatus.data);
  out.displayMode = slotDisplayMode.data;
  const auto pos = slotPosition.data;
  out.position = {RAD2DEG(pos.longitude), RAD2DEG(pos.latitude), pos.altitude,
                  pos.visibleSatelliteNumber};
  out.altitude = slotAltitude.data;
  out.seaLevelAltitudeAgeMs = slotAltitude.AgeMs(now);
  out.seaLevelAltitudeFresh = slotAltitude.Fresh(now) && std::isfinite(out.altitude);
  out.gimbalAgeMs=slotTrackGimbalAngles.AgeMs(now);
  out.gimbalPitch=slotTrackGimbalAngles.data.x;out.gimbalRoll=slotTrackGimbalAngles.data.y;out.gimbalYaw=slotTrackGimbalAngles.data.z;
  out.gimbalValid=slotTrackGimbalAngles.Fresh(now)&&std::isfinite(out.gimbalPitch)&&std::isfinite(out.gimbalRoll)&&std::isfinite(out.gimbalYaw);
  out.landingCount = landingCount;
  out.rtkSolutionFresh = slotRtkSolution.Fresh(now);
  out.rtkSolution = SanitizeRtkSolution(slotRtkSolution.data, now);
  out.rtkPositionAgeMs = slotFleetRtkPosition.AgeMs(now);
  const auto raw = slotFleetRtkPosition.data;
  // 浮点解(34)也提供可用RTK修正位置(分米级); 固定解(50)厘米级。编队闸门据此放行浮点。
  out.rtkPositionFresh = out.rtkSolutionFresh &&
      slotFleetRtkPosition.Fresh(now) &&
      std::isfinite(raw.latitude) && std::abs(raw.latitude) <= 90 &&
      std::isfinite(raw.longitude) && std::abs(raw.longitude) <= 180 &&
      (std::abs(raw.latitude) > 1e-6 || std::abs(raw.longitude) > 1e-6) &&
      std::isfinite(raw.hfsl);
  if (out.rtkPositionFresh)
    out.rtkPosition = {raw.longitude, raw.latitude, raw.hfsl, 0};
  const char *simNav=std::getenv("M3_RTK_SIM_NAV");
  out.rtkSimulatorNavigation=simNav && std::string(simNav)=="1";
  if(out.rtkSimulatorNavigation) {
    out.rtkPosition=out.position;out.rtkPosition.altitude=out.altitude;
    out.rtkPositionAgeMs=std::max(out.positionAgeMs,out.seaLevelAltitudeAgeMs);
    out.rtkPositionFresh=slotPosition.Fresh(now) && out.seaLevelAltitudeFresh && out.rtkSolutionFresh &&
      std::isfinite(out.position.latitude) && std::isfinite(out.position.longitude) &&
      (std::abs(out.position.latitude)>1e-6 || std::abs(out.position.longitude)>1e-6);
  }
  const auto velocity=slotDiagVelocity.data;
  out.velocityFresh=slotDiagVelocity.Fresh(now) && velocity.health &&
    std::isfinite(velocity.data.x) && std::isfinite(velocity.data.y) && std::isfinite(velocity.data.z);
  out.groundSpeed=out.velocityFresh ? std::hypot(velocity.data.x,velocity.data.y) : 0;
  out.verticalSpeed=out.velocityFresh ? -velocity.data.z : 0; // SDK NED -> up-positive.
  return complete;
}

bool VehicleDjiPsdk::ReadGroundTakeoffPoint(GroundTakeoffPoint &out) {
  std::lock_guard<std::mutex> lock(telemetryMutex);
  out=groundTracker.Read(landingCount);
  return out.valid;
}

uint32_t VehicleDjiPsdk::ControlLossCount() const {
  return controlLossCount.load();
}
uint32_t VehicleDjiPsdk::ExternalControlLossCount() const {
  return externalControlLossCount.load();
}

int64_t VehicleDjiPsdk::QueryRtkSolution(uint8_t &solution) {
  T_DjiFcSubscriptionRtkPositionInfo info = 0;
  if (GetTopicValue(DJI_FC_SUBSCRIPTION_TOPIC_RTK_POSITION_INFO, info)) {
    return -1;
  }
  std::lock_guard<std::mutex> lock(telemetryMutex);
  solution = SanitizeRtkSolution(info, TelemetryClock::now());
  return 0;
}

/*******************************************************
 * 初始化设置
 *******************************************************/
int64_t VehicleDjiPsdk::InitVehiclePsdk(const ConfM3Gimbal *conf) {
  T_DjiReturnCode returnCode = DjiUser_PrepareSystemEnvironment();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    return -1;
  }

  T_DjiUserInfo userInfo;
  DjiUser_FillInUserInfo(&userInfo, conf);
  returnCode = DjiCore_Init(&userInfo);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("psdk core init error, 0x%08llX", returnCode);
    return -2;
  }

  DjiCore_SetAlias(conf->productAlias.c_str());
  // 控件配置变更后必须递增固件版本, 否则 Pilot 2 按版本号命中缓存不重新下载
  // v4: 新增喊话器 speaker 配置(语音指令 TTS 通道)
  // v5: 语音模块移出项目, 移除 speaker 配置
  T_DjiFirmwareVersion firmwareVersion = {5, 0, 0, 1};
  DjiCore_SetFirmwareVersion(firmwareVersion);
  DjiCore_SetSerialNumber(conf->serialNumber.c_str());

  T_DjiAircraftInfoBaseInfo baseInfo;
  memset(&baseInfo, 0, sizeof(baseInfo));
  returnCode = DjiAircraftInfo_GetBaseInfo(&baseInfo);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("get aircraft base info error, 0x%08llX", returnCode);
  } else {
    aircraftType_ = baseInfo.aircraftType;
    MAICRO_INFO("aircraft type: %d, mount position: %d", aircraftType_,
                (int)baseInfo.mountPosition);
  }
  MAICRO_INFO("psdk core init ok, alias: %s", conf->productAlias.c_str());
  return 0;
}

int64_t VehicleDjiPsdk::InitVehicleModule(void) {
  T_DjiReturnCode returnCode;

  // 高速通道带宽分配(官方 dji_high_speed_data_channel.h:42-44):
  // dataStream / videoStream / downloadStream 三路, 各 0~100, 总和必须 100。
  // MOP 走 dataStream。给 data 25% 留足余量(控制指令+可靠回包+高频框),
  // video 55% 保图传, download 20%。
  // **此项可独立回退**: 之前无此调用(走 SDK 默认)时拉流已验证可用,
  // 若设置后图传掉帧或 Liveview Init 不返回, 直接去掉本块即可。
  {
    T_DjiDataChannelBandwidthProportionOfHighspeedChannel bw = {25, 55, 20};
    T_DjiReturnCode bwRc = DjiHighSpeedDataChannel_SetBandwidthProportion(bw);
    if (bwRc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_WARN("highspeed bandwidth {25,55,20} set failed: 0x%08llX", bwRc);
    } else {
      MAICRO_INFO("highspeed bandwidth {25,55,20} ok (data/video/download)");
    }
  }

  // 图传(Liveview)初始化 —— **完全照 fangxian-M4 的做法**:
  //   fangxian module/vehicle/VehicleDjiPsdk.cc:1795 InitVehicleModule()
  //     第一件事就是 **主线程同步直调** DjiLiveview_Init(), 无独立线程、
  //     无超时、也**不在这里预设高速通道带宽**。
  //   随后 GimbalManager_Init -> FcSubscription_Init -> ...
  //   DjiCore_ApplicationStart() 在 InitVehicleModule 之后(:114)。
  // 我们之前放进 detach 线程 + 20s 超时: Init 内部 1 秒就打完
  // "Agent stream init success"/"MOP channel init success", 但函数始终不返回。
  // 怀疑 PSDK 要求该调用在初始化线程上下文完成, 故改回同步直调。
  //
  // **同步直调已实测否证**(2026-11-26 10:50, md5 f03f42e0):
  //   [LV] sync DjiLiveview_Init -> agent decode init success -> 函数不返回,
  //   主线程被卡住(37 线程/142MB, 引擎都没加载), 60s 看门狗触发退出。
  // 结论: 同步/异步**不是**原因, DjiLiveview_Init 在任何调用方式下都不返回。
  // 故回到独立线程 + 超时跳过: 图传拿不到也要保证云台/飞控/MOP/RTK 可用。
  {
    static const int kLiveviewWaitMs = 20000;
    struct LvInitState {
      std::atomic<int> done{0};
      std::atomic<int> rc{0};
    };
    LvInitState *lv = new LvInitState();
    ::write(2, "[LV] before DjiLiveview_Init (thread+timeout)\n", 44);
    std::thread([lv]() {
      int rc = (int)DjiLiveview_Init();
      lv->rc.store(rc);
      lv->done.store(1);
      MAICRO_INFO("liveview init returned rc=0x%08X (late)", rc);
    }).detach();
    for (int waited = 0; waited < kLiveviewWaitMs && lv->done.load() == 0;
         waited += 100) {
      std::this_thread::sleep_for(std::chrono::milliseconds(100));
    }
    if (lv->done.load() == 0) {
      MAICRO_ERROR(
          "liveview init blocked >%dms: skip video, continue with control modules",
          kLiveviewWaitMs);
    } else if (lv->rc.load() != 0) {
      MAICRO_WARN("liveview init failed, error code: 0x%08X", lv->rc.load());
    } else {
      MAICRO_INFO("Liveview init success");
      ::write(2, "[LV] Init OK\n", 13);
    }
  }

  // 初始化云台管理模块
  returnCode = DjiGimbalManager_Init();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("gimbal manager init failed, error code: 0x%08llX",
                 returnCode);
    return -1;
  }
  gimbalReady_ = true;
  MAICRO_INFO("gimbal manager init success");

  const auto gimbalMode=ConfigureForwardGimbal(this,mainCameraMountPos_);
  MAICRO_INFO("TRACK_GIMBAL_MODE_V3 selected=%d follow_sdk_rc=0x%llx final_sdk_rc=0x%llx",
    (int)gimbalMode.selected,(unsigned long long)gimbalMode.followResult,(unsigned long long)gimbalMode.finalResult);

  // 以下为飞控相关, 失败时不影响云台功能
  // 初始化FcSubscription
  returnCode = DjiFcSubscription_Init();
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Init data subscription module error, stat:0x%08llX",
                 returnCode);
    return 0;
  }
  fcSubscriptionReady_ = true;
  MAICRO_INFO("Init data subscription module success");

  // 初始化FlightController
  T_DjiFlightControllerRidInfo ridInfo;
  memset(&ridInfo, 0, sizeof(ridInfo));
  returnCode = DjiFlightController_Init(ridInfo);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Init flight controller module error, stat:0x%08llX",
                 returnCode);
    return 0;
  }
  flightCtrlReady_ = true;
  MAICRO_INFO("flight controller module init success");

  // 设置JoystickCtrlAuthorityEvent回调
  returnCode = DjiFlightController_RegJoystickCtrlAuthorityEventCallback(
      FlightControlJoystickCtrlAuthSwitchEventCallback);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS &&
      returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_NONSUPPORT) {
    MAICRO_ERROR("Register joystick control authority event callback failed, "
                 "error code:0x%08llX",
                 returnCode);
  }

  // 飞往指定点任务状态回调
  returnCode =
      DjiFlightController_RegisterOpenMisInfoCallBack(FlyToMissionInfoCallback);
  if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("Register fly to mission info callback failed, "
                 "error code:0x%08llX",
                 returnCode);
  }

  // 负载网络 RTK 状态回调: 仅用于诊断上报(RTK 命令回显)与可选硬门控。
  // 注册失败或机型不支持都不影响主流程 —— RTK 解状态(sol==50
  // 固定解)才是权威判据, 且若 RTK 源在遥控器/D-RTK2 而非负载自带网络RTK,
  // 此回调可能永不触发, 此时 s_netRtkState 保持哨兵值, QueryNetworkRtkState
  // 返回 -1(不可用而非故障)。
  returnCode =
      DjiNetworkRtk_RegReceiveNetworkRtkStateCallback(NetworkRtkStateCallback);
  if (returnCode == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_INFO("network rtk state callback registered");
  } else if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_NONSUPPORT) {
    MAICRO_WARN("register network rtk state callback failed, code 0x%08llX "
                "(diagnostic only, ignored)",
                returnCode);
  } else {
    MAICRO_INFO("network rtk not supported on this model (diagnostic only)");
  }

  return 0;
}

int64_t VehicleDjiPsdk::InitVehicleSubscription(void) {
  MAICRO_INFO("Flight navigation uses POSITION_FUSED. Raw RTK is optional fleet height telemetry.");
  // required: 飞行控制依赖的话题, 订阅失败则禁用飞控
  struct {
    E_DjiFcSubscriptionTopic topic;
    E_DjiDataSubscriptionTopicFreq freq;
    const char *name;
    bool required;
    DjiReceiveDataOfTopicCallback callback = nullptr;
  } topics[] = {
      {DJI_FC_SUBSCRIPTION_TOPIC_STATUS_FLIGHT,
       DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ, "flight status", true, OnFlightStatusTopic},
      {DJI_FC_SUBSCRIPTION_TOPIC_STATUS_DISPLAYMODE,
       DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ, "display mode", true,
       OnDisplayModeTopic},
      {DJI_FC_SUBSCRIPTION_TOPIC_HEIGHT_FUSION,
       DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ, "height fusion", true},
      {DJI_FC_SUBSCRIPTION_TOPIC_POSITION_FUSED,
       DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ, "position fused", true,
       OnRecordedTopic<T_DjiFcSubscriptionPositionFused, &slotPosition,
                       kRecPos, FmtPos>},
      {DJI_FC_SUBSCRIPTION_TOPIC_ALTITUDE_FUSED,
       DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ, "altitude fused", true,
       OnTelemetryTopic<T_DjiFcSubscriptionAltitudeFused, &slotAltitude>},
      {DJI_FC_SUBSCRIPTION_TOPIC_ALTITUDE_OF_HOMEPOINT,
       DJI_DATA_SUBSCRIPTION_TOPIC_1_HZ, "altitude of home point", true},
      // 云台角度话题只支持 50Hz
      {DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES,
       DJI_DATA_SUBSCRIPTION_TOPIC_50_HZ, "gimbal angles", false,
       (mainCameraMountPos_==MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO1 ||
        (gimbalAvailable_ &&
         mainCameraMountPos_!=MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO2 &&
         mainCameraMountPos_!=MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3 &&
         mainCameraMountPos_!=MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO4)) ?
         OnRecordedTopic<T_DjiFcSubscriptionGimbalAngles,
                         &slotTrackGimbalAngles, kRecGimbal, FmtGimbal> : nullptr},
      // 机头航向(四元数), 方向平移按键计算目标点用; 订阅失败时按键会提示重试
      {DJI_FC_SUBSCRIPTION_TOPIC_QUATERNION, DJI_DATA_SUBSCRIPTION_TOPIC_50_HZ,
       "quaternion", false,
       OnRecordedTopic<T_DjiFcSubscriptionQuaternion, &slotAttitude, kRecQuat,
                       FmtQuat>},
      // RTK 定位解状态, RTK返航按键校验用; 无RTK的机型订阅失败不影响其他功能
      {DJI_FC_SUBSCRIPTION_TOPIC_RTK_POSITION_INFO,
       DJI_DATA_SUBSCRIPTION_TOPIC_5_HZ, "rtk position info", false,
       OnRecordedTopic<T_DjiFcSubscriptionRtkPositionInfo, &slotRtkSolution,
                       kRecRtkInfo, FmtRtkInfo>},
      // GPS 详情仅供录制(GPS 周/质量), 不影响飞控; 机型不支持时忽略。
      {DJI_FC_SUBSCRIPTION_TOPIC_GPS_DETAILS,
       DJI_DATA_SUBSCRIPTION_TOPIC_5_HZ, "gps details (record)", false,
       OnGpsDetailsTopic},
      // FLEET_FUSED_NAV_V2: fleet navigation shares POSITION_FUSED with PREPARE.
      // Do not add the R7 raw RTK_POSITION subscription back into this group.
      {DJI_FC_SUBSCRIPTION_TOPIC_CONTROL_DEVICE,DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ,"diagnostic control device",false,
       OnTelemetryTopic<T_DjiFcSubscriptionControlDevice,&slotDiagControl>},
      {DJI_FC_SUBSCRIPTION_TOPIC_RC_WITH_FLAG_DATA,DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ,"diagnostic RC sticks",false,
       OnTelemetryTopic<T_DjiFcSubscriptionRCWithFlagData,&slotDiagRc>},
      {DJI_FC_SUBSCRIPTION_TOPIC_VELOCITY,DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ,"diagnostic measured velocity",false,
       OnTelemetryTopic<T_DjiFcSubscriptionVelocity,&slotDiagVelocity>},
      {DJI_FC_SUBSCRIPTION_TOPIC_AVOID_DATA,DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ,"diagnostic obstacle distances",false,
       OnTelemetryTopic<T_DjiFcSubscriptionAvoidData,&slotDiagAvoid>},
  };

  int64_t ret = 0;
  // On multi-port aircraft the generic gimbal topic is not the selected camera.
  // Add a fresh, port-specific subscription for track photo aiming only.
  if (gimbalAvailable_ &&
      (mainCameraMountPos_==MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO2 ||
       mainCameraMountPos_==MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3 ||
       mainCameraMountPos_==MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO4)) {
    E_DjiFcSubscriptionTopic topic=DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO2;
    if (mainCameraMountPos_==MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3)
      topic=DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO3;
    else if (mainCameraMountPos_==MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO4)
      topic=DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO4;
    const auto code=DjiFcSubscription_SubscribeTopic(topic,DJI_DATA_SUBSCRIPTION_TOPIC_50_HZ,
      OnRecordedTopic<T_DjiFcSubscriptionGimbalAngles, &slotTrackGimbalAngles,
                      kRecGimbal, FmtGimbal>);
    MAICRO_INFO("TRACK_PHOTO_RETURN_V1 port gimbal subscription mount=%d result=0x%llX",(int)mainCameraMountPos_,(unsigned long long)code);
  }
  for (auto &t : topics) {
    // 机身没有相机云台时订阅云台角度必然失败(0x000000E1 模块不存在),
    // 直接跳过并说明原因, 避免启动日志里出现看似故障的红色错误
    if (!gimbalAvailable_ &&
        t.topic == DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES) {
      MAICRO_INFO("skip subscribing %s: no camera gimbal present", t.name);
      continue;
    }
    T_DjiReturnCode returnCode =
        DjiFcSubscription_SubscribeTopic(t.topic, t.freq, t.callback);
    if (returnCode == DJI_ERROR_SUBSCRIPTION_MODULE_CODE_TOPIC_DUPLICATE) {
      MAICRO_WARN("Subscribe topic %s duplicate", t.name);
    } else if (returnCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_ERROR("Subscribe topic %s failed, error code: 0x%08llX", t.name,
                   returnCode);
      if (t.required)
        ret = -1;
    } else {
      MAICRO_INFO("Subscribe topic %s success", t.name);
    }
  }
  // Keep the flight navigation subscriptions unchanged. A model or firmware
  // without this optional feed cannot provide a common fleet altitude.
  const auto rtkPositionCode = DjiFcSubscription_SubscribeTopic(
      DJI_FC_SUBSCRIPTION_TOPIC_RTK_POSITION, DJI_DATA_SUBSCRIPTION_TOPIC_5_HZ,
      OnRecordedTopic<T_DjiFcSubscriptionRtkPosition, &slotFleetRtkPosition,
                      kRecRtkPos, FmtRtkPos>);
  if (rtkPositionCode != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_WARN("Fleet RTK height subscription unavailable: 0x%llX",
                (unsigned long long)rtkPositionCode);
  }
  return ret;
}

// ---- 录制启停(RecorderService 经 App REC,START/STOP 触发) ----
// HARD_SYNC 400Hz 是录制期临时订阅: 不录时不占带宽; 机型不支持只丢 IMU 通道,
// 其余通道(姿态/位置/RTK/云台)沿用既有订阅照常落盘。
int64_t VehicleDjiPsdk::StartRecordTap(RecordLineFn sink, void *ctx) {
  if (!sink) return -1;
  if (recordSink.load(std::memory_order_relaxed)) return 0; // 已在录制
  recordCtx.store(ctx, std::memory_order_relaxed);
  recordSink.store(sink, std::memory_order_relaxed);
  const auto rc = DjiFcSubscription_SubscribeTopic(
      DJI_FC_SUBSCRIPTION_TOPIC_HARD_SYNC, DJI_DATA_SUBSCRIPTION_TOPIC_400_HZ,
      OnHardSyncTopic);
  if (rc == DJI_ERROR_SUBSCRIPTION_MODULE_CODE_TOPIC_DUPLICATE) {
    MAICRO_WARN("REC hard sync already subscribed, reuse");
    hardSyncSubscribed_ = false; // 非本实例持有, Stop 不退订
    MAICRO_INFO("REC tap started (hard sync 400Hz reused)");
    return 0;
  }
  if (rc == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    hardSyncSubscribed_ = true;
    MAICRO_INFO("REC tap started (hard sync 400Hz ok)");
    return 0;
  }
  // M400 等机型不支持 HARD_SYNC(0xE0): 降级订阅原始加速度+角速度(各50Hz),
  // 按时间戳配对合成 IMU 行; 两路都失败才真正丢 IMU 通道。
  MAICRO_WARN("REC hard sync subscribe failed 0x%llX, fallback to raw "
              "accel+gyro 50Hz", (unsigned long long)rc);
  hardSyncSubscribed_ = false;
  {
    std::lock_guard<std::mutex> lock(imuRawMutex);
    imuRawAccelValid = imuRawGyroValid = false;
    imuRawAccelCount = imuRawGyroCount = imuRawPairedCount = 0;
  }
  const auto ra = DjiFcSubscription_SubscribeTopic(
      DJI_FC_SUBSCRIPTION_TOPIC_ACCELERATION_RAW,
      DJI_DATA_SUBSCRIPTION_TOPIC_50_HZ, OnImuRawAccelTopic);
  if (ra == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ||
      ra == DJI_ERROR_SUBSCRIPTION_MODULE_CODE_TOPIC_DUPLICATE) {
    imuRawAccelSubscribed_ =
        (ra == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS);
  } else {
    MAICRO_WARN("REC raw accel subscribe failed 0x%llX",
                (unsigned long long)ra);
  }
  const auto rg = DjiFcSubscription_SubscribeTopic(
      DJI_FC_SUBSCRIPTION_TOPIC_ANGULAR_RATE_RAW,
      DJI_DATA_SUBSCRIPTION_TOPIC_50_HZ, OnImuRawGyroTopic);
  if (rg == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ||
      rg == DJI_ERROR_SUBSCRIPTION_MODULE_CODE_TOPIC_DUPLICATE) {
    imuRawGyroSubscribed_ =
        (rg == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS);
  } else {
    MAICRO_WARN("REC raw gyro subscribe failed 0x%llX",
                (unsigned long long)rg);
  }
  if (!imuRawAccelSubscribed_ && !imuRawGyroSubscribed_) {
    MAICRO_WARN("REC imu channel disabled (hard sync and raw both "
                "unavailable), other channels still record");
  } else {
    MAICRO_INFO("REC tap started (raw accel+gyro 50Hz fallback)");
  }
  return 0; // 降级: 其余通道始终可用
}

void VehicleDjiPsdk::StopRecordTap() {
  recordSink.store(nullptr, std::memory_order_relaxed);
  recordCtx.store(nullptr, std::memory_order_relaxed);
  if (hardSyncSubscribed_) {
    const auto rc =
        DjiFcSubscription_UnSubscribeTopic(DJI_FC_SUBSCRIPTION_TOPIC_HARD_SYNC);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)
      MAICRO_WARN("REC hard sync unsubscribe rc=0x%llX",
                  (unsigned long long)rc);
    hardSyncSubscribed_ = false;
  }
  if (imuRawAccelSubscribed_) {
    const auto rc = DjiFcSubscription_UnSubscribeTopic(
        DJI_FC_SUBSCRIPTION_TOPIC_ACCELERATION_RAW);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)
      MAICRO_WARN("REC raw accel unsubscribe rc=0x%llX",
                  (unsigned long long)rc);
    imuRawAccelSubscribed_ = false;
  }
  if (imuRawGyroSubscribed_) {
    const auto rc = DjiFcSubscription_UnSubscribeTopic(
        DJI_FC_SUBSCRIPTION_TOPIC_ANGULAR_RATE_RAW);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)
      MAICRO_WARN("REC raw gyro unsubscribe rc=0x%llX",
                  (unsigned long long)rc);
    imuRawGyroSubscribed_ = false;
  }
  {
    std::lock_guard<std::mutex> lock(imuRawMutex);
    imuRawAccelValid = imuRawGyroValid = false;
    MAICRO_INFO("REC imu raw stats: accel=%llu gyro=%llu paired=%llu",
                (unsigned long long)imuRawAccelCount,
                (unsigned long long)imuRawGyroCount,
                (unsigned long long)imuRawPairedCount);
    imuRawAccelCount = imuRawGyroCount = imuRawPairedCount = 0;
  }
  MAICRO_INFO("REC tap stopped");
}

// ---- 原始雷达点云录制(M400 机身激光雷达, Perception 模块) ----
// 回调运行在 PSDK 感知线程: 只转发解码帧, 不做解析/IO(解析与落盘在
// RecorderService, 与其余通道同一把 recMtx)。机型不支持时订阅失败即降级,
// 其余通道照常录制。
namespace {
std::atomic<VehicleBase::RecordLidarFn> lidarSink{nullptr};
std::atomic<void *> lidarCtx{nullptr};

void OnLidarDataTopic(uint8_t *buf, uint32_t len) {
  auto sink = lidarSink.load(std::memory_order_relaxed);
  if (!sink || !buf || len < sizeof(T_DjiLidarFrame)) return;
  sink(lidarCtx.load(std::memory_order_relaxed), buf, len, RecordWallUs());
}
}  // namespace

int64_t VehicleDjiPsdk::StartLidarTap(RecordLidarFn sink, void *ctx) {
  if (!sink) return -1;
  if (lidarSubscribed_) return 0;
  lidarCtx.store(ctx, std::memory_order_relaxed);
  lidarSink.store(sink, std::memory_order_relaxed);
  // Perception 模块要求先 Init(须在 DjiCore_Init 之后, 此处必然满足)。
  const auto ic = DjiPerception_Init();
  if (ic != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)
    MAICRO_WARN("REC perception init rc=0x%llX (try subscribe anyway)",
                (unsigned long long)ic);
  const auto rc = DjiPerception_SubscribeLidarData(OnLidarDataTopic);
  if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_WARN("REC lidar subscribe failed 0x%llX (lidar channel disabled, "
                "other channels still record)", (unsigned long long)rc);
    lidarSink.store(nullptr, std::memory_order_relaxed);
    lidarCtx.store(nullptr, std::memory_order_relaxed);
    return (int64_t)rc;
  }
  lidarSubscribed_ = true;
  MAICRO_INFO("REC lidar tap started (perception raw point cloud)");
  return 0;
}

void VehicleDjiPsdk::StopLidarTap() {
  lidarSink.store(nullptr, std::memory_order_relaxed);
  lidarCtx.store(nullptr, std::memory_order_relaxed);
  if (lidarSubscribed_) {
    const auto rc = DjiPerception_UnsubscribeLidarData();
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)
      MAICRO_WARN("REC lidar unsubscribe rc=0x%llX", (unsigned long long)rc);
    lidarSubscribed_ = false;
  }
  MAICRO_INFO("REC lidar tap stopped");
}

/*******************************************************
 * 内部回调
 *******************************************************/
T_DjiReturnCode
VehicleDjiPsdk::FlightControlJoystickCtrlAuthSwitchEventCallback(
    T_DjiFlightControllerJoystickCtrlAuthorityEventInfo eventData) {
  {std::lock_guard<std::mutex> lock(authorityObservationMutex);
    observedControlOwner.store(static_cast<int>(eventData.curJoystickCtrlAuthority));
    authorityObservationSequence.fetch_add(1);
  }
  if (eventData.curJoystickCtrlAuthority!=DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK &&
      eventData.curJoystickCtrlAuthority!=DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_INTERNAL)
    externalControlLossCount.fetch_add(1);
  if (eventData.curJoystickCtrlAuthority !=
      DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK) {
    controlLossCount.fetch_add(1);
  }
  const char *owner = "unknown";
  switch (eventData.curJoystickCtrlAuthority) {
  case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC:
    owner = "RC";
    break;
  case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_MSDK:
    owner = "MSDK";
    break;
  case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_INTERNAL:
    owner = "INTERNAL";
    break;
  case DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK:
    owner = "PSDK";
    break;
  default:
    break;
  }
  MAICRO_INFO("[Event] joystick ctrl authority -> %s, switch event: %d", owner,
              (int)eventData.joystickCtrlAuthoritySwitchEvent);
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

T_DjiReturnCode VehicleDjiPsdk::FlyToMissionInfoCallback(
    T_DjiFlightControllerOpenMis eventData) {
  uint8_t lastState = s_flyToMissionState;
  s_flyToMissionState = eventData.mission_state_machine;
  s_flyToRemainDistance = eventData.distance_remaining;
  if (lastState != eventData.mission_state_machine) {
    MAICRO_INFO(
        "[Event] fly to mission state %u -> %u, remain distance %.1f m, "
        "remain time %.1f s",
        lastState, eventData.mission_state_machine,
        eventData.distance_remaining, eventData.time_remaining);
  }
  return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

E_DjiMountPosition
VehicleDjiPsdk::MountPositionConvert(E_MaicroMountPosition position) {
  switch (position) {
  case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO1:
    return DJI_MOUNT_POSITION_PAYLOAD_PORT_NO1;
  case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO2:
    return DJI_MOUNT_POSITION_PAYLOAD_PORT_NO2;
  case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3:
    return DJI_MOUNT_POSITION_PAYLOAD_PORT_NO3;
  // E4: 必须映射到 EXTENSION_PORT_V2_NO4(值 4) 不是 EXTENSION_PORT(值 8)。
  // dji_fts.h 注明 M400 的 FTS 仅支持 EXTENSION_PORT_V2_NO4 也印证 M400
  // 的扩展口按 V2_NO 系列编号
  case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO4:
    return DJI_MOUNT_POSITION_EXTENSION_PORT_V2_NO4;
  case MAICRO_MOUNT_POSITION_EXTENSION_PORT:
    return DJI_MOUNT_POSITION_EXTENSION_PORT;
  default:
    return DJI_MOUNT_POSITION_UNKNOWN;
  }
}

E_MaicroMountPosition VehicleDjiPsdk::DetectGimbalMountPos(void) {
  static const struct {
    E_MaicroMountPosition maicroPos;
    E_DjiMountPosition djiPos;
    const char *label;
  } kCandidates[] = {
      {MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO1,
       DJI_MOUNT_POSITION_PAYLOAD_PORT_NO1, "E1"},
      {MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO2,
       DJI_MOUNT_POSITION_PAYLOAD_PORT_NO2, "E2"},
      {MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3,
       DJI_MOUNT_POSITION_PAYLOAD_PORT_NO3, "E3"},
      {MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO4,
       DJI_MOUNT_POSITION_EXTENSION_PORT_V2_NO4, "E4"},
  };

  T_DjiReturnCode ret = DjiCameraManager_Init();
  gimbalProbeInconclusive_ = false;
  bool camMgrReady = (ret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS);
  if (!camMgrReady) {
    // 未初始化成功时内部句柄为空, 继续调用 GetCameraConnectStatus 会段错误
    gimbalProbeInconclusive_ = true;
    MAICRO_WARN("camera manager init failed 0x%08llX, skip gimbal probe",
                (unsigned long long)ret);
    return MAICRO_MOUNT_POSITION_UNKNOWN;
  }

  E_MaicroMountPosition found = MAICRO_MOUNT_POSITION_UNKNOWN;
  for (const auto &c : kCandidates) {
    bool connected = false;
    T_DjiReturnCode rc =
        DjiCameraManager_GetCameraConnectStatus(c.djiPos, &connected);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_DEBUG("probe %s: connect status query rc=0x%08llX (not present)",
                   c.label, (unsigned long long)rc);
      continue;
    }
    if (!connected) {
      MAICRO_DEBUG("probe %s: not connected", c.label);
      continue;
    }

    E_DjiCameraType camType = DJI_CAMERA_TYPE_UNKNOWN;
    T_DjiReturnCode tc = DjiCameraManager_GetCameraType(c.djiPos, &camType);
    MAICRO_INFO("probe %s: connected camera type=%d (rc=0x%08llX)", c.label,
                (int)camType, (unsigned long long)tc);
    if (tc == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS &&
        camType == DJI_CAMERA_TYPE_PSDK) {
      MAICRO_INFO("probe %s: skipped, this is our own PSDK payload (not a "
                  "camera gimbal)",
                  c.label);
      continue;
    }
    if (camType == DJI_CAMERA_TYPE_UNKNOWN) {
      MAICRO_WARN("probe %s: connected but camera type unknown, accepting as "
                  "gimbal candidate",
                  c.label);
    }
    found = c.maicroPos;
    break;
  }

  if (found == MAICRO_MOUNT_POSITION_UNKNOWN) {
    MAICRO_INFO("gimbal probe: no DJI camera gimbal found on E1~E4");
  } else {
    const char *label = "?";
    if (found == MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO1)
      label = "E1";
    else if (found == MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO2)
      label = "E2";
    else if (found == MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3)
      label = "E3";
    else if (found == MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO4)
      label = "E4";
    MAICRO_INFO("gimbal probe: camera gimbal detected on %s (enum value %d)",
                label, (int)found);
  }
  if (camMgrReady)
    DjiCameraManager_DeInit();
  return found;
}

int64_t VehicleDjiPsdk::CancelAutoLanding() {
  return DjiFlightController_CancelLanding()==DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ? 0 : -1;
}
int64_t VehicleDjiPsdk::StartTrackPhoto() {
  std::lock_guard<std::mutex> lock(trackCameraMutex_);
  if (!gimbalAvailable_) return -1;
  if (!trackCameraReady_) {
    auto rc=DjiCameraManager_Init();
    if (rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_ERROR("TRACK_PHOTO_RETURN_V1 camera init error=0x%llX",(unsigned long long)rc); return -1;
    }
    trackCameraReady_=true;
  }
  const auto port=MountPositionConvert(mainCameraMountPos_);
  E_DjiCameraManagerWorkMode mode;
  auto rc=DjiCameraManager_GetMode(port,&mode);
  if (rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) return -1;
  if (mode!=DJI_CAMERA_MANAGER_WORK_MODE_SHOOT_PHOTO) {
    E_DjiCameraManagerRecordingState recording;
    if (DjiCameraManager_GetRecordingState(port,&recording)!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ||
        recording!=DJI_CAMERA_MANAGER_RECORDING_STATE_IDLE) return -1;
    rc=DjiCameraManager_SetMode(port,DJI_CAMERA_MANAGER_WORK_MODE_SHOOT_PHOTO);
    if (rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) return -1;
  }
  T_DjiCameraManagerStorageInfo storage{};
  rc=DjiCameraManager_GetStorageInfo(port,&storage);
  if (rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS || storage.remainCapacity==0) {
    MAICRO_ERROR("TRACK_PHOTO_RETURN_V1 storage unavailable rc=0x%llX remaining=%u",(unsigned long long)rc,storage.remainCapacity);
    return -1;
  }
  rc=DjiCameraManager_SetShootPhotoMode(port,DJI_CAMERA_MANAGER_SHOOT_PHOTO_MODE_SINGLE);
  if (rc==DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)
    rc=DjiCameraManager_StartShootPhoto(port,DJI_CAMERA_MANAGER_SHOOT_PHOTO_MODE_SINGLE);
  MAICRO_INFO("TRACK_PHOTO_RETURN_V1 shutter result=0x%llX mount=%d",(unsigned long long)rc,(int)port);
  return rc==DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS ? 0 : -1;
}
CameraTargetRange VehicleDjiPsdk::ReadCameraTargetRange() {
  std::lock_guard<std::mutex> lock(trackCameraMutex_);
  CameraTargetRange out;
  if(!gimbalAvailable_)return out;
  if(!trackCameraReady_) {
    const auto rc=DjiCameraManager_Init();
    if(rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS){out.sdkResult=static_cast<int64_t>(rc);return out;}
    trackCameraReady_=true;
  }
  T_DjiCameraManagerLaserRangingInfo info{};
  const auto rc=DjiCameraManager_GetLaserRangingInfo(MountPositionConvert(mainCameraMountPos_),&info);
  out.sdkResult=static_cast<int64_t>(rc);
  out.receivedMs=std::chrono::duration_cast<std::chrono::milliseconds>(TelemetryClock::now().time_since_epoch()).count();
  if(rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS)return out;
  out.enabled=info.enable_lidar;out.exception=info.exception;
  out.latitude=info.latitude;out.longitude=info.longitude;
  out.altitude=info.altitude*0.1;out.distance=info.distance*0.1;
  out.screenX=info.screenX*0.001;out.screenY=info.screenY*0.001;
  return out;
}
int VehicleDjiPsdk::TrackPhotoState() {
  std::lock_guard<std::mutex> lock(trackCameraMutex_);
  if (!gimbalAvailable_) return -1;
  if (!trackCameraReady_) {
    if (DjiCameraManager_Init() != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) return -1;
    trackCameraReady_ = true;
  }
  E_DjiCameraManagerCapturingState state;
  const auto rc=DjiCameraManager_GetCapturingState(MountPositionConvert(mainCameraMountPos_),&state);
  if (rc!=DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) return -1;
  return state==DJI_CAMERA_MANAGER_CAPTURING_STATE_IDLE ? 0 : 1;
}
} // namespace maicro
