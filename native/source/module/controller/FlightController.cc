#include "FlightController.h"
#include "mop/MopCommandServer.h"
#include <algorithm>

#include <math.h>
#include <stdarg.h>
#include <stdio.h>
#include <string.h>

#include "MaicroLogger.inl"

namespace maicro {
// 离地高度低于该值时视为触发降落保护, 需确认降落(参考 PSDK 官方 sample)
#define LANDING_CONFIRM_HEIGHT 0.7f

// 起飞目标高度: 飞控自动起飞只到约 1.2m, 且爬升速度由固件固定。
// 起飞后由本程序接手速度控制继续爬到该高度, 满足"起飞更快、停稳在 3m"的要求。
constexpr float kTakeoffHeightM = 3.0f;
constexpr float kTakeoffClimbSpeedMps = 4.0f;
constexpr float kTakeoffHeightTolM = 0.15f;

// 返航: 先原地把机头转向起飞点, 再平飞到位, 停稳 1s 后垂直降落。
// 到位判据比旧的 1m/3m 收紧, 否则"判到位→立刻降落"必然把 1~3m 的水平误差
// 直接变成落点偏差。
constexpr double kHomeArriveTolRtkM = 0.35;
constexpr double kHomeArriveTolGpsM = 1.2;
constexpr double kHomeApproachGain = 0.5;        // 速度 = 距离 x 0.5
constexpr double kHomeMinApproachSpeedMps = 0.3; // 末段最低速度, 避免停住不走
constexpr double kHomeMaxSpeedMps = 3.0;
constexpr int kHomeSettleCycles = 10;            // 100ms x 10 = 到位后稳定 1s
constexpr int kHomeYawCycles = 100;              // 100ms x 100 = 转向 10s 上限
constexpr float kHomeYawTolDeg = 5.0f;
constexpr float kHomeYawRateGain = 1.5f;
constexpr float kHomeYawRateMinDegps = 10.0f;    // 低于该角速率飞控可能不响应
constexpr float kHomeYawRateMaxDegps = 30.0f;

FlightController::FlightController() {}

FlightController::~FlightController() { DeInit(); }

/// 飞行命令的可读名, 用于日志与 MOP 协议回显。
const char *FlightController::CmdName(FlightCmd cmd) {
  switch (cmd) {
    case FlightCmd::VISUAL_FOLLOW:return "VISUAL_FOLLOW";
    case FlightCmd::VISUAL_FOLLOW_STOP:return "VISUAL_FOLLOW_STOP";
    case FlightCmd::BOX_MISSION:return "BOX_MISSION";
    case FlightCmd::TAKEOFF:
      return "TAKEOFF";
    case FlightCmd::LANDING:
      return "LANDING";
    case FlightCmd::FLY_TO_TARGET:
      return "FLY_TO_TARGET";
    case FlightCmd::GO_HOME:
      return "GO_HOME";
    case FlightCmd::MOVE_FORWARD:
      return "MOVE_FORWARD";
    case FlightCmd::MOVE_BACKWARD:
      return "MOVE_BACKWARD";
    case FlightCmd::MOVE_LEFT:
      return "MOVE_LEFT";
    case FlightCmd::MOVE_RIGHT:
      return "MOVE_RIGHT";
    case FlightCmd::GO_HOME_RTK:
      return "GO_HOME_RTK";
    case FlightCmd::TRACK_RUN:
      return "TRACK_RUN";
    case FlightCmd::TRACK_RETURN:
      return "TRACK_RETURN";
    case FlightCmd::TRACK_STOP:
      return "TRACK_STOP";
    case FlightCmd::VOICE_PREPARE:
      return "VOICE_PREPARE";
    case FlightCmd::VOICE_ASCEND:
      return "VOICE_ASCEND";
    case FlightCmd::VOICE_DEPART:
      return "VOICE_DEPART";
    case FlightCmd::VOICE_FORM_FRONT:
      return "VOICE_FORM_FRONT";
    case FlightCmd::VOICE_FORM_VERTICAL:
      return "VOICE_FORM_VERTICAL";
    case FlightCmd::VOICE_FORM_ORIGIN:
      return "VOICE_FORM_ORIGIN";
    case FlightCmd::VOICE_STOP:
      return "VOICE_STOP";
    default:
      return "NONE";
  }
}

/**
 * 初始化飞控: 接线语音脚本的共享上下文、保存配置、启动飞行执行线程。
 * 所有飞行动作(含语音脚本)都串行在这一个 TaskWorker 上, 这是抢占
 * 语义成立的前提。配置全部打印到日志, 便于事后核对当时生效的参数。
 */
int64_t FlightController::Init(VehicleBase *vehicle, const S_FlightConf &conf) {
  voiceScript_.Init(this);
  vehicle_ = vehicle;
  conf_ = conf;
  TrackMissionConfig trackConfig;
  MAICRO_INFO("TRACK_GPS_PREPARE_POLICY_V1 enabled satellites=%u RTK_fixed_required=0 network_RTK_required=0",conf_.trackMinSatellites);
  trackConfig.maxDistance=conf_.maxDistance;
  trackConfig.altitudeCrossCheck=conf_.trackAltCrossCheckM;
  trackConfig.autoConfirmLanding=conf_.autoConfirmLanding;
  trackConfig.gimbalSettleMs=conf_.trackGimbalSettleMs;
  trackConfig.simMode=conf_.simMode;
  trackConfig.linklossAbort=conf_.trackLinklossAbort;
  trackMission_.Init(this,trackConfig,[this](const TrackMissionStatus &s) {
    // Older cleanup cannot overwrite the next queued command's status.
    if (worker_.HasPending()) return;
    TrackState state=TrackState::FAILED;
    if (s.state=="IDLE") state=TrackState::IDLE;
    else if (s.state=="RUN") state=TrackState::RUNNING;
    else if (s.state=="RETURN") state=TrackState::RETURNING;
    else if (s.state=="DONE") state=TrackState::DONE;
    else if (s.state=="LANDED") state=TrackState::LANDED;
    else if (s.state=="ABORT") state=TrackState::ABORTED;
    trackState_.store(static_cast<int>(state));
    trackRunning_.store(s.state=="RUN" || s.state=="RETURN");
    trackIdx_.store(s.index); trackTotal_.store(s.total);
    { std::lock_guard<std::mutex> lock(trackMutex_); trackName_=s.name; trackDetail_=s.detail; }
    PublishTrackEvent(s.state.c_str());
  });
  worker_.Start("flight", [this](int cmd) { Execute(cmd); });
  MAICRO_INFO("flight controller init ok, target: lat %.8f, lon %.8f, "
              "height %.1f m, mea %.1f m, speed %u m/s, max distance %.0f m, "
              "auto confirm landing: %d",
              conf_.latitude, conf_.longitude, conf_.height,
              conf_.minEnrouteHeight, conf_.speed, conf_.maxDistance,
              conf_.autoConfirmLanding);
  MAICRO_INFO("track conf: minSatellites=%u pointTimeout=%us tolerance=%.1fm "
              "gimbalSettle=%ums altCrossCheck=%.1fm requireNetRtk=%d "
              "stopOnRtkLoss=%d",
              conf_.trackMinSatellites, conf_.trackPointTimeoutS,
              conf_.trackArriveTolerance, conf_.trackGimbalSettleMs,
              conf_.trackAltCrossCheckM, conf_.trackRequireNetworkRtk ? 1 : 0,
              conf_.trackStopOnRtkLoss ? 1 : 0);
  return 0;
}

/// 停止飞行执行线程。析构与 Pipeline 释放阶段都会调用。
void FlightController::DeInit(void) {
  follow_.Cancel();
  box_.Cancel();
  worker_.Stop();
  std::lock_guard<std::mutex> lock(voiceMutex_);
  safetyStopPending_ = false;
}

/**
 * 投递飞行命令(线程安全, 非阻塞), 并**抢占**正在执行的语音脚本。
 *
 * 递增 generation 令牌 -> 通知脚本标记为中断 -> 投递命令(单槽覆盖)。
 * 令牌是抢占的核心: 执行中的脚本每轮比对 ExecutingToken(), 不等即收尾,
 * 避免"按键已下发新动作, 旧脚本还在发速度矢量"。
 * 被覆盖的旧命令会打 WARN, 便于排查连点导致的动作丢失。
 */
bool FlightController::PostCmd(FlightCmd cmd, bool *ignored) {
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if (ignored) *ignored = false;
  if (safetyStopPending_) {
    MAICRO_WARN("flight command blocked until pending emergency stop is executed");
    return false;
  }
  // Validate this no-op BEFORE invalidating the voice round or publishing a
  // new generation. DoTakeoff already ignores an airborne aircraft, but doing
  // that only on the worker was too late: MarkInterrupted had cleared its
  // prepared flags and permanently locked formation first.
  if (cmd == FlightCmd::TAKEOFF && vehicle_) {
    VehicleTelemetry sample{};
    if (vehicle_->ReadTelemetry(sample) &&
        sample.status == MAICRO_FLIGHT_STATUS_IN_AIR) {
      if (ignored) *ignored = true;
      MAICRO_INFO("VOICE_FORMATION_STATE_V2 ignored TAKEOFF: already airborne; "
                  "voice generation and formation reference unchanged");
      Notify("飞机已在空中，忽略重复起飞");
      return true;
    }
  }
  if(cmd!=FlightCmd::VISUAL_FOLLOW)follow_.Cancel();
  if(cmd!=FlightCmd::BOX_MISSION)box_.Cancel();
  trackMission_.Abort();
  if (cmd!=FlightCmd::TRACK_RUN && cmd!=FlightCmd::TRACK_RETURN) MarkTrackInterrupted();
  ++voiceGeneration_;
  voiceScript_.MarkInterrupted(CmdName(cmd));
  int oldCmd = worker_.Post((int)cmd, voiceGeneration_);
  if (oldCmd) {
    MAICRO_WARN("flight cmd %s not executed yet, replaced by %s",
                CmdName((FlightCmd)oldCmd), CmdName(cmd));
  }
  return true;
}

/**
 * 飞行命令执行入口(运行在飞行执行线程)。
 *
 * 先校验令牌: 若本命令已被更新的命令取代则直接丢弃, 不执行任何动作。
 * 语音脚本命令转交 VoiceFlightScript; 其余按键命令在此分派到各 Do* 实现。
 * 执行前后各打一条日志, 形成 "start / end, result" 配对, 便于判断动作
 * 是正常结束还是被中断。
 */
bool FlightController::PostRosCommand(FlightCmd cmd) {
  if (cmd != FlightCmd::TAKEOFF && cmd != FlightCmd::LANDING) return false;
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if (safetyStopPending_) return false;
  const auto generation = voiceGeneration_ + 1;
  if (!worker_.PostIfIdle(static_cast<int>(cmd), generation)) return false;
  voiceGeneration_ = generation;
  return true;
}

void FlightController::Execute(int cmd) {
  {
    std::lock_guard<std::mutex> lock(voiceMutex_);
    if (worker_.ExecutingToken() != voiceGeneration_) return;
  }
  MAICRO_INFO("flight cmd %s start", CmdName((FlightCmd)cmd));
  const auto flightCmd = static_cast<FlightCmd>(cmd);
  if(flightCmd!=FlightCmd::VISUAL_FOLLOW && followBusy_.exchange(false)){follow_.Cancel();follow_.ReportStopped();}
  if(flightCmd!=FlightCmd::BOX_MISSION && boxBusy_.exchange(false)){box_.Cancel();box_.ReportStopped();}
  if (flightCmd == FlightCmd::VOICE_PREPARE || flightCmd == FlightCmd::VOICE_ASCEND ||
      flightCmd == FlightCmd::VOICE_DEPART || flightCmd == FlightCmd::VOICE_FORM_FRONT ||
      flightCmd == FlightCmd::VOICE_FORM_VERTICAL || flightCmd == FlightCmd::VOICE_FORM_ORIGIN ||
      flightCmd == FlightCmd::VOICE_STOP) {
    struct StopPendingClearGuard {
      FlightController *self;
      bool active;
      ~StopPendingClearGuard() {
        if (!active) return;
        std::lock_guard<std::mutex> lock(self->voiceMutex_);
        if (self->worker_.ExecutingToken() == self->voiceGeneration_) {
          self->safetyStopPending_ = false;
        }
      }
    } stopGuard{this, flightCmd == FlightCmd::VOICE_STOP};
    voiceScript_.Execute(static_cast<int>(flightCmd));
    return;
  }
  if (!vehicle_->IsFlightCtrlReady()) {
    Notify("飞控模块未初始化, 无法执行");
    if(flightCmd==FlightCmd::VISUAL_FOLLOW){follow_.Cancel();followBusy_=false;follow_.ReportStopped();}
    if(flightCmd==FlightCmd::BOX_MISSION){box_.Cancel();boxBusy_=false;box_.ReportStopped();}
    if (flightCmd==FlightCmd::TRACK_RUN || flightCmd==FlightCmd::TRACK_RETURN) {
      trackReturnQueued_.store(false); trackRunning_.store(false);
      trackState_.store((int)TrackState::FAILED);
      { std::lock_guard<std::mutex> lock(trackMutex_); trackDetail_="flightctrl"; }
      PublishTrackEvent("ERR");
    }
    return;
  }

  bool ok = false;
  switch ((FlightCmd)cmd) {
    case FlightCmd::TAKEOFF:
      ok = DoTakeoff();
      break;
    case FlightCmd::LANDING:
      ok = DoLanding();
      break;
    case FlightCmd::FLY_TO_TARGET:
      ok = DoFlyToTarget();
      break;
    case FlightCmd::GO_HOME:
      ok = DoGoHome();
      break;
    case FlightCmd::MOVE_FORWARD:
    case FlightCmd::MOVE_BACKWARD:
    case FlightCmd::MOVE_LEFT:
    case FlightCmd::MOVE_RIGHT:
      ok = DoMove((FlightCmd)cmd);
      break;
    case FlightCmd::GO_HOME_RTK:
      ok = DoGoHomeRtk();
      break;
    case FlightCmd::TRACK_RUN:
      trackMission_.Arm();
      ok = DoRunTrack();
      break;
    case FlightCmd::TRACK_RETURN:
      trackMission_.Arm();
      if (!abortTrack_.load()) {TrackHomeReturn request;{std::lock_guard<std::mutex> lock(trackMutex_);request=pendingTrackReturn_;}ok=trackMission_.ReturnToStart(request);}
      else { trackState_.store((int)TrackState::ABORTED); trackRunning_.store(false); PublishTrackEvent("ABORT"); }
      trackReturnQueued_.store(false);
      break;
    case FlightCmd::VISUAL_FOLLOW:
      ok=follow_.Run();
      {std::lock_guard<std::mutex>l(voiceMutex_);if(worker_.ExecutingToken()==voiceGeneration_)followBusy_=false;}
      break;
    case FlightCmd::VISUAL_FOLLOW_STOP:
      ok=true;
      break;
    case FlightCmd::BOX_MISSION:
      ok=box_.Run();
      {std::lock_guard<std::mutex>l(voiceMutex_);if(worker_.ExecutingToken()==voiceGeneration_)boxBusy_=false;}
      break;
    case FlightCmd::TRACK_STOP:
      ok=trackMission_.Stop();
      break;
    default:
      return;
  }
  MAICRO_INFO("flight cmd %s end, result: %s", CmdName((FlightCmd)cmd),
              ok ? "ok" : "failed/interrupted");
}

/**
 * 自动起飞, 并可选续爬升到配置高度。
 *
 * 起飞前记录起飞点坐标作为返航目标 —— 这是返航能否落回原地的唯一依据,
 * 故必须过 IsHomePositionSane 校验(无定位时飞控会给出近零垃圾坐标)。
 * 非 RTK 固定解时仍允许起飞, 但会提示返航将按 GPS 精度执行。
 *
 * SDK 自动起飞只到约 1.2m; climbToTargetHeight=true 时用速度闭环续爬到
 * kTakeoffHeightM。续爬失败不改变"起飞成功"的结论 —— 飞机已在空中悬停。
 * controlObtained 回填是否已取控制权, 供调用方决定是否需释放。
 */
bool FlightController::DoTakeoff(bool *controlObtained, bool climbToTargetHeight) {
  if (GetStatus() == MAICRO_FLIGHT_STATUS_IN_AIR) {
    Notify("飞机已在空中, 忽略起飞");
    return false;
  }

  // 在地面静止时记录起飞点位置(RTK融合坐标), 作为返航的目的地
  // **必须零初始化**: 下面失败分支会读 pos.satelliteNum 打日志, 而
  // QueryDronePosition 失败时不保证填充该结构体, 未初始化即读取属于未定义行为。
  S_MaicroPosition pos = {0};
  {std::lock_guard<std::mutex> lock(homeMutex_);homePosValid_=false;homeEpochKnown_=false;}
  uint8_t rtk = 0;
  vehicle_->QueryRtkSolution(rtk);
  if (vehicle_->QueryDronePosition(pos) == 0 && IsHomePositionSane(pos)) {
    {std::lock_guard<std::mutex> lock(homeMutex_);
      homePos_=pos;homePosValid_=true;
      VehicleTelemetry ground{};homeEpochKnown_=vehicle_->ReadTelemetry(ground);
      if(homeEpochKnown_)homeLandingCount_=ground.landingCount;
    }
    MAICRO_INFO("home position recorded: lat %.8f, lon %.8f, alt %.2f, "
                "satellites %u, rtk solution %u",
                pos.latitude, pos.longitude, pos.altitude,
                (unsigned)pos.satelliteNum, (unsigned)rtk);
    if (rtk != 50) {
      // 按使用者要求返航不区分 RTK/GPS, 此处只如实告知精度等级, 不阻止返航
      Notify("注意: 起飞时非RTK固定解(%u), 返航按GPS精度执行, 落点误差可能数米",
             (unsigned)rtk);
    }
  } else {
    // **必须如实报告并明确后果**: 起飞点无效时返航只能改走飞控原生返航
    // (飞控自己的 Home 点), 精度与本程序的闭环返航不同。
    // 旧实现在此处只写一条 WARN 日志、界面上毫无提示, 使用者完全不知道
    // "起飞点根本没记下来", 直到按返航才发现行为异常。
    MAICRO_WARN("home position INVALID, closed-loop go-home unavailable: "
                "lat %.8f, lon %.8f, satellites %u, rtk %u",
                pos.latitude, pos.longitude,
                (unsigned)pos.satelliteNum, (unsigned)rtk);
    Notify("警告: 无有效定位(卫星 %u 颗), 未能记录起飞点。"
           "返航将改由飞控原生返航执行",
           (unsigned)pos.satelliteNum);
  }

  if (vehicle_->StartFlightControl()) {
    Notify("起飞失败: 获取控制权失败");
    return false;
  }
  if (controlObtained) {
    *controlObtained = true;
    if (worker_.HasPending()) return false;
  }
  if (vehicle_->FlightControlTakeoff()) {
    Notify("起飞失败: 飞控拒绝起飞");
    return false;
  }
  Notify("起飞中...");

  // 电机启动检查
  int cycles = 0;
  while (GetStatus() != MAICRO_FLIGHT_STATUS_ON_GROUND &&
         GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR &&
         GetDisplayMode() != MAICRO_DISPLAY_MODE_ENGINE_START) {
    if (++cycles > 20 || !worker_.SleepMs(100)) {
      Notify("起飞失败: 电机未启动");
      return false;
    }
  }

  // 离地检查
  cycles = 0;
  while (GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR) {
    if (++cycles > 110 || !worker_.SleepMs(100)) {
      Notify("起飞失败: 电机已转但未离地");
      return false;
    }
  }

  // 等待自动起飞结束
  cycles = 0;
  while (GetDisplayMode() == MAICRO_DISPLAY_MODE_AUTO_TAKEOFF ||
         GetDisplayMode() == MAICRO_DISPLAY_MODE_ASSISTED_TAKEOFF) {
    if (++cycles > 60 || !worker_.SleepMs(1000)) {
      Notify("起飞监控中断, 当前模式 %u", GetDisplayMode());
      return false;
    }
  }

  // 续爬升: 自动起飞仅到约 1.2m, 这里用速度控制继续爬到 3m (2.5m/s),
  // 速度按剩余高度比例收敛, 到 0.15m 容差内松杆悬停。
  // 失败只影响这段续爬, 飞机仍在空中悬停, 不改变"起飞成功"的结论。
  float32_t height = 0;
  if (climbToTargetHeight && vehicle_->QueryDroneRelativeHeight(height) == 0 &&
      height < kTakeoffHeightM - kTakeoffHeightTolM) {
    MAICRO_INFO("takeoff climb: %.2f m -> %.2f m, cap %.1f m/s", height,
                kTakeoffHeightM, kTakeoffClimbSpeedMps);
    if (vehicle_->SetVelocityControlGround() == 0) {
      for (int i = 0; i < 300; ++i) {  // 100ms x 300 = 30s 上限
        if (vehicle_->QueryDroneRelativeHeight(height) != 0) break;
        const float32_t err = kTakeoffHeightM - height;
        if (fabsf(err) <= kTakeoffHeightTolM) break;
        float32_t vz = err * 3.0f;
        if (vz > kTakeoffClimbSpeedMps) vz = kTakeoffClimbSpeedMps;
        else if (vz < -kTakeoffClimbSpeedMps) vz = -kTakeoffClimbSpeedMps;
        if (vehicle_->FeedVelocity(VelocityVector{0, 0, vz, 0},
                                   ScriptVelocityLimits()) != 0) break;
        if (!worker_.SleepMs(100)) break;
      }
      vehicle_->FeedVelocity(VelocityVector{}, ScriptVelocityLimits());
      vehicle_->QueryDroneRelativeHeight(height);
    } else {
      MAICRO_WARN("takeoff climb skipped: velocity control unavailable");
    }
  }
  Notify("起飞完成, 相对高度 %.1f m", height);
  return true;
}

/**
 * 原地降落。要求飞机在空中, 否则忽略(地面下发降落无意义)。
 * 取得控制权 -> 请求降落 -> 等进入自动降落模式 -> 监控到落地 -> 释放控制权。
 * 降落保护触发时按配置决定自动确认还是提示飞手在遥控器上确认。
 */
bool FlightController::DoLanding(void) {
  if (GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR) {
    Notify("飞机不在空中, 忽略降落");
    return false;
  }

  vehicle_->StartFlightControl();
  if (vehicle_->FlightControlLanding()) {
    Notify("降落失败: 飞控拒绝降落");
    return false;
  }
  if (!WaitDisplayMode(MAICRO_DISPLAY_MODE_AUTO_LANDING,
                       MAICRO_DISPLAY_MODE_FORCE_AUTO_LANDING, 3000)) {
    Notify("降落失败: 未进入自动降落, 当前模式 %u", GetDisplayMode());
    return false;
  }
  Notify("降落中...");

  if (!WaitLanded(300)) return false;
  vehicle_->StopFlightControl();
  Notify("降落完成");
  return true;
}

/**
 * 飞往配置中的固定目标点(由飞控自主规划航线)。
 *
 * 要求先手动起飞: 地面直接下发会让飞机自动起飞, 行为不可控。
 * 目标点未配置(经纬度双零)或超出 maxDistance 时拒绝, 避免飞向错误坐标。
 */
bool FlightController::DoFlyToTarget(void) {
  if (GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR) {
    // 地面下发会让飞机自动起飞, 这里要求先手动起飞, 行为更可控
    Notify("请先起飞, 再飞往目标点");
    return false;
  }
  if (conf_.latitude == 0 && conf_.longitude == 0) {
    Notify("未配置目标点, 请修改 cfg/m3_gimbal.cfg");
    return false;
  }

  S_MaicroPosition current;
  float32_t relHeight = 0;
  if (vehicle_->QueryDronePosition(current) ||
      vehicle_->QueryDroneRelativeHeight(relHeight) ||
      (current.latitude == 0 && current.longitude == 0)) {
    Notify("飞往目标点失败: 无法获取当前位置");
    return false;
  }

  double distance = HorizontalDistance(current.latitude, current.longitude,
                                       conf_.latitude, conf_.longitude);
  if (distance > conf_.maxDistance) {
    Notify("目标点距离 %.0f m 超过限制 %.0f m, 拒绝执行", distance,
           conf_.maxDistance);
    return false;
  }

  // 接口要求椭球高: 当前椭球高 + (目标相对高度 - 当前相对高度)
  S_MaicroPosition target;
  target.latitude = conf_.latitude;
  target.longitude = conf_.longitude;
  target.altitude = current.altitude + (conf_.height - relHeight);
  MAICRO_INFO("current: lat %.8f, lon %.8f, alt %.2f, rel height %.1f, "
              "satellites %u",
              current.latitude, current.longitude, current.altitude, relHeight,
              current.satelliteNum);

  if (vehicle_->FlyToPosition(target, conf_.minEnrouteHeight, conf_.speed)) {
    Notify("飞往目标点失败: 飞控拒绝任务");
    return false;
  }
  Notify("飞往目标点, 距离 %.0f m", distance);

  // 等待任务开始
  int cycles = 0;
  while (vehicle_->QueryFlyToMissionState() == 0) {
    if (++cycles > 50 || !worker_.SleepMs(100)) {
      Notify("任务已下发, 未收到任务状态, 停止监控");
      return false;
    }
  }

  // 等待任务结束
  cycles = 0;
  while (vehicle_->QueryFlyToMissionState() != 0) {
    if (!worker_.SleepMs(1000)) {
      MAICRO_WARN("fly to target monitor interrupted by new cmd");
      return false;
    }
    if (++cycles % 5 == 0) {
      Notify("飞往目标点, 剩余 %.0f m", vehicle_->QueryFlyToRemainDistance());
    }
    if (cycles > 1800) {
      Notify("飞往目标点超时, 停止监控");
      return false;
    }
  }

  vehicle_->QueryDronePosition(current);
  distance = HorizontalDistance(current.latitude, current.longitude,
                                conf_.latitude, conf_.longitude);
  Notify("已到达目标点, 偏差 %.1f m", distance);
  return true;
}

/**
 * 返航: 飞回起飞时记录的坐标并降落。**不区分 RTK/GPS**。
 *
 * 用地面坐标系(NEU)速度闭环飞回, 到位容差随定位质量自适应:
 * RTK 固定解 1m, 否则 3m。途中保持高度, 不在半路下降。
 *
 * 安全约束: 每条退出路径都先零速度再释放控制权; **未复核到位绝不降落**,
 * 宁可悬停并上报剩余距离, 也不在错误位置落地。
 * 起飞点不可用或距离超限时转 DoGoHomeNative 交由飞控自主返航。
 */
bool FlightController::DoGoHome(const TrackHomeReturn *track,const TrackHomeObserver &observer,const char **error) {
  auto fail=[&](const char *why){if(error && !*error)*error=why;return false;};
  auto release=[&](){if(!track)vehicle_->StopFlightControl();};
  auto check=[&](const char *phase,bool landing=false)->bool {
    if(!observer)return true;
    if(const char *why=observer(phase,landing)){if(error)*error=why;return false;}
    return true;
  };
  S_MaicroPosition home{};bool valid=false;
  if(track){home=track->home.position;valid=track->home.valid;}
  else {std::lock_guard<std::mutex> lock(homeMutex_);home=homePos_;valid=homePosValid_;}
  if (GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR) {
    Notify("飞机不在空中, 忽略返航");
    return fail("return_failed");
  }

  // ---- 起飞点不可用时退回飞控原生返航(而不是拒绝执行, 否则飞机会滞留在空中) ----
  if (!valid) {
    Notify("本次未记录起飞点, 改用飞控原生返航");
    return track ? fail("return_no_home") : DoGoHomeNative();
  }
  S_MaicroPosition currPos;
  if (vehicle_->QueryDronePosition(currPos) != 0 ||
      (currPos.latitude == 0 && currPos.longitude == 0)) {
    Notify("无法获取当前位置, 改用飞控原生返航");
    return track ? fail("return_no_home") : DoGoHomeNative();
  }

  // ---- 定位质量只决定"到位判据松紧", 不作为返航前置门槛 ----
  // 按使用者要求: 返航不区分 RTK 与 GPS, 两者都执行。
  // RTK 固定解可收敛到 1m 级; 仅 GPS 时存在数米漂移, 判据放宽到 3m,
  // 否则会因定位噪声永远判不到位而空转到超时。
  uint8_t sol = 0;
  const bool rtkFixed = QueryRtkFixed(sol);
  // 定位质量只决定"到位判据松紧": RTK 0.35m, 仅 GPS 1.2m。
  const double arriveTol2D = track ? (rtkFixed ? track->settings.rtkTolerance:track->settings.gpsTolerance) : (rtkFixed ? kHomeArriveTolRtkM:kHomeArriveTolGpsM);
  if (!rtkFixed) {
    Notify("RTK 非固定解(状态 %u), 按 GPS 精度返航, 落点误差可能数米", sol);
  }

  double dist = HorizontalDistance(currPos.latitude, currPos.longitude,
                                   home.latitude, home.longitude);
  MAICRO_INFO("go home: current lat %.8f lon %.8f alt %.2f, home lat %.8f "
              "lon %.8f alt %.2f, distance %.1f m, rtkFixed %d, tol %.1f m",
              currPos.latitude, currPos.longitude, currPos.altitude,
              home.latitude, home.longitude, home.altitude, dist,
              rtkFixed ? 1 : 0, arriveTol2D);

  // 距离远超配置上限说明定位很可能已漂移, 闭环飞回去不安全 → 交给飞控原生返航
  // (飞控有自己的返航点与避障逻辑)。注意: 这里是**改道**而非拒绝执行。
  if (dist > conf_.maxDistance) {
    Notify("距起飞点 %.0f m 超过限制 %.0f m, 定位可能漂移, 改用飞控原生返航",
           dist, conf_.maxDistance);
    return track ? fail("return_no_home") : DoGoHomeNative();
  }

  if (!track && vehicle_->StartFlightControl()) {
    Notify("返航失败: 获取控制权失败");
    return fail("return_failed");
  }
  // 地面坐标系 NEU(x 北正, y 东正), 与下方 dNorth/dEast 的分量顺序配套
  const auto groundMode=vehicle_->SetVelocityControlGround();
  if(track && groundMode)return fail("mode");
  Notify("返航中, 距起飞点 %.1f m...", dist);

  bool ctrlFailed = false;
  bool arrived = false;
  bool interrupted = false;

  // ---- 阶段 1: 原地把机头转向起飞点(只转航向, 不平移) ----
  // 旧实现全程不下发航向指令, 飞机保持离场时的机头朝向横着/倒着飞回来,
  // 看起来就不是"沿原路返回"。这里先对准起飞点再走直线。
  if(!check("turn_to_home"))return false;
  if (dist > arriveTol2D) {
    const double R = 6378137.0;
    const double dNorth = (home.latitude - currPos.latitude) * R * M_PI / 180.0;
    const double dEast = (home.longitude - currPos.longitude) * R * M_PI / 180.0 *
                         cos(currPos.latitude * M_PI / 180.0);
    const double bearing = atan2(dEast, dNorth) * 180.0 / M_PI;  // 0=正北, 90=正东
    MAICRO_INFO("go home: bearing to home %.1f deg, yawing nose to home",
                bearing);
    for (int i = 0; i < kHomeYawCycles; ++i) {
      if(!check("turn_to_home"))return false;
      if (worker_.HasPending()) {
        interrupted = true;
        break;
      }
      float32_t yaw = 0;
      if (vehicle_->QueryDroneYaw(yaw)) break;
      double err = bearing - (double)yaw;
      while (err > 180.0) err -= 360.0;
      while (err < -180.0) err += 360.0;
      if (fabs(err) <= kHomeYawTolDeg) break;
      float32_t rate = (float32_t)(err * kHomeYawRateGain);
      if (rate > kHomeYawRateMaxDegps) rate = kHomeYawRateMaxDegps;
      else if (rate < -kHomeYawRateMaxDegps) rate = -kHomeYawRateMaxDegps;
      if (rate > 0.0f && rate < kHomeYawRateMinDegps) rate = kHomeYawRateMinDegps;
      else if (rate < 0.0f && rate > -kHomeYawRateMinDegps) rate = -kHomeYawRateMinDegps;
      if (vehicle_->FeedVelocityVector(0, 0, 0, rate)) {
        ctrlFailed = true;
        MAICRO_ERROR("go home: yaw command rejected");
        break;
      }
      if (!worker_.SleepMs(100)) {
        interrupted = true;
        break;
      }
    }
    vehicle_->FeedVelocityVector(0, 0, 0, 0);
  }

  // ---- 阶段 2: 平飞回起飞点上方, 速度随距离收敛 ----
  // 旧实现 5m 内把速度从 3m/s 阶跃到 1m/s, 冲过起飞点再刹停, 落点因此偏出 1m 以上。
  // 现在速度 = 距离 x 0.5 (0.3~3m/s), 接近时自然减速; 进入容差后还要稳定 1s。
  if(!check("level_to_home"))return false;
  int settled = 0;
  int cycles = 0;
  const int maxCycles = 3600;  // 100ms x 3600 = 6min 上限
  while (!ctrlFailed && !interrupted && cycles++ < maxCycles) {
    if(!check("level_to_home"))return false;
    if (vehicle_->QueryDronePosition(currPos)) break;

    const double R = 6378137.0;
    const double dNorth = (home.latitude - currPos.latitude) * R * M_PI / 180.0;
    const double dEast = (home.longitude - currPos.longitude) * R * M_PI / 180.0 *
                         cos(currPos.latitude * M_PI / 180.0);
    dist = sqrt(dNorth * dNorth + dEast * dEast);

    double verticalError=0;float vz=0;
    if(track){VehicleTelemetry now{};if(!vehicle_->ReadTelemetry(now))return fail("telemetry");
      verticalError=track->CruiseAltitude()-now.altitude;
      if(std::abs(verticalError)>track->settings.heightTolerance)
        vz=std::max(-track->settings.down,std::min(track->settings.up,static_cast<float>(verticalError*0.7)));}
    if (dist <= arriveTol2D && (!track || std::abs(verticalError)<=track->settings.heightTolerance)) {
      vehicle_->FeedVelocityVector(0, 0, 0, 0);
      if (++settled >= kHomeSettleCycles) {
        arrived = true;
        break;
      }
      if (!worker_.SleepMs(100)) {
        interrupted = true;
        break;
      }
      continue;
    }
    settled = 0;

    double speed = dist * kHomeApproachGain;
    if (speed < kHomeMinApproachSpeedMps) speed = kHomeMinApproachSpeedMps;
    if (speed > kHomeMaxSpeedMps) speed = kHomeMaxSpeedMps;
    float32_t vN=dist>arriveTol2D ? static_cast<float>(dNorth/std::max(dist,0.001)*speed):0;
    float32_t vE=dist>arriveTol2D ? static_cast<float>(dEast/std::max(dist,0.001)*speed):0;
    float yawRate=0;
    if(track && dist>arriveTol2D){float yaw=0;if(vehicle_->QueryDroneYaw(yaw))return fail("telemetry");
      const auto yawError=std::remainder(std::atan2(dEast,dNorth)*180/M_PI-yaw,360.0);
      yawRate=std::max(-25.0,std::min(25.0,yawError*0.8));
      if(std::abs(yawError)>10){vN=0;vE=0;}}
    const auto feed=[&](){return track ? vehicle_->FeedVelocity(VelocityVector{vN,vE,vz,yawRate},ScriptVelocityLimits()) : vehicle_->FeedVelocityVector(vN,vE,0,0);};
    // 垂直方向保持当前高度: 不在返航途中下降, 避免撞上起飞点与飞机之间的障碍;
    // 降落交给到位之后的 FlightControlLanding 垂直下降。
    if (feed()) {
      ctrlFailed = true;
      MAICRO_ERROR("go home: joystick command rejected");
      break;
    }
    if (cycles % 50 == 0) {
      Notify("返航中, 剩余 %.1f m", dist);
    }
    if (!worker_.SleepMs(100)) {
      interrupted = true;
      MAICRO_WARN("go home interrupted by new cmd");
      break;
    }
  }

  // 无论何种退出路径, 先连发零速刹停, 否则飞机会带着最后一条速度指令继续飞
  for (int i = 0; !track && i < 10; ++i) {
    vehicle_->FeedVelocityVector(0, 0, 0, 0);
    worker_.SleepMs(50);
  }

  if (interrupted) {
    release();
    Notify("返航已中止(收到新指令), 飞机悬停在当前位置");
    return fail("return_failed");
  }
  if (ctrlFailed) {
    release();
    Notify("返航失败: 飞控拒绝摇杆指令, 已悬停");
    return fail("return_failed");
  }
  if (!arrived) {
    if(track)return fail("return_timeout");
    // **不降落**: 没回到起飞点就降落 = 降落在未知地面, 比悬停危险得多
    release();
    Notify("返航未完成(超时或定位丢失), 距起飞点仍 %.1f m, 已悬停请手动处理",
           dist);
    return fail("return_failed");
  }

  // ---- 降落前复核确实已在起飞点上空 ----
  // 这是旧实现最致命的缺失: 它从不校验水平位置, 监控循环一退出就无条件宣告
  // "到达返航点, 降落中..."并原地降落(日志表现为"返航中"与"降落中"同一毫秒)。
  if (vehicle_->QueryDronePosition(currPos) == 0) {
    double dev = HorizontalDistance(currPos.latitude, currPos.longitude,
                                    home.latitude, home.longitude);
    if (dev > arriveTol2D * (track ? 1 : 2)) {
      release();
      Notify("返航异常: 距起飞点仍 %.1f m, 已悬停不降落", dev);
      return fail("return_failed");
    }
    Notify("已回到起飞点上空(偏差 %.1f m), 降落中...", dev);
  } else {
    if(track)return fail("telemetry");
    Notify("已回到起飞点上空, 降落中...");
  }

  if(!check("level_to_home"))return false;
  if(track){VehicleTelemetry now{};if(!vehicle_->ReadTelemetry(now))return fail("telemetry");
    if(std::abs(track->CruiseAltitude()-now.altitude)>track->settings.heightTolerance)return fail("return_not_arrived");}
  if (vehicle_->FlightControlLanding()) {
    release();
    Notify("返航: 降落指令被拒, 已悬停在起飞点上方, 请手动降落");
    return fail("return_failed");
  }
  if(track && !check("landing",true))return false;
  if (!WaitLanded(300,track ? std::function<bool()>([&](){return check("landing",true);}) : std::function<bool()>{})) {
    release();
    return fail("return_failed");
  }
  release();
  Notify("返航完成, 已在起飞点降落");
  return true;
}

/**
 * 原生返航回退路径: 起飞点未记录时(如程序启动时飞机已在空中)使用。
 * 交由飞控自主返航降落, 本函数只监控到落地为止。
 * **仅以 IN_AIR -> 落地 判定结束, 不从 displayMode 推断"已到达"** ——
 * 那正是早期版本的缺陷: 模式一变就宣告到位并降落, 结果落在半路。
 */
bool FlightController::DoGoHomeNative(void) {
  if (GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR) {
    Notify("飞机不在空中, 忽略返航");
    return false;
  }
  if (vehicle_->StartFlightControl()) {
    Notify("返航失败: 获取控制权失败");
    return false;
  }
  if (vehicle_->FlightControlGoHome()) {
    Notify("返航失败: 飞控拒绝返航");
    vehicle_->StopFlightControl();
    return false;
  }
  Notify("飞控原生返航中(自主返航并降落)...");

  // 只监控到落地为止。**绝不**依据显示模式推断"已到达返航点":
  // 旧实现用 WaitDisplayMode(GO_HOME, AUTO_LANDING) 把降落态也当作返航成功,
  // 且循环条件只认 GO_HOME 模式, 于是 0 次循环即退出并原地降落。
  int cycles = 0;
  while (GetStatus() == MAICRO_FLIGHT_STATUS_IN_AIR) {
    if (!worker_.SleepMs(1000)) {
      MAICRO_WARN("native go home monitor interrupted by new cmd");
      vehicle_->StopFlightControl();
      return false;
    }
    if (++cycles > 1800) {
      Notify("原生返航超时, 停止监控");
      vehicle_->StopFlightControl();
      return false;
    }
  }
  vehicle_->StopFlightControl();
  Notify("原生返航完成, 已降落");
  return true;
}

/**
 * 沿机头前/后/左/右平移 moveDistance 米, 保持当前高度。
 *
 * 用机体坐标系(FRU: x 前正 / y 右正 / z 上正)速度闭环。
 * **符号必须与 SetVelocityControlBody() 配套**: 左移 y=-1, 右移 y=+1。
 * 若改用地面坐标系(NEU, y 正为东), 符号含义完全不同, 不可沿用。
 */
bool FlightController::DoMove(FlightCmd cmd) {
  if (GetStatus() != MAICRO_FLIGHT_STATUS_IN_AIR) {
    Notify("请先起飞, 再使用方向按键");
    return false;
  }
  if (conf_.moveDistance <= 0) {
    Notify("平移距离未配置, 请检查 cfg move_distance");
    return false;
  }

  // 机体坐标系: PSDK 头文件 dji_flight_controller.h 明确定义
  //   DJI_FLIGHT_CONTROLLER_HORIZONTAL_BODY_COORDINATE = 1
  //   "Set the x-y of body frame as the horizontal frame (FRU)"
  // FRU = Front-Right-Up, 即 **x 前为正, y 右为正, z 上为正**(航空标准机体系)。
  // 参照 fangxian-M4 用摇杆速度闭环平移。
  //
  // 修正记录(2026-11-17): 原实现 MOVE_LEFT 取 dirY=+1 / MOVE_RIGHT 取 -1,
  // 依据的是一条"真机验证 y 正为机头左侧"的标定注释 —— 该结论与 PSDK 的 FRU
  // 定义直接冲突, 且用户实测确认左右移反了, 故按 FRU 交换符号: 左移 y=-1, 右移 y=+1。
  // 注意: 此处符号必须与 SetVelocityControlBody() 设置的 BODY 坐标系配套;
  // 若将来改用地面坐标系(NEU), y 正为东, 符号含义完全不同, 不可沿用。
  float32_t dirX = 0, dirY = 0;
  const char *dirName = "前进";
  switch (cmd) {
    case FlightCmd::MOVE_FORWARD:
      dirX = 1;
      break;
    case FlightCmd::MOVE_BACKWARD:
      dirX = -1;
      dirName = "后退";
      break;
    case FlightCmd::MOVE_LEFT:
      dirY = -1;  // FRU: y 右为正, 故左移为负
      dirName = "左移";
      break;
    case FlightCmd::MOVE_RIGHT:
      dirY = 1;  // FRU: y 右为正
      dirName = "右移";
      break;
    default:
      return false;
  }

  S_MaicroPosition startPos, currPos;
  if (vehicle_->QueryDronePosition(startPos) ||
      (startPos.latitude == 0 && startPos.longitude == 0)) {
    Notify("平移失败: 无法获取当前位置");
    return false;
  }
  currPos = startPos;

  vehicle_->SetVelocityControlBody();
  MAICRO_INFO("move %s %.1f m: start lat %.8f, lon %.8f", dirName,
              conf_.moveDistance, startPos.latitude, startPos.longitude);
  Notify("%s %.0f m 中...", dirName, conf_.moveDistance);

  const float32_t tolerance = 0.5f;
  bool arrived = false;
  bool ctrlFailed = false;
  int cycles = 0;
  while (cycles++ < 600) {  // 50ms x 600 = 30s 超时
    double traveled = HorizontalDistance(startPos.latitude, startPos.longitude,
                                         currPos.latitude, currPos.longitude);
    float32_t disErr = conf_.moveDistance - (float32_t)traveled;
    if (disErr < tolerance) {
      arrived = true;
      break;
    }
    // 剩余距离作为速度指令, 内部限幅 3 m/s, 接近目标自动减速
    float32_t speed = disErr > 3.0f ? 3.0f : disErr;
    if (vehicle_->FeedVelocityVector(dirX * speed, dirY * speed, 0, 0)) {
      ctrlFailed = true;
      MAICRO_ERROR("move %s: joystick command rejected", dirName);
      break;
    }
    if (!worker_.SleepMs(50)) {
      MAICRO_WARN("move %s interrupted by new cmd", dirName);
      break;
    }
    if (vehicle_->QueryDronePosition(currPos)) break;
  }

  // 连发零速指令悬停刹停
  for (int i = 0; i < 6; ++i) {
    vehicle_->FeedVelocityVector(0, 0, 0, 0);
    worker_.SleepMs(50);
  }

  double finalDist = HorizontalDistance(startPos.latitude, startPos.longitude,
                                        currPos.latitude, currPos.longitude);
  MAICRO_INFO("move %s done: traveled %.2f m, arrived %d", dirName, finalDist,
              (int)arrived);
  if (ctrlFailed) {
    Notify("%s失败: 飞控拒绝摇杆指令", dirName);
    return false;
  }
  if (arrived) {
    Notify("%s完成, 实际 %.1f m", dirName, finalDist);
    return true;
  }
  Notify("%s结束, 实际 %.1f m", dirName, finalDist);
  return false;
}

/**
 * 查询 RTK 是否为固定解。solution 回填原始解状态供回显。
 * 50 = NARROW_INT(窄区固定解, 厘米级)才算 RTK 正常; 其余一律视为非固定解。
 */
bool FlightController::QueryRtkFixed(uint8_t &solution) {
  if (vehicle_->QueryRtkSolution(solution)) {
    return false;
  }
  // 50 = NARROW_INT, RTK 窄区固定解(厘米级), 视为 RTK 正常
  return solution == 50;
}

/**
 * 校验一个位置能否作为返航起飞点。三道门槛:
 *   1) 经纬度绝对值 >= 1e-4 度(约 11m): 无定位时融合位置会收敛到 (0,0)
 *      附近的极小值, 旧判据 "!= 0" 会放行 0.00000015 这类垃圾值
 *   2) 纬度 [-90,90] / 经度 [-180,180]
 *   3) 可见卫星数达配置阈值
 * 记错起飞点意味着让飞机飞向数千公里外或不该降落的地方, 故校验从严。
 */
bool FlightController::IsHomePositionSane(const S_MaicroPosition &pos) {
  // 返航起飞点是"飞回去降落"的目标, 一旦记错就是让飞机飞向数千公里外的
  // 错误坐标或在不该降落的地方降落, 因此校验必须严格。
  //
  // 实测教训(2026-11-17 15:58): rtk solution=0(完全无定位)时 QueryDronePosition
  // 仍返回 lat 0.00000015, lon -0.00000037, alt -20.27 —— 这是"零点附近"的无效坐标,
  // 而旧判据 `latitude != 0 || longitude != 0` 因 0.00000015 不等于 0 而放行,
  // 导致起飞点被记成几内亚湾(0,0)附近的垃圾值。

  // 1) 经纬度必须远离零点: 无定位时融合位置会收敛到 (0,0) 附近的极小值。
  //    取 1e-4 度(约 11m)为下限, 真实起飞点不可能这么接近零点。
  if (fabs(pos.latitude) < 1e-4 || fabs(pos.longitude) < 1e-4) {
    return false;
  }
  // 2) 合法范围: 纬度 [-90,90], 经度 [-180,180], 越界说明是未初始化/错误数据
  if (pos.latitude < -90.0 || pos.latitude > 90.0) return false;
  if (pos.longitude < -180.0 || pos.longitude > 180.0) return false;
  // 3) 卫星数达标: 复用航迹配置的最小卫星数(默认 10), 卫星不足时定位不可信
  if (pos.satelliteNum < conf_.trackMinSatellites) {
    return false;
  }
  return true;
}

/**
 * RTK 返航按键入口。**行为与 DoGoHome 完全一致**(不区分定位源),
 * 保留独立命令仅为兼容既有按钮与 App 协议。
 */
bool FlightController::DoGoHomeRtk(void) {
  // 按使用者要求: 返航**不区分 RTK 与 GPS**, 两个按钮行为完全一致 ——
  // 都是飞回起飞时记录的起飞点, 确认水平到位后再降落。
  // 故本函数只做委托, 不再保留独立的 RTK 专用实现:
  //   - 旧实现要求 QueryRtkFixed() 为真才肯执行, 非固定解直接拒绝返航,
  //     这会让仅有 GPS 定位时"返航"按钮完全不可用;
  //   - 旧实现的到位判据(dist<1.0)与减速区(dist<2.0 时水平速度清零)互相矛盾,
  //     飞机会停在 1~2m 之间既不移动也判不到位, 必然空转到 6 分钟超时。
  // 定位质量现在只在 DoGoHome 内部影响"到位判据松紧"(RTK 1m / GPS 3m),
  // 不再作为能否返航的门槛。
  return DoGoHome();
}

/**
 * 等待进入指定飞行模式, 每 100ms 轮询一次。
 * mode 与 altMode 任一命中即成功(如自动降落有普通与强制两种模式码)。
 * 超时或被新命令打断均返回 false。
 */
bool FlightController::WaitDisplayMode(uint8_t mode, uint8_t altMode,
                                       uint32_t timeoutMs) {
  uint32_t waited = 0;
  while (true) {
    uint8_t cur = GetDisplayMode();
    if (cur == mode || cur == altMode) return true;
    if (waited >= timeoutMs || !worker_.SleepMs(100)) return false;
    waited += 100;
  }
}

/**
 * 监控降落直到落地。每秒查一次融合离地高度:
 * 低于 LANDING_CONFIRM_HEIGHT 时按配置自动确认降落(每 5s 重试一次),
 * 或提示飞手在遥控器上确认(只提示一次, 避免刷屏)。
 * 超时或被新命令打断返回 false —— 此时飞机可能仍在下降, 调用方不应
 * 宣告"降落完成"。
 */
bool FlightController::WaitLanded(uint32_t timeoutS,const std::function<bool()> &observer) {
  uint32_t lastConfirmS = 0;
  uint32_t waitedS = 0;
  bool protectNotified = false;

  while (GetStatus() == MAICRO_FLIGHT_STATUS_IN_AIR) {
    if(observer && !observer())return false;
    float32_t heightFusion = 100;
    vehicle_->QueryDroneHeightFusion(heightFusion);
    if (heightFusion <= LANDING_CONFIRM_HEIGHT) {
      if (conf_.autoConfirmLanding) {
        if (waitedS == 0 || waitedS - lastConfirmS >= 5) {
          MAICRO_INFO("height fusion %.2f m, confirm landing", heightFusion);
          vehicle_->FlightControlConfirmLanding();
          lastConfirmS = waitedS;
        }
      } else if (!protectNotified) {
        Notify("降落保护: 请在遥控器上确认降落");
        protectNotified = true;
      }
    }

    if (!worker_.SleepMs(1000)) {
      MAICRO_WARN("landing monitor interrupted by new cmd");
      return false;
    }
    if (++waitedS > timeoutS) {
      Notify("降落超时, 停止监控");
      return false;
    }
  }
  return true;
}

/**
 * 两点间水平大圆距离(米), Haversine 公式, 地球半径取 6378137m。
 * 入参为度。用于返航到位判定与航迹最近点搜索。
 */
double FlightController::HorizontalDistance(double lat1, double lon1,
                                            double lat2, double lon2) {
  const double R = 6378137.0;
  double rlat1 = lat1 * M_PI / 180.0;
  double rlat2 = lat2 * M_PI / 180.0;
  double dlat = rlat2 - rlat1;
  double dlon = (lon2 - lon1) * M_PI / 180.0;
  double a = sin(dlat / 2) * sin(dlat / 2) +
             cos(rlat1) * cos(rlat2) * sin(dlon / 2) * sin(dlon / 2);
  return 2 * R * atan2(sqrt(a), sqrt(1 - a));
}

/// 查询当前飞行状态(地面未启动/地面已启动/空中)。查询失败时按地面处理。
E_MaicroFlightStatus FlightController::GetStatus(void) {
  E_MaicroFlightStatus status = MAICRO_FLIGHT_STATUS_STOPED;
  vehicle_->QueryDroneStatus(status);
  return status;
}

bool FlightController::ControlLinkAlive() {
  return linkSource_ ? linkSource_->HasControlLink() : true;
}

/// 查询当前飞行模式码(见 E_MaicroDisplayMode)。
uint8_t FlightController::GetDisplayMode(void) {
  uint8_t mode = 0;
  vehicle_->QueryDroneDisplayMode(mode);
  return mode;
}

/**
 * 向 Pilot 浮窗推送提示并记入日志(printf 风格)。
 * 所有面向飞手的状态提示都经此出口, 便于统一加 [FLIGHT] 前缀。
 */
void FlightController::Notify(const std::string &msg) {
  MAICRO_INFO("[FLIGHT] %s", msg.c_str());
  if (notifier_) notifier_(msg.c_str());
}

/**
 * Notify 的 std::string 重载, 供业务模块经 FlightContext 调用 ——
 * 业务层不必为拼一个字符串而引入 varargs。
 */
void FlightController::Notify(const char *fmt, ...) {
  char buf[256];
  va_list args;
  va_start(args, fmt);
  vsnprintf(buf, sizeof(buf), fmt, args);
  va_end(args);
  MAICRO_INFO("[FLIGHT] %s", buf);
  if (notifier_) notifier_(buf);
}

// ==================== 航迹功能 ====================

S_TrackNavigation FlightController::ReadTrackNavigation(bool diagnose) {
  S_TrackNavigation nav;
  nav.telemetryFresh=vehicle_->ReadTelemetry(nav.frame);
  const auto &pos=nav.frame.position;
  nav.positionValid=nav.telemetryFresh && std::isfinite(pos.latitude) &&
    std::isfinite(pos.longitude) && nav.frame.seaLevelAltitudeFresh && std::isfinite(nav.frame.altitude) &&
    std::abs(pos.latitude)<=90 && std::abs(pos.longitude)<=180 &&
    !(std::abs(pos.latitude)<1e-6 && std::abs(pos.longitude)<1e-6);
  nav.fixed=nav.telemetryFresh && nav.frame.rtkSolutionFresh && nav.frame.rtkSolution==50;
  nav.relativeHeightValid=vehicle_->QueryDroneRelativeHeight(nav.relativeHeight)==0 &&
    std::isfinite(nav.relativeHeight);
  vehicle_->QueryNetworkRtkState(nav.networkState);
  if (diagnose) {
    uint8_t raw=0;const auto rawResult=vehicle_->QueryRtkSolution(raw);
    MAICRO_INFO("TRACK_NAV_DIAG source=formation_snapshot frame=%d rtk_fresh=%d solution=%u raw_result=%lld raw_solution=%u satellites=%u position=%d rel_height=%d rtk_age_ms=%u position_age_ms=%u attitude_age_ms=%u mode=%u flight=%u network=%u",
      nav.telemetryFresh?1:0,nav.frame.rtkSolutionFresh?1:0,nav.frame.rtkSolution,
      (long long)rawResult,raw,pos.satelliteNum,nav.positionValid?1:0,
      nav.relativeHeightValid?1:0,nav.frame.rtkAgeMs,nav.frame.positionAgeMs,
      nav.frame.attitudeAgeMs,nav.frame.displayMode,(unsigned)nav.frame.status,nav.networkState);
  }
  return nav;
}

void FlightController::QueryRtkStatus(uint8_t &solution, bool &fixed,
                                      uint16_t &satellites,
                                      uint8_t &networkState) {
  const auto nav=ReadTrackNavigation();
  solution=nav.frame.rtkSolution;fixed=nav.fixed;
  satellites=nav.frame.position.satelliteNum;networkState=nav.networkState;
}

/**
 * 采集当前位姿为一个航点(在 MOP 线程调用, 只做查询与内存写入, 不飞)。
 * 门槛: 存储就绪 -> 位置有效(与准备命令一致，卫星数足够) -> 相对高度可读 ->
 * 云台角度可读。errToken 回填协议错误码供 App 显示具体原因。
 */
int FlightController::RecordTrackPoint(S_TrackPoint &out,
                                       const char **errToken) {
  if (!track_) {
    if (errToken) *errToken = "nostore";
    return -1;
  }

  const auto nav=ReadTrackNavigation(true);
  if (!nav.telemetryFresh) { if(errToken)*errToken="telemetry";return -2; }
  if (!nav.positionValid) { if(errToken)*errToken="pos";return -2; }
  if (!IsHomePositionSane(nav.frame.position)) { if(errToken)*errToken="satellites";return -3; }
  if (!nav.relativeHeightValid) { if(errToken)*errToken="height";return -4; }
  if (!nav.frame.seaLevelAltitudeFresh) { if(errToken)*errToken="msl_height_unavailable";return -4; }
  const auto pos=nav.frame.position;
  const auto sol=nav.frame.rtkSolutionFresh ? nav.frame.rtkSolution : 0;
  const auto relH=nav.relativeHeight;

  S_TrackPoint p;
  memset(&p, 0, sizeof(p));
  p.lat = pos.latitude;
  p.lon = pos.longitude;
  p.absoluteHeight = nav.frame.altitude;
  p.heightReference = TrackHeightReference::SeaLevel;
  p.relH = relH;
  p.satNum = pos.satelliteNum;
  p.rtkSol = sol;
  S_MaicroGimbalAngles ang;
  if (vehicle_->QueryGimbalAngles(ang) == 0) {
    p.gPitch = ang.pitch;
    p.gRoll = ang.roll;
    p.gYaw = ang.yaw;
  }
  float32_t dyaw = 0;
  if (vehicle_->QueryDroneYaw(dyaw) == 0) p.dYaw = dyaw;
  p.tsMs = (int64_t)std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::system_clock::now().time_since_epoch())
               .count();

