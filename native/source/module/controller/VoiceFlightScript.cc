#include "VoiceFlightScript.h"

#include "FlightController.h"  // 仅取 FlightCmd 枚举值
#include "FleetReference.h"

#include <algorithm>
#include <cmath>
#include <limits>

#include "MaicroLogger.inl"

namespace maicro {
namespace {
using Stage = VoiceFlightStage;
using Clock = std::chrono::steady_clock;

// ==================== 业务参数(只属于语音脚本) ====================
// 这些常量原先散落在 FlightController 的实现里, 现全部收敛到本业务模块。
// 硬件层与 FlightController 都不认识它们。
constexpr double kPi = 3.14159265358979323846;
constexpr double kEarthRadiusM = 6371000.0;
constexpr double kHeightToleranceM = 0.18;
constexpr double kPositionToleranceM = 0.55;
constexpr double kVerticalHoverRadiusM = 1.0;
// 固定场地的出发坐标、航向与统一高度在 FleetReference.h 中定义。
// "各无人机准备"保持距地面起飞点高1m、速度1.5m/s的原逻辑。
constexpr float kPrepareSpeedMps = 1.5f;
constexpr float kAscentSpeedMps = 5.0f;
constexpr float kDepartureSpeedMps = 4.0f;
constexpr double kFormationSpeedMps = 1.0;
constexpr double kFormationArriveM = 0.22;
constexpr double kFormationCorridorM = 0.60;
constexpr double kFormationStartM = 0.45;
constexpr double kFormationMinRelativeHeightM = 1.5;

// 脚本命令码: 直接取自 FlightCmd 的枚举值, 不硬编码数字 ——
// 硬编码会在枚举顺序变动时静默错位(实测 VOICE_PREPARE=11 而非 12),
// 把"准备"当成"升高"执行会让飞机做出错误动作。
constexpr int CMD_PREPARE = static_cast<int>(FlightCmd::VOICE_PREPARE);
constexpr int CMD_ASCEND = static_cast<int>(FlightCmd::VOICE_ASCEND);
constexpr int CMD_DEPART = static_cast<int>(FlightCmd::VOICE_DEPART);
constexpr int CMD_FRONT = static_cast<int>(FlightCmd::VOICE_FORM_FRONT);
constexpr int CMD_VERTICAL = static_cast<int>(FlightCmd::VOICE_FORM_VERTICAL);
constexpr int CMD_ORIGIN = static_cast<int>(FlightCmd::VOICE_FORM_ORIGIN);
constexpr int CMD_STOP = static_cast<int>(FlightCmd::VOICE_STOP);

bool IsFormation(int cmd) {
  return cmd == CMD_FRONT || cmd == CMD_VERTICAL || cmd == CMD_ORIGIN;
}
formation::Pose TargetPose(int cmd) {
  return cmd == CMD_FRONT ? formation::Pose::FRONT :
         cmd == CMD_VERTICAL ? formation::Pose::VERTICAL : formation::Pose::ORIGIN;
}

const char *CmdLabel(int cmd) {
  switch (cmd) {
    case CMD_PREPARE: return "VOICE_PREPARE";
    case CMD_ASCEND: return "VOICE_ASCEND";
    case CMD_DEPART: return "VOICE_DEPART";
    case CMD_FRONT: return "VOICE_FORM_FRONT";
    case CMD_VERTICAL: return "VOICE_FORM_VERTICAL";
    case CMD_ORIGIN: return "VOICE_FORM_ORIGIN";
    case CMD_STOP: return "VOICE_STOP";
    default: return "VOICE_UNKNOWN";
  }
}

bool Moving(Stage stage) {
  return stage == Stage::PREPARING || stage == Stage::ASCENDING ||
         stage == Stage::DEPARTING || stage == Stage::FORMING || stage == Stage::HOLDING;
}

bool IsWellFormed(const VehicleTelemetry &sample) {
  return std::isfinite(sample.altitude) && std::isfinite(sample.yawDeg) &&
         std::isfinite(sample.position.latitude) &&
         std::isfinite(sample.position.longitude);
}

void HorizontalOffset(const S_MaicroPosition &origin,
                      const S_MaicroPosition &position, double &north,
                      double &east) {
  const double radians = kPi / 180.0;
  north = (position.latitude - origin.latitude) * radians * kEarthRadiusM;
  const double deltaLon = std::remainder(position.longitude - origin.longitude, 360.0);
  east = deltaLon * radians * kEarthRadiusM * std::cos(origin.latitude * radians);
}
// Quality is observational only. Bound logging so it cannot slow the 20Hz
// movement loop. The existing PREPARE telemetry validity and operator controls
// remain the boundary; stale/raw RTK never supplies navigation coordinates.
void LogFleetQuality(const VehicleTelemetry &s) {
  static std::mutex logMutex;
  static Clock::time_point last{};
  std::lock_guard<std::mutex> lock(logMutex);
  const auto now=Clock::now();
  if (last!=Clock::time_point{} && now-last<std::chrono::seconds(1)) return;
  last=now;
  MAICRO_INFO("FLEET_FUSED_NAV_V2 warning_only=1 source=POSITION_FUSED rtk_solution=%u rtk_fresh=%d rtk_age_ms=%u position_age_ms=%u yaw_error=%.2f lat=%.9f lon=%.9f ellipsoid=%.3f",
    static_cast<unsigned>(s.rtkSolution),s.rtkSolutionFresh?1:0,s.rtkAgeMs,s.positionAgeMs,
    std::remainder(fleet::kHeading-s.yawDeg,360.0),s.position.latitude,s.position.longitude,s.position.altitude);
}
// Relative/home-point height is diagnostic only. Movement keeps using the
// unchanged WGS84 fused position and fixed formation targets.
void LogFormationHeightWarning(const char *phase,int64_t rc,double height,double finalHeight) {
  static std::mutex logMutex;
  static Clock::time_point last{};
  static std::string lastPhase;
  std::lock_guard<std::mutex> lock(logMutex);
  const auto now=Clock::now();
  if (lastPhase==phase && last!=Clock::time_point{} && now-last<std::chrono::seconds(1)) return;
  last=now;lastPhase=phase;
  MAICRO_WARN("FORMATION_HEIGHT_WARN_ONLY_V1 warning_only=1 phase=%s relative_rc=%lld current_relative_m=%.3f predicted_final_m=%.3f fixed_targets_unchanged=1",
    phase,static_cast<long long>(rc),height,finalHeight);
}
}  // namespace

VoiceFlightScript::VoiceFlightScript() {}
VoiceFlightScript::~VoiceFlightScript() {}

/// 阶段的可读名, 用于事件推送与日志。
const char *VoiceFlightScript::StageName(Stage stage) {
  switch (stage) {
    case Stage::IDLE: return "IDLE";
    case Stage::PREPARING: return "PREPARING";
    case Stage::PREPARED: return "PREPARED";
    case Stage::ASCENDING: return "ASCENDING";
    case Stage::READY: return "READY";
    case Stage::DEPARTING: return "DEPARTING";
    case Stage::FORMING: return "FORMING";
    case Stage::HOLDING: return "HOLDING";
    case Stage::HELD: return "HELD";
    case Stage::COMPLETE: return "COMPLETE";
    case Stage::FAILED: return "FAILED";
  }
  return "FAILED";
}

/**
 * 推送一行脚本状态事件(TRK,VOICE_EVT,VOICE2,<stage>,<request>,<detail>)。
 * 只做入队, 不在此调用 SDK 或网络接口 —— 本函数可能在飞行执行线程被调。
 */
void VoiceFlightScript::Publish(const VoiceFlightStatus &status) {
  if (!eventSink_ || status.request.empty()) return;
  // Queue-only event sink: no SDK/network call from the flight worker.
  eventSink_(std::string("TRK,VOICE_EVT,VOICE2,") + StageName(status.stage) +
             "," + status.request + "," + status.detail + "\n");
}

/**
 * 被新指令抢占时由 FlightController 调用: 把进行中的阶段标记为 FAILED
 * 并推送事件。已完成/已失败/空闲状态不动, 避免覆盖终态。
 */
void VoiceFlightScript::MarkInterrupted(const char *cause) {
  std::lock_guard<std::mutex> lock(mutex_);
  MAICRO_INFO("VOICE_FORMATION_RESUME_V1 paused by=%s stage=%s frame=%d "
              "role=%d transition=%s next_leg=%u",
              cause, StageName(status_.stage), formationFrameValid_ ? 1 : 0,
              formationRole_, CmdLabel(formationTransition_),
              static_cast<unsigned>(formationNextLeg_+1));
  if (status_.stage != Stage::IDLE && status_.stage != Stage::COMPLETE &&
      status_.stage != Stage::FAILED) {
    status_.stage = Stage::FAILED;
    status_.detail = "interrupted";
    command_ = 0;
    Publish(status_);
  }
}

/**
 * 读取脚本状态(MOP 线程)。
 * 处于 PREPARED/READY 等待态时顺带查一次遥测: 若已落地或落地计数变化,
 * 就地把状态降级为 FAILED(landed) —— 飞机都落地了, 等待态没有意义。
 */
VoiceFlightStatus VoiceFlightScript::Status() {
  std::lock_guard<std::mutex> lock(mutex_);
  if (status_.stage == Stage::PREPARED || status_.stage == Stage::READY) {
    VehicleTelemetry sample{};
    if (ctx_->Vehicle()->ReadTelemetry(sample) &&
        (sample.landingCount != roundLandings_ ||
         sample.status != MAICRO_FLIGHT_STATUS_IN_AIR)) {
      status_.stage = Stage::FAILED;
      status_.detail = "landed";
    }
  }
  return status_;
}

/**
 * 受理一条脚本请求(MOP 线程, 只校验与投递, 不阻塞)。
 *
 * 幂等: 同 request 同命令直接回当前状态; 同 request 不同命令回 badrequest。
 * latest 模式可抢占并去重最近 64 条 request; 非 latest 模式忙则拒绝。
 * 逐阶段前置条件: 准备须在地面, 升高须已准备, 出发须已升高;
 * 非准备阶段还须在空中、落地计数未变。
 * generation 由 FlightController 分配, 本模块只使用不自增。
 */
const char *VoiceFlightScript::Request(int cmd, const std::string &request,
                                       VoiceFlightStatus &out, bool latest,
                                       uint64_t generation, int aircraftId, bool *didPost) {
  std::lock_guard<std::mutex> lock(mutex_);
  if (didPost) *didPost = false;
  if (request == status_.request && !request.empty()) {
    if (cmd != command_) return "badrequest";
    if (IsFormation(cmd) && aircraftId == 0 &&
        formationRole_ >= 1 && formationRole_ <= 3) {
      aircraftId = formationRole_;
    }
    if ((IsFormation(cmd) || cmd==CMD_DEPART) && formationRole_ != aircraftId) return "formation_role";
    out = status_;
    return nullptr;
  }
  if (latest && std::find(recentRequests_.begin(), recentRequests_.end(),
                          request) != recentRequests_.end()) return "superseded";
  // STOP bypasses busy, sequence, location and RTK gates. It first publishes
  // a NEW generation and overwrites the pending slot; the old script cannot
  // resume. Only a real SDK brake success produces HELD, never a timeout.
  if (cmd == CMD_STOP) {
    if (!ctx_->Vehicle() || !ctx_->Vehicle()->IsFlightCtrlReady()) return "flightctrl";
    generation_ = generation;
    command_ = cmd;
    status_ = {Stage::HOLDING,request,"-"};
    RememberRequest(request);
    ctx_->Worker().Post(cmd,generation);
    if (didPost) *didPost = true;
    out = status_;
    Publish(out);
    return nullptr;
  }
  if (!latest && Moving(status_.stage)) return "busy";
  if (!ctx_->Vehicle() || !ctx_->Vehicle()->IsFlightCtrlReady()) return "flightctrl";

  VehicleTelemetry sample{};
  if (!ctx_->Vehicle()->ReadTelemetry(sample) || !IsWellFormed(sample) ||
      !ctx_->IsPositionSane(sample.position)) return "telemetry";
  // A new physical flight needs a new frame; a command interruption does not.
  if (formationFrameValid_ &&
      sample.landingCount != formationFrame_.landingCount) {
    formationFrameValid_ = false;
    formationRole_ = 0;
    formationPose_ = formation::Pose::ORIGIN;
    formationTransition_ = 0;
    formationPlan_ = {};
    formationNextLeg_ = 0;
  }

  // Formation never uses latest-command replacement: a second leg/formation
  // must not start from the middle of an unfinished leg. RC/button return or
  // landing still interrupt through FlightController::PostCmd.
  if (status_.stage == Stage::FORMING) return "formation_busy";
  const bool forming = IsFormation(cmd);
  int nextRole = formationRole_;
  formation::Plan nextPlan{};
  std::size_t nextLeg = 0;
  if (cmd == CMD_DEPART) {
    if (!fleet::Role(aircraftId) || (formationRole_ && formationRole_!=aircraftId))
      return "formation_role";
    if (const char *error=DepartureHealth(sample,sample.landingCount)) return error;
    const auto at=fleet::Offset(fleet::NavigationPosition(sample));
    if (std::hypot(at.forward,at.right)>50 || std::abs(at.up)>30)
      MAICRO_WARN("FLEET_FUSED_NAV_V2 warning_only site_distance=%.2f height=%.2f preset_endpoints_unchanged=1",
        std::hypot(at.forward,at.right),at.up);
    nextRole=aircraftId;
    if (formationFrameValid_) {
      if (formationTransition_ || formationPose_!=formation::Pose::ORIGIN)
        return "formation_sequence";
      if (formation::Length(formation::Sub(at,fleet::Slot(aircraftId)))<=kFormationStartM) {
        command_=cmd;generation_=generation;
        status_={Stage::COMPLETE,request,"already_there"};
        RememberRequest(request);out=status_;Publish(out);return nullptr;
      }
    }
  }
  if (forming) {
    if (aircraftId == 0 && formationRole_ >= 1 && formationRole_ <= 3) {
      aircraftId = formationRole_;
    }
    if (aircraftId < 1 || aircraftId > 3) return "formation_role";
    if (formationRole_ != 0 && formationRole_ != aircraftId) return "formation_role";
    if (!formationFrameValid_) return "formation_need_depart";
    if (const char *error = FormationHealth(sample)) return error;
    nextRole = aircraftId;
    const auto target = TargetPose(cmd);
    if (!formationTransition_ && target == formationPose_) {
      if (formation::Length(formation::Sub(FormationOffset(sample),
              formation::Position(nextRole, formationPose_))) > kFormationStartM)
        return "formation_start";
      // Idempotent for repeated ASR results AND a newly spoken identical
      // keyword. Keep the fixed anchor: never add another relative 5 metres.
      formationRole_ = nextRole;
      command_ = cmd;
      generation_ = generation;
      status_ = {Stage::COMPLETE, request, "already_there"};
      RememberRequest(request);
      out = status_;
      Publish(out);
      return nullptr;
    }
    if (const char *error = FormationPlanFromCurrent(sample, cmd, nextRole,
                                                    nextPlan, nextLeg)) return error;
  }

  Stage next;
  switch (cmd) {
    case CMD_PREPARE:
      if (sample.status != MAICRO_FLIGHT_STATUS_STOPED) return "ground";
      next = Stage::PREPARING;
      break;
    case CMD_ASCEND:
      if (!latest && status_.stage == Stage::READY) return "already_ascended";
      if (!latest && status_.stage != Stage::PREPARED) return "need_prepare";
      next = Stage::ASCENDING;
      break;
    case CMD_DEPART:
      if (!latest && status_.stage == Stage::COMPLETE) return "already_departed";
      if (!latest && status_.stage != Stage::READY) return "need_ascend";
      next = Stage::DEPARTING;
      break;
    case CMD_FRONT:
    case CMD_VERTICAL:
    case CMD_ORIGIN:
      next = Stage::FORMING;
      break;
    default:
      return "badcmd";
  }
  if (cmd != CMD_PREPARE) {
    if (sample.status != MAICRO_FLIGHT_STATUS_IN_AIR ||
        (!latest && sample.landingCount != roundLandings_)) return "landed";
  }

  // generation 由 FlightController 统一分配(按键 PostCmd 也递增同一个计数),
  // 本模块只使用不自增, 否则两套令牌会错位导致抢占失效。
  //
  // **状态必须先落定, 再放行命令**: Post/PostIfIdle 一旦成功, 飞行执行线程
  // 随时可能进入 Execute(), 而它要校验 generation_ / command_ / status_.stage。
  // 若先 Post 后赋值, 执行线程会看到上一轮的旧值而静默 return, 表现为
  // 只发 PREPARING 却永不执行(2026-11-23 M4E 实测)。
  // PostIfIdle 失败(busy)时不能留下已改的状态, 故先暂存旧值以便回滚。
  const uint64_t prevGeneration = generation_;
  const uint32_t prevLandings = roundLandings_;
  const int prevCommand = command_;
  const VoiceFlightStatus prevStatus = status_;

  generation_ = generation;
  roundLandings_ = sample.landingCount;
  command_ = cmd;
  status_ = {next, request, "-"};

  bool posted = false;
  if (latest) {
    ctx_->Worker().Post(cmd, generation);
    posted = true;
    RememberRequest(request);
  } else {
    posted = ctx_->Worker().PostIfIdle(cmd, generation);
  }
  if (!posted) {
    generation_ = prevGeneration;
    roundLandings_ = prevLandings;
    command_ = prevCommand;
    status_ = prevStatus;
    return "busy";
  }
  if (didPost) *didPost = true;
  if (forming) {
    formationRole_ = nextRole;
    formationTransition_ = cmd;
    formationPlan_ = nextPlan;
    formationNextLeg_ = nextLeg;
  } else if (cmd == CMD_DEPART) {
    formationRole_=nextRole;
    formationFrameValid_=false;
    formationTransition_=0;
    formationPlan_={};formationNextLeg_=0;
  } else if (cmd == CMD_PREPARE) {
    formationRole_ = 0;
    formationPose_ = formation::Pose::ORIGIN;
    formationTransition_ = 0;
    formationPlan_ = {};
    formationNextLeg_ = 0;
    formationFrameValid_ = false;
  }
  MAICRO_INFO("voice accepted id=%s command=%s generation=%llu latest=%d",
              request.c_str(), CmdLabel(cmd), (unsigned long long)generation, latest ? 1 : 0);
  out = status_;
  Publish(out);
  return nullptr;
}

void VoiceFlightScript::RememberRequest(const std::string &request) {
  recentRequests_.push_back(request);
  if (recentRequests_.size() > 64) recentRequests_.pop_front();
}

/**
 * 执行脚本(共享飞行执行线程)。
 *
 * 先校验令牌与阶段, 取出 request 与落地计数后释放锁再执行 ——
 * 执行期间不持锁, 否则 MOP 线程查状态会被阻塞。
 * 执行完按命令类型置终态(准备->PREPARED, 升高->READY, 出发->COMPLETE),
 * 若期间 request 已变或阶段已非进行中则不覆盖(说明已被抢占)。
 */
void VoiceFlightScript::Execute(int cmd) {
  std::string request;
  uint32_t landings;
  {
    std::lock_guard<std::mutex> lock(mutex_);
    if (ctx_->Worker().ExecutingToken() != generation_ ||
        command_ != cmd || !Moving(status_.stage)) return;
    request = status_.request;
    landings = roundLandings_;
  }

  MAICRO_INFO("voice executing id=%s command=%s", request.c_str(), CmdLabel(cmd));
  const char *failure = cmd == CMD_STOP ? RunStop() :
      IsFormation(cmd) ? RunFormation(cmd, landings) : Run(cmd, landings);
  Stage complete = Stage::COMPLETE;
  if (cmd == CMD_PREPARE) complete = Stage::PREPARED;
  if (cmd == CMD_ASCEND) complete = Stage::READY;
  if (cmd == CMD_STOP) complete = Stage::HELD;
  {
    std::lock_guard<std::mutex> lock(mutex_);
    if (request != status_.request || !Moving(status_.stage)) return;
    status_.stage = failure ? Stage::FAILED : complete;
    status_.detail = failure ? failure : "-";
    if (IsFormation(cmd)) {
      if (!failure) {
        formationPose_ = TargetPose(cmd);
        formationTransition_ = 0;
        formationPlan_ = {};
        formationNextLeg_ = 0;
      } else {
        MAICRO_INFO("VOICE_FORMATION_RESUME_V1 paused command=%s reason=%s "
                    "next_leg=%u; repeat keyword to resume",
                    CmdLabel(cmd), failure, static_cast<unsigned>(formationNextLeg_+1));
      }
    } else if (!failure && cmd == CMD_DEPART) {
      formationFrame_=fleet::Frame(formationRole_,landings);
      formationFrameValid_=true;
      formationPose_=formation::Pose::ORIGIN;
      MAICRO_INFO("FLEET_FIXED_REFERENCE_V1 role=%d yaw=33.0 slot_lat=%.9f slot_lon=%.9f ellipsoid=%.3f ground_relative=7.0",
        formationRole_,formationFrame_.position.latitude,
        formationFrame_.position.longitude,formationFrame_.altitude);
    }
    Publish(status_);
  }
  if (failure) {
    ctx_->Notify(std::string("语音脚本 ") + CmdLabel(cmd) + " 失败：" + failure);
  } else if (complete == Stage::HELD) {
    ctx_->Notify("停止：旧动作已撤销，飞控已受理原地悬停请求");
  } else if (complete == Stage::PREPARED) {
    ctx_->Notify("语音准备完成，距起飞点高 1 m");
  } else if (complete == Stage::READY) {
    ctx_->Notify("本机升高完成，等待出发");
  } else if (IsFormation(cmd)) {
    ctx_->Notify("变阵分段到位；共用33度航向、固定出发点与高度基准");
  } else {
    ctx_->Notify("语音出发完成，已到位悬停");
  }
}

/**
 * 脚本主体: 取控制权 -> 按命令执行动作 -> 释放控制权。
 *
 * 准备阶段复用飞控的自动起飞原语(不续爬), 完成后直接进入闭环爬升;
 * 升高/出发阶段自行取控制权。出发先转至33度，再进入固定场地的
 * 斜爬和平飞终点；共用RTK地面基准以上7米，不以本机实际高度重新归零。
 *
 * **释放控制权前先比对失控计数**: 若期间控制权已被抢走, 不去释放
 * 别人持有的控制权。
 */
const char *VoiceFlightScript::Run(int cmd, uint32_t landings) {
  VehicleBase *vehicle = ctx_->Vehicle();
  if (!vehicle->IsFlightCtrlReady()) return "flightctrl";
  if (ctx_->Worker().HasPending()) return "interrupted";

  VehicleTelemetry origin{};
  if (!vehicle->ReadTelemetry(origin) || !IsWellFormed(origin) ||
      !ctx_->IsPositionSane(origin.position)) return "telemetry";
  if (origin.landingCount != landings) return "landed";
  // displayMode is diagnostic information. Actual SDK control acquisition,
  // command results and ownership-loss callbacks decide whether we can fly.
  // A local 6/17 whitelist rejected valid simulator/aircraft states after takeoff.
  MAICRO_INFO("VOICE_MODE_COMPAT_V1 command=%s display_mode=%u flight_status=%u",
              CmdLabel(cmd), static_cast<unsigned>(origin.displayMode),
              static_cast<unsigned>(origin.status));

  const auto controlLossCount = vehicle->ControlLossCount();
  bool acquired = false;
  const char *result = nullptr;
  if (cmd == CMD_PREPARE) {
    if (origin.status != MAICRO_FLIGHT_STATUS_STOPED) return "ground";
    if (!ctx_->Takeoff(&acquired, false)) {
      result = "takeoff";
    }
  } else {
    if (origin.status != MAICRO_FLIGHT_STATUS_IN_AIR) return "landed";
    acquired = vehicle->StartFlightControl() == 0;
    if (!acquired) result = "authority";
  }

  if (!result) {
    if (cmd == CMD_DEPART) {
      result = RunDeparture(landings, controlLossCount);
    } else {
      // 准备/升高都只走 1m: 准备 1.5m/s 保持原样, 号码口令的升高用 5m/s 上限
      const float speed = cmd == CMD_ASCEND ? kAscentSpeedMps : kPrepareSpeedMps;
      result = Move(origin, 0.0, 0.0, 1.0, speed, controlLossCount);
    }
  }

  if (acquired && vehicle->ControlLossCount() == controlLossCount) {
    const bool released = vehicle->StopFlightControl() == 0;
    if (!released && !result) result = "release";
  }
  return result;
}

/**
 * 位置闭环移动: 朝目标偏移量(北/东/上, 米)飞, 到位后刹停悬停。
 *
 * 每轮(50ms)检查: 有无新命令抢占 / 控制权是否被抢走 / 遥测是否有效 /
 * 是否已落地。异常时中止, 仍持有控制权且在空中时发送零速。
 * 纯垂直移动时额外监控水平漂移, 超 1m 判 drift 中止。
 *
 * 速度按剩余距离比例收敛; 快速爬升段用请求上限而非固定 0.9 增益,
 * 过冲回修仍用慢速, 避免命令 -5m/s 那样的急降。
 * passThrough=true 时到位不刹停不停留, 用于两段航路的平滑交接。
 */
const char *VoiceFlightScript::Move(const VehicleTelemetry &origin,
                                    double north, double east, double up,
                                    float32_t speed, uint32_t controlLossCount,
                                    bool passThrough) {
  VehicleBase *vehicle = ctx_->Vehicle();
  if (speed <= 0.0f) return "speed";
  if (vehicle->ControlLossCount() != controlLossCount) return "authority";
  if (vehicle->SetVelocityControlGround()) {
    MAICRO_WARN("VOICE_MODE_DIAG_V1 where=move_frame_setup_failed");
    return "mode";
  }

  const bool verticalOnly = north == 0.0 && east == 0.0;
  const auto deadline = Clock::now() + std::chrono::seconds(
      15 + static_cast<int>(std::ceil(std::hypot(std::hypot(north, east), up) / speed)));
  Clock::time_point settled{};
  const char *failure = "timeout";
  bool sentMotion = false;
  while (Clock::now() < deadline) {
    if (ctx_->Worker().HasPending()) { failure = "interrupted"; break; }
    if (vehicle->ControlLossCount() != controlLossCount) { failure = "authority"; break; }
    VehicleTelemetry sample{};
    if (!vehicle->ReadTelemetry(sample) || !IsWellFormed(sample) ||
        !ctx_->IsPositionSane(sample.position)) { failure = "telemetry"; break; }
    if (sample.landingCount != origin.landingCount || sample.status != MAICRO_FLIGHT_STATUS_IN_AIR) {
      failure = "landed";
      break;
    }
    double offsetN, offsetE;
    HorizontalOffset(origin.position, sample.position, offsetN, offsetE);
    const double errorN = north - offsetN;
    const double errorE = east - offsetE;
    const double errorUp = origin.altitude + up - sample.altitude;
    const double horizontalError = std::hypot(errorN, errorE);
    if (verticalOnly && horizontalError > kVerticalHoverRadiusM) {
      failure = "drift";
      break;
    }

    if ((verticalOnly || horizontalError <= kPositionToleranceM) &&
        std::abs(errorUp) <= kHeightToleranceM) {
      if (passThrough) return nullptr;  // No brake/dwell at the junction.
      if (settled == Clock::time_point{}) settled = Clock::now();
      if (vehicle->FeedVelocity(VelocityVector{}, ScriptVelocityLimits())) { failure = "joystick"; break; }
      if (Clock::now() - settled >= std::chrono::milliseconds(200)) {
        failure = nullptr;
        break;
      }
    } else {
      settled = {};
      const double length = verticalOnly ? std::abs(errorUp) : std::hypot(horizontalError, errorUp);
      // The old 0.9 proportional gain limited a 1m ascent to 0.9m/s
      // regardless of its speed setting. Use the requested cap for this
      // dedicated 1m ascent; reduce the command with remaining distance.
      // Overshoot correction remains slow, instead of commanding -5m/s.
      const bool fastAscent = verticalOnly && up > 0.0 && speed >= kAscentSpeedMps;
      const double gain = fastAscent && errorUp > 0.0 ? 5.0 : 0.9;
      const double cap = fastAscent && errorUp < 0.0 ? kPrepareSpeedMps : speed;
      const double scale = passThrough ? cap / length : std::min(gain, cap / length);
      if (!sentMotion) {
        MAICRO_INFO("voice first_velocity n=%.3f e=%.3f up=%.3f cap=%.1f pass=%d",
                    verticalOnly ? 0.0 : errorN * scale,
                    verticalOnly ? 0.0 : errorE * scale,
                    errorUp * scale, speed, passThrough ? 1 : 0);
      }
      // 显式 static_cast: 聚合初始化不允许 double->float 窄化,
      // 而误差与增益都是 double。原函数传参是隐式转换, 此处保持同值。
      if (vehicle->FeedVelocity(
              VelocityVector{
                  static_cast<float32_t>(verticalOnly ? 0.0 : errorN * scale),
                  static_cast<float32_t>(verticalOnly ? 0.0 : errorE * scale),
                  static_cast<float32_t>(errorUp * scale), 0.0f},
              ScriptVelocityLimits())) {
        failure = "joystick";
        break;
      }
      sentMotion = true;
    }
    if (!ctx_->Worker().SleepMs(50)) { failure = "interrupted"; break; }
  }
  if (failure && sentMotion && vehicle->ControlLossCount() == controlLossCount &&
      ctx_->Status() == MAICRO_FLIGHT_STATUS_IN_AIR) {
    vehicle->FeedVelocity(VelocityVector{}, ScriptVelocityLimits());
  }
  return failure;
}

const char *VoiceFlightScript::DepartureHealth(const VehicleTelemetry &s,uint32_t landings) const {
  if (!IsWellFormed(s)) return "telemetry";
  if (s.status!=MAICRO_FLIGHT_STATUS_IN_AIR || s.landingCount!=landings) return "landed";
  LogFleetQuality(s);
  return nullptr;
}

// Both departure and later formations use the SAME WGS84 fused frame as
// PREPARE. The fixed endpoints and common ellipsoid height are unchanged.
const char *VoiceFlightScript::RunDeparture(uint32_t landings,uint32_t loss) {
  auto *v=ctx_->Vehicle(); int role;
  {std::lock_guard<std::mutex> lock(mutex_);role=formationRole_;}
  if (!fleet::Role(role)) return "formation_role";
  if (v->SetVelocityControlGround()) return "mode";
  auto limits=ScriptVelocityLimits();limits.horizontalMax=kDepartureSpeedMps;
  limits.verticalMax=kDepartureSpeedMps;limits.yawRateMax=20;
  auto check=[&](VehicleTelemetry &s)->const char* {
    if (ctx_->Worker().HasPending()) return "interrupted";
    if (v->ControlLossCount()!=loss) return "authority";
    if (!v->ReadTelemetry(s)) return "telemetry";
    return DepartureHealth(s,landings);
  };
  auto run=[&]()->const char* {
    // Heading still converges to 33 degrees. It no longer gates translation;
    // ground-frame velocity is independent of the instantaneous body heading.
    auto deadline=Clock::time_point{},stable=Clock::time_point{};
    VehicleTelemetry current{};if (const char *e=check(current)) return e;
    const auto at=fleet::Offset(fleet::NavigationPosition(current));
    // A later request may have interrupted the flat leg. Never fly backwards
    // to its first junction before continuing to the same absolute endpoint.
    const int firstLeg=(at.forward>=fleet::kFirstHorizontal-0.55 &&
      std::abs(at.up-fleet::kFlightHeight)<=0.55)?1:0;
    for (int leg=firstLeg;leg<2;++leg) {
      const auto target=fleet::Slot(role,leg?fleet::kFinalHorizontal:fleet::kFirstHorizontal);
      MAICRO_INFO("FLEET_FIXED_REFERENCE_V1 departure role=%d leg=%d forward=%.3f right=%.3f ground_height=7 yaw=33",role,leg+1,target.forward,target.right);
      deadline=Clock::now()+std::chrono::seconds(40);stable={};bool reached=false;
      for (;;) {
        if (Clock::now()>=deadline) {
          MAICRO_WARN("FLEET_FUSED_NAV_V2 warning_only departure_elapsed=40s role=%d leg=%d continue_until_arrival_or_operator_stop=1",role,leg+1);
          deadline=Clock::now()+std::chrono::seconds(40);
        }
        VehicleTelemetry s{};if (const char *e=check(s)) return e;
        const auto delta=formation::Sub(target,fleet::Offset(fleet::NavigationPosition(s)));
        const double distance=formation::Length(delta);
        const double headingError=std::remainder(fleet::kHeading-s.yawDeg,360.0);
        VelocityVector out{};out.yaw=std::max(-20.0,std::min(20.0,headingError*0.8));
        if (distance<=(leg?0.16:0.55) && std::abs(delta.up)<=0.18) {
          if (!leg) {reached=true;break;} // same-height flat leg follows without a stop
          if (stable==Clock::time_point{}) stable=Clock::now();
          if (Clock::now()-stable>=std::chrono::milliseconds(400)) reached=true;
        } else {
          stable={};
          const double gain=std::min(0.9,static_cast<double>(kDepartureSpeedMps)/std::max(0.001,distance));
          const double yaw=fleet::kHeading*kPi/180.0;
          out.x=(delta.forward*std::cos(yaw)-delta.right*std::sin(yaw))*gain;
          out.y=(delta.forward*std::sin(yaw)+delta.right*std::cos(yaw))*gain;
          out.z=delta.up*gain;
        }
        if (v->FeedVelocity(out,limits)) return "joystick";
        if (reached) break;
        if (!ctx_->Worker().SleepMs(50)) return "interrupted";
      }
    }
    return nullptr;
  };
  const char *result=run();
  if (v->ControlLossCount()==loss && v->FeedVelocity(VelocityVector{},limits) && !result) result="joystick";
  return result;
}

formation::Point VoiceFlightScript::FormationOffset(const VehicleTelemetry &sample) const {
  double n, e;
  HorizontalOffset(formationFrame_.position, fleet::NavigationPosition(sample), n, e);
  const double yaw = formationFrame_.yawDeg*kPi/180.0;
  return {n*std::cos(yaw)+e*std::sin(yaw),
          -n*std::sin(yaw)+e*std::cos(yaw), fleet::NavigationPosition(sample).altitude-formationFrame_.altitude};
}

const char *VoiceFlightScript::RunStop() {
  if (ctx_->Worker().HasPending()) return "interrupted";
  auto *vehicle=ctx_->Vehicle();
  if (!vehicle || !vehicle->IsFlightCtrlReady()) return "flightctrl";
  MAICRO_WARN("VOICE_FORMATION_V1 EMERGENCY_STOP: cancel old task; request flight-controller brake");

  struct UnlatchGuard {
    VehicleBase *v = nullptr;
    bool done = false;
    int64_t Finish() {
      if (done || !v) return 0;
      done = true;
      // 急停是飞控闩锁态: 无论制动返回码如何、等待是否被新指令打断, 都必须强制
      // 发送 CancelEmergencyBrakeAction 并归还摇杆控制权, 否则飞控会永久锁死
      // 水平姿态通道(表现为"只能上下升降、不能前后左右")。
      const int64_t rc = v->CancelEmergencyBrake(/*force=*/true);
      if (v->ControlOwnerSnapshot() == FlightControlOwner::PSDK) {
        if (v->SetVelocityControlGround() == 0) {
          v->FeedVelocity(VelocityVector{}, ScriptVelocityLimits());
        }
        v->StopFlightControl();
      }
      return rc;
    }
    ~UnlatchGuard() { Finish(); }
  } guard{vehicle, false};

  const int64_t brakeRc = vehicle->EmergencyBrake();
  // 留出最长 1.2s 让飞机减速停稳; 至少等待 200ms 再允许因低速/抢占提前结束,
  // 防止飞控刚进入急停态瞬间就收到取消指令而拒绝解锁。
  for (int i = 0; i < 24; ++i) {
    ctx_->Worker().SleepMs(50);
    if (i >= 3 && ctx_->Worker().HasPending()) break;
    if (i >= 7) {
      VehicleTelemetry sample{};
      if (vehicle->ReadTelemetry(sample) && sample.velocityFresh &&
          sample.groundSpeed <= 0.15) {
        break;
      }
    }
  }
  const int64_t cancelRc = guard.Finish();
  if (cancelRc != 0) return "brake_cancel_failed";
  if (brakeRc != 0) return "brake_failed";
  return nullptr;
}

const char *VoiceFlightScript::FormationHealth(const VehicleTelemetry &sample) const {
  if (!IsWellFormed(sample) || !ctx_->IsPositionSane(sample.position)) return "telemetry";
  if (sample.status != MAICRO_FLIGHT_STATUS_IN_AIR ||
      sample.landingCount != formationFrame_.landingCount) return "landed";
  LogFleetQuality(sample);
  float32_t height = std::numeric_limits<float32_t>::quiet_NaN();
  const auto heightRc=ctx_->Vehicle()->QueryDroneRelativeHeight(height);
  if (heightRc || !std::isfinite(height) || height < kFormationMinRelativeHeightM)
    LogFormationHeightWarning("current",heightRc,height,
      std::numeric_limits<double>::quiet_NaN());
  return nullptr;
}

const char *VoiceFlightScript::FormationPlanFromCurrent(
    const VehicleTelemetry &sample, int cmd, int role, formation::Plan &plan,
    std::size_t &firstLeg) const {
  firstLeg = 0;
  if (formationTransition_) {
    // Resume the saved segment, not another relative five-metre command.
    // A different transition still follows the existing formation sequence.
    if (cmd != formationTransition_ || !formationPlan_.count)
      return "formation_sequence";
    plan = formationPlan_;
    firstLeg = std::min(formationNextLeg_, plan.count-1);
    if (formation::SegmentDistance(FormationOffset(sample), plan.legs[firstLeg]) >
        kFormationCorridorM) return "formation_start";
  } else {
    if (!formation::Build(role, formationPose_, TargetPose(cmd), plan))
      return "formation_sequence";
    if (formation::Length(formation::Sub(FormationOffset(sample),
                                        plan.legs[0].from)) > kFormationStartM)
      return "formation_start";
  }
  return nullptr;
}

const char *VoiceFlightScript::RunFormation(int cmd, uint32_t landings) {
  VehicleBase *vehicle = ctx_->Vehicle();
  if (ctx_->Worker().HasPending()) return "interrupted";
  VehicleTelemetry sample{};
  if (!vehicle->IsFlightCtrlReady()) return "flightctrl";
  if (!vehicle->ReadTelemetry(sample)) return "telemetry";
  if (sample.landingCount != landings) return "landed";
  if (const char *error = FormationHealth(sample)) return error;
  formation::Plan plan;
  std::size_t firstLeg = 0;
  {
    std::lock_guard<std::mutex> lock(mutex_);
    if (command_ != cmd || status_.stage != Stage::FORMING) return "interrupted";
    if (const char *error = FormationPlanFromCurrent(sample, cmd, formationRole_,
                                                    plan, firstLeg)) return error;
  }
  // Log the old relative-to-home height prediction without changing the plan
  // or refusing it. Neither a failed read nor a low prediction drives motion.
  float32_t height = std::numeric_limits<float32_t>::quiet_NaN();
  const auto heightRc=vehicle->QueryDroneRelativeHeight(height);
  const double finalHeight = (!heightRc && std::isfinite(height)) ?
      height + plan.legs[plan.count-1].to.up - FormationOffset(sample).up :
      std::numeric_limits<double>::quiet_NaN();
  if (heightRc || !std::isfinite(finalHeight) || finalHeight < kFormationMinRelativeHeightM+0.30)
    LogFormationHeightWarning("predicted",heightRc,height,finalHeight);
  const auto lost = vehicle->ControlLossCount();
  if (ctx_->Worker().HasPending()) return "interrupted";
  if (vehicle->StartFlightControl()) return "authority";
  const char *failure = vehicle->SetVelocityControlGround() ? "mode" : nullptr;
  // The measured path has a full stop and 400 ms settling at EVERY corner.
  // Progress is local only: this does not claim a fleet-wide arrival barrier.
  MAICRO_INFO("VOICE_FORMATION_RESUME_V1 execute=%s first_leg=%u total=%u",
              CmdLabel(cmd), static_cast<unsigned>(firstLeg+1),
              static_cast<unsigned>(plan.count));
  for (std::size_t i=firstLeg; !failure && i<plan.count; ++i) {
    MAICRO_INFO("VOICE_FORMATION_V1 role=%d action=%s leg=%u speed=1m/s",
                formationRole_,CmdLabel(cmd),static_cast<unsigned>(i+1));
    failure = MoveFormation(plan.legs[i],lost);
    if (!failure) {
      std::lock_guard<std::mutex> lock(mutex_);
      if (formationTransition_ == cmd) formationNextLeg_ = i+1;
    }
  }
  if (vehicle->ControlLossCount() == lost) {
    // Zero-velocity hover does not depend on a valid position sample. Do not
    // try to regain control or issue anything after the RC has taken over.
    const bool stopped = vehicle->FeedVelocity(VelocityVector{},ScriptVelocityLimits()) == 0;
    const bool released = vehicle->StopFlightControl() == 0;
    if ((!stopped || !released) && !failure) failure = "release";
  }
  return failure;
}

const char *VoiceFlightScript::MoveFormation(const formation::Leg &leg,
                                            uint32_t controlLossCount) {
  VehicleBase *vehicle = ctx_->Vehicle();
  auto limits = ScriptVelocityLimits();
  limits.horizontalMax = kFormationSpeedMps;
  limits.verticalMax = kFormationSpeedMps;
  const auto deadline = Clock::now()+std::chrono::seconds(25);
  Clock::time_point settled{};
  formation::Point previous{};
  auto previousAt = Clock::time_point{};
  while (Clock::now()<deadline) {
    if (ctx_->Worker().HasPending()) return "interrupted";
    if (vehicle->ControlLossCount()!=controlLossCount) return "authority";
    VehicleTelemetry sample{};
    if (!vehicle->ReadTelemetry(sample)) return "telemetry";
    if (const char *error=FormationHealth(sample)) return error;
    const auto point=FormationOffset(sample);
    if (!formation::Finite(point) || formation::SegmentDistance(point,leg)>kFormationCorridorM)
      return "formation_corridor";
    const auto now=Clock::now();
    if (previousAt!=Clock::time_point{} &&
        formation::Length(formation::Sub(point,previous))>0.50)
      return "formation_jump";
    previous=point;
    previousAt=now;
    const auto error=formation::Sub(leg.to,point);
    const double distance=formation::Length(error);
    VelocityVector velocity{};
    velocity.yaw=static_cast<float32_t>(std::max(-12.0,std::min(12.0,
      std::remainder(fleet::kHeading-sample.yawDeg,360.0)*0.8)));
    if (distance<=kFormationArriveM) {
      if (settled==Clock::time_point{}) settled=now;
      if (vehicle->FeedVelocity(velocity,limits)) return "joystick";
      if (now-settled>=std::chrono::milliseconds(400)) return nullptr;
    } else {
      settled={};
      const double scale=std::min(0.8,kFormationSpeedMps/distance);
      const double yaw=formationFrame_.yawDeg*kPi/180.0;
      velocity.x=static_cast<float32_t>((error.forward*std::cos(yaw)-error.right*std::sin(yaw))*scale);
      velocity.y=static_cast<float32_t>((error.forward*std::sin(yaw)+error.right*std::cos(yaw))*scale);
      velocity.z=static_cast<float32_t>(error.up*scale);
      if (vehicle->FeedVelocity(velocity,limits)) return "joystick";
    }
    if (!ctx_->Worker().SleepMs(50)) return "interrupted";
  }
  return "timeout";
}
}  // namespace maicro