  int idx = track_->AddPoint(p);
  if (idx < 0) {
    // AddPoint 的负码: -1满 -2位置无效 -3非固定解 -4高度越界
    if (errToken) *errToken = (idx == -1) ? "full" : (idx == -4) ? "height" : (idx == -3) ? "satellites" : "pos";
    return idx;
  }
  out = p;
  out.idx = (uint16_t)idx;
  MAICRO_INFO("track point captured #%d lat %.7f lon %.7f relH %.2f", idx,
              p.lat, p.lon, relH);
  return 0;
}

/**
 * 航迹执行的同步预检(在 MOP 线程调用, 不做任何飞行操作)。
 *
 * 逐项校验: 存储就绪 / 未在执行中 / 飞机在空中 / 航迹可加载且非空 /
 * GPS 位置有效 / 卫星数足够 / 最近点距离不超限 / 起始序号合法。
 * 通过则回填执行计划(名称/起点/总点数/最近距离)。
 *
 * 通过后由 RequestTrackRun 投递执行; **执行线程入口会再复检一次**,
 * 防预检与执行之间的状态变化(TOCTOU)。
 */
int FlightController::PreCheckTrackRun(const std::string &name, int reqStartIdx,
                                       S_TrackRunPlan &plan,
                                       const char **errToken) {
  if (!track_) {
    if (errToken) *errToken = "nostore";
    return -1;
  }
  if (IsTrackRunning()) {
    if (errToken) *errToken = "busy";
    return -2;
  }
  auto nav=ReadTrackNavigation(true);

  S_Track t;
  int lr = track_->LoadTrack(name, t);
  if (lr == -2) {
    if (errToken) *errToken = "notfound";
    return -4;
  }
  if (lr != 0) {
    if (errToken) *errToken = "corrupt";
    return -5;
  }
  if (t.pts.empty()) {
    if (errToken) *errToken = "corrupt";
    return -6;
  }
  const bool appReported=t.pts.front().heightReference==TrackHeightReference::AppReported;
  const bool rtkSimulator=t.pts.front().heightReference==TrackHeightReference::Simulator;
  const bool rtkNative=appReported || rtkSimulator || t.pts.front().heightReference==TrackHeightReference::RtkNative;
  if(rtkNative) {
    VehicleTelemetry raw{};
    if(!(appReported ? vehicle_->ReadAppTelemetry(raw):vehicle_->ReadRtkTelemetry(raw))){if(errToken)*errToken="rtk_absolute_unavailable";return -8;}
    if(!appReported && raw.rtkSimulatorNavigation!=rtkSimulator){if(errToken)*errToken="navigation_source_mismatch";return -8;}
    nav.frame=raw;nav.frame.position=raw.rtkPosition;nav.frame.altitude=raw.rtkPosition.altitude;
    nav.telemetryFresh=nav.positionValid=true;
  }
  if(!nav.telemetryFresh && !conf_.simMode){if(errToken)*errToken="telemetry";return -8;}
  if(nav.frame.status!=MAICRO_FLIGHT_STATUS_IN_AIR){if(errToken)*errToken="notinair";return -3;}
  // Route RTK policy matches upload: fresh status is sufficient, even solution 0.
  // Position, height, distance and fleet-start checks below remain independent.
  if (!conf_.simMode && !TrackRtkStatusConnected(nav.frame)) {
    MAICRO_WARN("TRACK_START_BLOCKED reason=rtk_status_unavailable rtk=%u fresh=%d",
                nav.frame.rtkSolution, nav.frame.rtkSolutionFresh);
    if (errToken) *errToken = "rtk_status_unavailable";
    return -8;
  }
  if (!nav.positionValid) {if(errToken)*errToken="pos";return -10;}
  if (!rtkNative && !IsHomePositionSane(nav.frame.position)) {if(errToken)*errToken="satellites";return -10;}
  const auto cur=nav.frame.position;

  // 求最近点
  int argmin = 0;
  double minDist = 1e18;
  for (size_t i = 0; i < t.pts.size(); ++i) {
    double d = HorizontalDistance(cur.latitude, cur.longitude, t.pts[i].lat,
                                  t.pts[i].lon);
    if (d < minDist) {
      minDist = d;
      argmin = (int)i;
    }
  }
  if (minDist > conf_.maxDistance) {
    MAICRO_WARN("nearest track point %.0f m > max %.0f m, refuse", minDist,
                conf_.maxDistance);
    if (errToken) *errToken = "toofar";
    return -11;
  }

  int start = (reqStartIdx > 0) ? reqStartIdx - 1 : argmin;
  if (name.compare(0, 3, "ud_") == 0) {
    const auto &first = t.pts.front();
    if ((!rtkNative && !nav.relativeHeightValid) || std::abs(rtkNative ? nav.frame.altitude-first.absoluteHeight:nav.relativeHeight-first.relH) > 1.0 ||
        HorizontalDistance(cur.latitude, cur.longitude, first.lat, first.lon) > 1.0) {
      if (errToken) *errToken = "formation_start_changed";
      return -10;
    }
    start = 0;
  }
  if (start < 0 || start >= (int)t.pts.size()) {
    if (errToken) *errToken = "badidx";
    return -12;
  }

  plan.name = name;
  plan.startIdx = start + 1;  // 回显 1-based
  plan.total = (int)t.pts.size();
  plan.nearestDist = minDist;
  MAICRO_INFO("track precheck ok: '%s' total=%d start=%d nearest=%.1fm",
              name.c_str(), plan.total, plan.startIdx, minDist);
  return 0;
}

/**
 * 记录执行计划并投递 TRACK_RUN。清除上一次的中止标志。
 * 名称与起点先存到成员, 因为 PostCmd 只传命令号不带参数。
 */
bool FlightController::RequestTrackRun(const std::string &name,int startIdx,float speed) {
  TrackFlightSettings settings;settings.horizontal=speed;
  return RequestTrackRun(name,startIdx,settings);
}
bool FlightController::RequestTrackRun(const std::string &name,int startIdx,const TrackFlightSettings &settings) {
  if(!settings.Valid() || !trackMission_.ControlReleased())return false;
  const float speed=settings.horizontal;
  {
    std::lock_guard<std::mutex> lk(trackMutex_);
    pendingTrackSettings_=settings;
    pendingName_ = name;
    pendingStartIdx_ = startIdx;pendingReplaySpeed_=speed;trackReplaySpeed_=speed;
    trackName_=name; trackDetail_="queued";
  }
  abortTrack_.store(false);
  trackState_.store((int)TrackState::RUNNING);
  trackIdx_.store(0);
  ++trackGimbalEpoch_;
  trackRunning_.store(true);
  if (!PostCmd(FlightCmd::TRACK_RUN)) {
    trackRunning_.store(false); trackState_.store((int)TrackState::FAILED);
    return false;
  }
  return true;
}

void FlightController::MarkTrackInterrupted() {
  trackMission_.Abort();
  abortTrack_.store(true);
  trackReturnQueued_.store(false);
  if (trackRunning_.exchange(false)) {
    trackState_.store((int)TrackState::ABORTED);
    std::lock_guard<std::mutex> lock(trackMutex_); trackDetail_="interrupted";
  }
}

bool FlightController::ReadGroundHome(GroundTakeoffPoint &out) {
  if(vehicle_->ReadGroundTakeoffPoint(out))return out.valid;
  VehicleTelemetry sample{};
  if(!vehicle_->ReadTelemetry(sample))return false;
  std::lock_guard<std::mutex> lock(homeMutex_);
  out.position=homePos_;out.landingCount=homeLandingCount_;
  out.valid=homePosValid_ && homeEpochKnown_ && homeLandingCount_==sample.landingCount;
  return out.valid;
}
const char *FlightController::RequestTrackReturn(int aircraftId,const TrackFlightSettings &settings) {
  if(aircraftId<1 || aircraftId>3)return "aircraft_id";
  if(!settings.Valid())return "badsettings";
  if(IsTrackRunning())return "busy";
  if(!trackMission_.ControlReleased())return "control_release_unconfirmed";
  const auto nav=ReadTrackNavigation();
  if(!nav.telemetryFresh)return "telemetry";
  if(nav.frame.status!=MAICRO_FLIGHT_STATUS_IN_AIR)return "notinair";
  if(!nav.positionValid)return "pos";
  if(!IsHomePositionSane(nav.frame.position))return "satellites";
  GroundTakeoffPoint home;
  if(!ReadGroundHome(home) || home.landingCount!=nav.frame.landingCount)return "return_no_home";
  if(HorizontalDistance(nav.frame.position.latitude,nav.frame.position.longitude,home.position.latitude,home.position.longitude)>conf_.maxDistance)return "toofar";
  if(!nav.relativeHeightValid || std::max<double>(nav.relativeHeight,aircraftId*10)>500)return "return_height";
  if(trackReturnQueued_.exchange(true))return "busy";
  {std::lock_guard<std::mutex> lock(trackMutex_);
    pendingTrackReturn_={home,settings,aircraftId,nav.frame.altitude,nav.relativeHeight};
    trackDetail_="queued";}
  abortTrack_.store(false);++trackGimbalEpoch_;trackRunning_.store(true);trackState_.store((int)TrackState::RETURNING);
  if(!PostCmd(FlightCmd::TRACK_RETURN)) {
    trackReturnQueued_.store(false);trackRunning_.store(false);trackState_.store((int)TrackState::FAILED);return "stop_pending";
  }
  return nullptr;
}
bool FlightController::RequestTrackStop() {
  AbortTrack("user");
  return PostCmd(FlightCmd::TRACK_STOP);
}

/// 读取航迹执行状态(线程安全), 供 App 轮询 STAT。同时回填当前 RTK 解状态。
void FlightController::GetTrackStatus(S_TrackRunStatus &out) {
  {
    std::lock_guard<std::mutex> lk(trackMutex_);
    out.state = (TrackState)trackState_.load();out.name = trackName_;
    out.curIdx = trackIdx_.load();out.total = trackTotal_.load();out.detail=trackDetail_;out.replaySpeed=trackReplaySpeed_;
  }
  out.runId=trackMission_.TracePage("-",0,0).runId;
  out.navigation=ReadTrackNavigation();
  out.rtkSol=out.navigation.frame.rtkSolution;
  out.mission=trackMission_.Status();
  out.returnReady=out.mission.returnReady;
}

/**
 * 请求中止航迹执行。
 * **不走 PostCmd**: TaskWorker 是单槽, Post 会覆盖未取走的命令,
 * 中止指令可能因此丢失。这里直接置原子标志, 执行循环每步都检查,
 * 保证中止永不丢失。
 */
void FlightController::AbortTrack(const char *reason) {
  abortTrack_.store(true);
  trackMission_.Abort();
  MAICRO_WARN("track abort requested: %s", reason ? reason : "user");
  Notify("航迹中止请求: %s", reason ? reason : "用户");
}

/**
 * 推送一行航迹事件给 App(TRK,EVT,<state>,<cur>,<total>,<name>)。
 * 名称经 EncodeName 转义, 避免逗号或换行破坏单行协议。
 */
void FlightController::PublishTrackEvent(const char *stateName) {
  if (!eventSink_) return;
  S_TrackRunStatus s;
  GetTrackStatus(s);
  char line[256];
  snprintf(line, sizeof(line), "TRK,EVT,%s,%d,%d,%s,%s,%s", stateName, s.curIdx,
           s.total, TrackStore::EncodeName(s.name).c_str(),s.detail.c_str(),s.runId.c_str());
  eventSink_(std::string(line) + "\n");
}

/**
 * 执行航迹: 从最近点(或指定点)起逐点串行飞完剩余航点。
 *
 * 入口复检状态与 RTK(防 TOCTOU), 重新求最近点(位置可能已变)。
 * 逐点飞行中每轮检查中止标志、控制权、遥测有效性与是否已落地;
 * 任一项异常即中止并刹停, **不自动返航** —— 交由飞手决定后续动作。
 * 每点到位后转云台到该点记录的俯仰角(相对角), 再飞下一点。
 */
bool FlightController::DoRunTrack(void) {
  if (abortTrack_.load()) {
    trackRunning_.store(false); trackState_.store((int)TrackState::ABORTED);
    PublishTrackEvent("ABORT"); return false;
  }
  std::string name; int start=1;float speed=0.3f;
  { std::lock_guard<std::mutex> lock(trackMutex_); name=pendingName_; start=pendingStartIdx_;speed=pendingReplaySpeed_; }
  S_Track track;
  if (!track_ || track_->LoadTrack(name,track)!=0 || track.pts.empty()) {
    trackRunning_.store(false); trackState_.store(static_cast<int>(TrackState::FAILED));
    PublishTrackEvent("ERR"); return false;
  }
  TrackFlightSettings settings;{std::lock_guard<std::mutex> lock(trackMutex_);settings=pendingTrackSettings_;}
  const bool result=trackMission_.Run(track,start,settings);
  return result;
}

// ==================== 语音脚本转发(业务实现在 VoiceFlightScript) ====================

const char *FlightController::RequestVoiceFlight(FlightCmd cmd,
    const std::string &request, VoiceFlightStatus &out, bool latest, int aircraftId) {
  // generation 必须由本类分配: 按键 PostCmd 也递增同一个计数,
  // 两边共用才能正确抢占。业务模块只使用不自增。
  //
  // **令牌必须在调用脚本之前就提交**: VoiceFlightScript::Request 内部会
  // worker_.Post(cmd, generation) 把命令放行给飞行执行线程, 而 Execute()
  // 开头要校验 worker_.ExecutingToken() == voiceGeneration_。
  // 若等 Request 返回后才写 voiceGeneration_, 执行线程可能已经取走命令并
  // 看到旧令牌, 于是静默 return —— 表现为只发 PREPARING 事件却永远不执行
  // (2026-11-23 M4E 实测: voice accepted generation=13 之后无 flight cmd start)。
  // 原实现整段在同一把 voiceMutex_ 内, 拆分成两个类后该原子性一度丢失。
  // 这里先占号, 失败再回滚, 保证"令牌先立, 命令后放"。
  // Keep reservation, module preflight/post, and rollback under ONE lock.
  // Otherwise a widget can publish a newer token between reservation and post,
  // after which the older voice request would overwrite its pending command.
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if (safetyStopPending_ && cmd != FlightCmd::VOICE_STOP) return "stop_pending";
  const uint64_t previous = voiceGeneration_;
  const uint64_t generation = ++voiceGeneration_;
  bool posted = false;
  const char *err = voiceScript_.Request(static_cast<int>(cmd), request, out,
                                         latest, generation, aircraftId, &posted);
  if (!err && posted) {follow_.Cancel();box_.Cancel();MarkTrackInterrupted();}
  if (err || !posted) {
    // 回滚: 仅当期间没有别的按键/语音推进过令牌时才退回, 否则会误抹新令牌。
    if (voiceGeneration_ == generation) {
      voiceGeneration_ = previous;
    }
  }
  if (!err && cmd == FlightCmd::VOICE_STOP && out.stage == VoiceFlightStage::HOLDING)
    safetyStopPending_ = true;
  return err;
}

/// 读取语音脚本状态(转发到 VoiceFlightScript, 业务实现不在本类)。
VoiceFlightStatus FlightController::GetVoiceFlightStatus() {
  return voiceScript_.Status();
}

/// 语音阶段的可读名(转发到 VoiceFlightScript::StageName)。
const char *FlightController::VoiceStageName(VoiceFlightStage stage) {
  return VoiceFlightScript::StageName(stage);
}

const char *FlightController::RequestVisualFollow(uint64_t epoch,uint64_t id,const FollowSettings&settings) {
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if(safetyStopPending_)return "stop_pending";
  if(IsTrackRunning())return "busy";
  if(const char*error=follow_.Reserve(epoch,id,settings))return error;
  followBusy_=true;box_.Cancel();trackMission_.Abort();MarkTrackInterrupted();++voiceGeneration_;++trackGimbalEpoch_;
  voiceScript_.MarkInterrupted("VISUAL_FOLLOW");worker_.Post((int)FlightCmd::VISUAL_FOLLOW,voiceGeneration_);
  return nullptr;
}
const char *FlightController::RequestVisualFollowAuto(const AutoFollowRequest&request,const FollowSettings&settings){
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if(safetyStopPending_)return "stop_pending";
  if(IsTrackRunning())return "busy";
  if(const char*error=follow_.ReserveAuto(request,settings))return error;
  followBusy_=true;trackMission_.Abort();MarkTrackInterrupted();++voiceGeneration_;++trackGimbalEpoch_;
  voiceScript_.MarkInterrupted("VISUAL_FOLLOW_AUTO");worker_.Post((int)FlightCmd::VISUAL_FOLLOW,voiceGeneration_);
  MAICRO_INFO("VISUAL_FOLLOW_V1 auto_queued epoch=%llu id=%llu speed=%.2f goal=%.3f",
              (unsigned long long)request.epoch,(unsigned long long)request.preferredId,
              settings.speed,settings.heightFraction);
  return nullptr;
}
const char *FlightController::RequestVisualRecon(const ReconRequest&request,const FollowSettings&settings){
  std::lock_guard<std::mutex>lock(voiceMutex_);
  if(safetyStopPending_)return "stop_pending";
  if(IsTrackRunning())return "busy";
  if(const char*error=follow_.ReserveRecon(request,settings))return error;
  followBusy_=true;box_.Cancel();trackMission_.Abort();MarkTrackInterrupted();++voiceGeneration_;++trackGimbalEpoch_;
  voiceScript_.MarkInterrupted("VOICE_RECON_V1");worker_.Post((int)FlightCmd::VISUAL_FOLLOW,voiceGeneration_);
  MAICRO_INFO("VOICE_RECON_V1 queued heading=%.1f speed=%.2f goal=%.3f",request.heading,settings.speed,settings.heightFraction);
  return nullptr;
}
bool FlightController::RequestVisualFollowStop(){
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if(!followBusy_)return true;
  if(safetyStopPending_)return false;
  follow_.Cancel();++voiceGeneration_;++trackGimbalEpoch_;
  worker_.Post((int)FlightCmd::VISUAL_FOLLOW_STOP,voiceGeneration_);return true;
}
// 找箱拍照全流程请求: 与 RequestVisualRecon 同构 —— 同步预检(Reserve)通过后
// 才抢占令牌并投递 BOX_MISSION。检测流的启动/状态回调由 VisionFollowBridge 提供。
const char *FlightController::RequestBoxSearch(const BoxSearchSettings&settings,
                                               std::function<void()> beginDetection,
                                               std::function<int()> detectionState){
  std::lock_guard<std::mutex>lock(voiceMutex_);
  if(safetyStopPending_)return "stop_pending";
  if(IsTrackRunning()||IsVisualFollowing()||IsBoxSearching())return "busy";
  if(const char*error=box_.Reserve(settings,std::move(beginDetection),std::move(detectionState)))return error;
  boxBusy_=true;follow_.Cancel();trackMission_.Abort();MarkTrackInterrupted();++voiceGeneration_;++trackGimbalEpoch_;
  voiceScript_.MarkInterrupted("BOX_MISSION");worker_.Post((int)FlightCmd::BOX_MISSION,voiceGeneration_);
  MAICRO_INFO("BOX_MISSION_V1 queued heading=%.1f limit=%.1f speed=%.2f",settings.heading,settings.limitM,settings.speed);
  return nullptr;
}
bool FlightController::ConfirmBoxSearch(){
  std::lock_guard<std::mutex>lock(voiceMutex_);
  if(!boxBusy_||box_.Status().state!="WAIT_CONFIRM")return false;
  box_.Confirm();
  MAICRO_INFO("BOX_MISSION_V1 operator confirmed, proceeding to approach");
  return true;
}
bool FlightController::PauseBoxSearch(){
  std::lock_guard<std::mutex>lock(voiceMutex_);
  if(!boxBusy_)return false;
  if(!box_.Pause())return false;
  MAICRO_INFO("BOX_MISSION_V1 pause requested");
  return true;
}
bool FlightController::ResumeBoxSearch(){
  std::lock_guard<std::mutex>lock(voiceMutex_);
  if(!boxBusy_)return false;
  if(!box_.Resume())return false;
  MAICRO_INFO("BOX_MISSION_V1 resume requested");
  return true;
}
bool FlightController::RequestBoxSearchStop(){
  std::lock_guard<std::mutex> lock(voiceMutex_);
  if(!boxBusy_)return true;
  if(safetyStopPending_)return false;
  box_.Cancel();++voiceGeneration_;++trackGimbalEpoch_;
  // 复用 VISUAL_FOLLOW_STOP 空命令收尾: Execute 开头会清 boxBusy_ 并上报 STOPPED。
  worker_.Post((int)FlightCmd::VISUAL_FOLLOW_STOP,voiceGeneration_);return true;
}
}  // namespace maicro
