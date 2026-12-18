#pragma once
#include <atomic>
#include <cmath>
#include <cstdio>
#include <functional>
#include <mutex>
#include <string>
#include "MaicroLogger.inl"
#include "controller/ControlHandover.h"
#include "controller/FlightContext.h"
#include "controller/ReconPreparation.h"
#include "controller/VisualFollowMission.h"
#include "vision/VisualTrackStore.h"

namespace maicro {

// Legacy BOX_START defaults to COCO suitcase. V2 carries an explicit model class.
constexpr int kBoxClassId = 28;


struct BoxSearchSettings {
  int targetClass = 28;
  float heading = 120.f;    // 罗盘航向，北0顺时针。东偏南30° = 120°
  float limitM = 100.f;     // 最远搜索航程(m)，超过仍未确认箱子 → 未查找到
  float speed = 1.0f;       // 搜索平移速度 m/s
  uint64_t manualEpoch=0,manualId=0;
  bool Manual()const{return manualEpoch&&manualId;}
  float cameraPitch=0;
  VisionNavigationPolicy navigation=VisionNavigationPolicy::FusedPosition;
  const LiveVisionSpeed* liveSpeed=nullptr;
  float approachFraction = 0.45f; // 接近阶段画面尺度阈值(箱高占画面比例)
  bool waitConfirm = false;  // BOX_START_V3 confirm=1：FOUND 后悬停等网页 BOX_GO 才接近拍照
  bool Valid() const {
    return ((targetClass>=0 && targetClass<80)||(Manual()&&targetClass==-2)) && std::isfinite(heading) && heading >= 0 && heading < 360 &&
           std::isfinite(limitM) && limitM >= 5 && limitM <= 100 &&
           std::isfinite(speed) && speed >= 0.2f && speed <= 2.f &&
           std::isfinite(cameraPitch)&&cameraPitch>=-70&&cameraPitch<=0&&
           std::isfinite(approachFraction) && approachFraction >= 0.15f && approachFraction <= 0.65f;
  }
};

struct BoxSearchStatus {
  std::string state = "IDLE"; // IDLE/TURN/AIM/SEARCH/FOUND/WAIT_CONFIRM/PAUSED/APPROACH/HOVER/LEVEL/PITCH_DOWN/SHOOT/WAIT_PHOTO/RECENTER/SUCCESS/NOT_FOUND/FAILED/STOPPED
  float heading = 0, limitM = 0, flownM = 0;
  uint64_t id = 0, epoch = 0;
  std::string detail = "-";
};

// 箱子候选确认：与 ReconTargetSelector 同构，但类别换成 suitcase、置信度门槛
// 提到 0.30（箱子纹理弱，低置信度误检多）。同一 id 连续 ≥3 帧且持续 ≥600ms
// 才确认，帧间隔 >300ms 或画面过期 >400ms 一律重置，绝不拿单帧当目标。
class BoxTargetSelector {
 public:
  explicit BoxTargetSelector(int klass=kBoxClassId):klass_(klass){}
  uint64_t Update(const VisualSnapshot &s, uint64_t now) {
    if (s.epoch != epoch_) { Reset(); epoch_ = s.epoch; }
    if (!s.stamp || now < s.stamp || now - s.stamp > 400) { Reset(); return 0; }
    if (s.stamp == stamp_) return 0;
    stamp_ = s.stamp;
    const VisualBox *best = nullptr; float score = -1;
    for (const auto &b : s.boxes) {
      if (b.seen!=s.stamp || b.klass != klass_ || !std::isfinite(b.x) || !std::isfinite(b.y) ||
          !std::isfinite(b.w) || !std::isfinite(b.h) || b.w <= 0 || b.h <= 0 ||
          !std::isfinite(b.confidence) || b.confidence < 0.30f || std::abs(b.x - 0.5f) > 0.4f || std::abs(b.y - 0.5f) > 0.4f) continue;
      const float rank = 0.70f * (1 - std::min(1.f, std::hypot(b.x - 0.5f, b.y - 0.5f) / 0.57f)) +
                         0.30f * std::min(1.f, std::sqrt(b.w * b.h) / 0.5f);
      if (rank > score) { score = rank; best = &b; }
    }
    if (!best) { id_ = since_ = 0; frames_ = 0; return 0; }
    if (best->id != id_ || !since_ || s.stamp - last_ > 300) { id_ = best->id; since_ = s.stamp; frames_ = 0; }
    last_ = s.stamp; ++frames_;
    return frames_ >= 3 && s.stamp - since_ >= 600 ? id_ : 0;
  }
 private:
  int klass_;
  void Reset() { id_ = since_ = stamp_ = last_ = 0; frames_ = 0; }
  uint64_t epoch_ = 0, id_ = 0, since_ = 0, stamp_ = 0, last_ = 0; unsigned frames_ = 0;
};

// 沿固定罗盘航向的平移搜索。速度在地面系(NEU)下发，与机头朝向解耦：
// 即使云台/机头有小幅偏差，航迹方向仍由航向角唯一确定。
// 里程用"下发速度×周期"积分，并在地速遥测新鲜时用实测地速校正，
// 两者取大，保证"超过 limit 米仍未找到"的判定不会因遥测缺失而永不触发。
class BoxSearchWalk {
 public:
  explicit BoxSearchWalk(float heading) : heading_(heading) {}
  VelocityVector Step(float dtS, float speed, const VehicleTelemetry &t) {
    const float rad = heading_ * 3.14159265358979323846f / 180.f;
    VelocityVector out{};
    out.x = speed * std::cos(rad); out.y = speed * std::sin(rad); out.z = 0;
    const float commanded = speed * dtS;
    const float measured = (t.velocityFresh && std::isfinite(t.groundSpeed) && t.groundSpeed >= 0)
                               ? t.groundSpeed * dtS : 0.f;
    flownM_ += std::max(commanded, measured);
    return out;
  }
  float Flown() const { return flownM_; }
 private:
  float heading_ = 0, flownM_ = 0;
};

// 找箱拍照全流程任务。与 VisualFollowMission 共用 FlightContext/TaskWorker/
// 控制权交接原语，跑在同一个共享执行器上，抢占语义完全一致。
//
// 流程：TURN(机头转到指定罗盘航向) → AIM(云台回中并对准航向，pitch=0 平视搜索)
//   → SEARCH(沿航向平移 ≤limitM，边飞边确认箱子) → FOUND → [WAIT_CONFIRM(V3 confirm=1：
//     原地悬停等 BOX_GO；租约/控制权/航程照查，失联即刹停)] → APPROACH(伺服居中+接近)
//   → HOVER(同一目标居中、实测近垂直并停稳，持续1秒)
//   → SHOOT(StartTrackPhoto 一次，绝不自动重试) → WAIT_PHOTO(15s 轮询 idle≥1s)
//   → RECENTER(拍后回中) → SUCCESS。
// 超过 limitM 仍未确认箱子 → NOT_FOUND（网页提示"未查找到"）。
// 任何控制权丢失/落地/遥测失效/租约超时都立即刹停并释放控制权。
class BoxSearchMission {
 public:
  using Event = std::function<void(const std::string &)>;
  // Image framing only; this is not a surveyed world-coordinate arrival estimate.
  static bool PhotoFramingReady(const VisualBox& b,uint64_t now,int klass,float pitch,const VehicleTelemetry& t){
    return b.seen && now>=b.seen && now-b.seen<=400 && b.klass==klass &&
      std::isfinite(b.x)&&std::isfinite(b.y)&&std::isfinite(b.confidence)&&b.confidence>=.30f &&
      std::abs(b.x-.5f)<=.03f && std::abs(b.y-.5f)<=.03f &&
      std::isfinite(pitch)&&pitch>=-90.5f&&pitch<=-88.f && t.velocityFresh &&
      std::isfinite(t.groundSpeed)&&t.groundSpeed>=0&&t.groundSpeed<=.15f;
  }
  static VelocityVector ImageServo(const VisualBox& target,float yaw,float pitch,float maxSpeed){
    const float rad=yaw*3.14159265358979323846f/180.f;
    const float p=-pitch*3.14159265358979323846f/180.f;
    const float xn=(target.x-.5f)*1.274f,yn=(target.y-.5f)*.932f;
    const float f=std::cos(p)-yn*std::sin(p);
    const float north=f*std::cos(rad)-xn*std::sin(rad),east=f*std::sin(rad)+xn*std::cos(rad);
    const float length=std::hypot(north,east),speed=std::min(std::min(maxSpeed,1.f),length*.6f);
    VelocityVector out{};
    if(length>.001f){out.x=north/length*speed;out.y=east/length*speed;}
    return out;
  }
  void Configure(FlightContext *ctx, VisualTrackStore *tracks) { ctx_ = ctx; tracks_ = tracks; }
  void SetEvent(Event event) { event_ = std::move(event); }

  const char *Reserve(const BoxSearchSettings &s, std::function<void()> beginDetection,
                      std::function<int()> detectionState) {
    if (!ctx_ || !tracks_ || !s.Valid() || !beginDetection || !detectionState) return "box_args";
    VehicleTelemetry t{};
    if (!ctx_->Vehicle()->ReadTelemetry(t) || !std::isfinite(t.yawDeg)) return "telemetry";
    if (t.status != MAICRO_FLIGHT_STATUS_IN_AIR) return "notinair";
    if(const char*e=VisionNavigationError(ctx_,t,s.navigation))return e;
    {
      std::lock_guard<std::mutex> l(m_);
      settings_ = s; beginDetection_ = std::move(beginDetection); detectionState_ = std::move(detectionState);
      id_ = epoch_ = 0; flownM_ = 0; state_ = "QUEUED"; detail_ = "-"; confirm_ = false; pause_ = false;
    }
    ++request_; lease_ = FollowNowMs() + 3500; active_ = true;
    return nullptr;
  }
  void Cancel() { active_ = false; ++request_; if (tracks_) tracks_->ClearSelection(); }
  void KeepAlive() { if (active_) lease_ = FollowNowMs() + 3500; }
  // BOX_GO：仅在 WAIT_CONFIRM 悬停等待时放行接近阶段（状态由桥/控制器校验）。
  void Confirm() { confirm_ = true; }
  // BOX_PAUSE/BOX_RESUME：飞行中暂停=原地悬停、任务保留，恢复从暂停处继续。
  // 暂停期间租约/控制权/落地检查照旧：网页仍须续租，失联一样安全刹停。
  // SHOOT 之后(含 WAIT_PHOTO/RECENTER)不可暂停：快门已触发，必须走完收尾。
  bool Pause() {
    if (!active_.load()) return false;
    std::lock_guard<std::mutex> l(m_);
    if (state_ == "SHOOT" || state_ == "WAIT_PHOTO" || state_ == "RECENTER" ||
        state_ == "SUCCESS" || state_ == "NOT_FOUND" || state_ == "FAILED" || state_ == "STOPPED") return false;
    pause_ = true; return true;
  }
  bool Resume() {
    if (!active_.load()) return false;
    std::lock_guard<std::mutex> l(m_);
    if (!pause_) return false;
    pause_ = false; return true;
  }
  bool Paused() const { return pause_.load(); }
  bool Active() const { return active_.load(); }
  void ReportStopped() { SetState("STOPPED", "cancelled"); Publish(); }

  BoxSearchStatus Status() const {
    std::lock_guard<std::mutex> l(m_);
    BoxSearchStatus out;
    out.state = state_; out.heading = settings_.heading; out.limitM = settings_.limitM;
    out.flownM = flownM_; out.id = id_; out.epoch = epoch_; out.detail = detail_;
    return out;
  }

  bool Run() {
    if (!active_ || !ctx_ || !tracks_) return false;
    const auto token = request_.load();
    auto *v = ctx_->Vehicle();
    BoxSearchSettings settings; std::function<void()> beginDetection; std::function<int()> detectionState;
    { std::lock_guard<std::mutex> l(m_); settings = settings_; beginDetection = beginDetection_; detectionState = detectionState_; }
    const auto ownerLoss = v->ControlLossCount();
    auto publish = [this] { Publish(); };
    auto setState = [this](const char *state, const char *detail) { SetState(state, detail); };
    auto done = [&](const char *reason, bool acquired) {
      if (acquired && v->ControlLossCount() == ownerLoss &&
          v->ControlOwnerSnapshot() == FlightControlOwner::PSDK) {
        if (const char *error = StopAndReleaseControl(v, &ctx_->Worker())) reason = error;
      }
      if (token == request_.load()) { active_ = false; tracks_->ClearSelection(); }
      const std::string r = reason ? reason : "STOPPED";
      const char *state = r == "SUCCESS" ? "SUCCESS" : r == "NOT_FOUND" ? "NOT_FOUND"
                          : r == "STOPPED" ? "STOPPED" : "FAILED";
      setState(state, r.c_str()); publish();
      MAICRO_INFO("BOX_MISSION_V1 finished state=%s detail=%s", state, r.c_str());
      return std::string(state) == "SUCCESS";
    };
    // 每轮循环的安全检查：与 VisualFollowMission 的 check 同构。
    VehicleTelemetry first{};
    if (!v->ReadTelemetry(first) || first.status != MAICRO_FLIGHT_STATUS_IN_AIR ||
        !ctx_->IsPositionSane(first.position) || !std::isfinite(first.position.latitude) ||
        !std::isfinite(first.position.longitude)) return done("telemetry", false);
    const auto loss = v->ControlLossCount();
    auto check = [&]() -> const char * {
      if (!active_ || request_.load() != token || ctx_->Worker().HasPending()) return "STOPPED";
      if (FollowNowMs() > lease_.load()) return "link_lost";
      VehicleTelemetry t{};
      if(!v->ReadTelemetry(t))return "telemetry";
      if(const char*e=VisionNavigationError(ctx_,t,settings.navigation))return e;
      const double north=(t.position.latitude-first.position.latitude)*111320.;
      const double east=(t.position.longitude-first.position.longitude)*111320.*std::cos(first.position.latitude*3.141592653589793/180.);
      if(std::hypot(north,east)>settings.limitM)return "search_limit";
      if (t.status != MAICRO_FLIGHT_STATUS_IN_AIR || t.landingCount != first.landingCount) return "landed";
      if (v->ControlLossCount() != loss || v->ControlOwnerSnapshot() != FlightControlOwner::PSDK) return "authority";
      return nullptr;
    };
    // 暂停等待：原地悬停，租约/控制权/落地照查；返回非空=须立即收尾。
    // 恢复后把暂停时长补回阶段时限，避免"暂停一会儿就超时"。
    auto pauseWait = [&](const char *phase, uint64_t &deadline, bool *didPause = nullptr) -> const char * {
      if (!pause_.load()) return nullptr;
      std::string saved;
      { std::lock_guard<std::mutex> l(m_); saved = state_; }
      const uint64_t start = FollowNowMs();
      setState("PAUSED", phase); publish();
      MAICRO_INFO("BOX_MISSION_V1 paused phase=%s", phase);
      while (pause_.load()) {
        if (const char *e = check()) return e;
        if (v->FeedVelocity(VelocityVector{}, ScriptVelocityLimits())) return "joystick";
        if (!ctx_->Worker().SleepMs(50)) return "STOPPED";
      }
      deadline += FollowNowMs() - start;
      if (didPause) *didPause = true;
      setState(saved.c_str(), "resumed"); publish();
      MAICRO_INFO("BOX_MISSION_V1 resumed phase=%s", phase);
      return nullptr;
    };
    if (v->StartFlightControl()) return done("authority", false);
    if (const char *err = WaitForTrackControl(v, &ctx_->Worker())) return done(err, true);
    if (v->SetVelocityControlGround()) return done("mode", true);

    const auto mount = v->QueryGimbalMountPos();
    BoxSearchWalk walk(settings.heading);uint64_t foundId=settings.manualId,foundEpoch=settings.manualEpoch;
    if(!settings.Manual()){
    // ---- TURN：机头转到指定罗盘航向（原地偏航，不平移）----
    setState("TURN", "turning"); publish();
    v->SetGimbalMode(mount, MAICRO_GIMBAL_MODE_YAW_FOLLOW);
    v->ResetGimbal(mount);
    {
      auto deadline = FollowNowMs() + 30000; uint64_t stable = 0; bool turned = false;
      while (FollowNowMs() < deadline) {
        if (const char *e = check()) return done(e, true);
        if (const char *e = pauseWait("TURN", deadline)) return done(e, true);
        VehicleTelemetry t{};
        if (!v->ReadTelemetry(t) || !std::isfinite(t.yawDeg)) return done("telemetry", true);
        const float error = std::remainder(settings.heading - t.yawDeg, 360.f);
        VelocityVector out{};
        if (std::abs(error) > 3.f) out.yaw = std::max(-20.f, std::min(20.f, error * 0.8f));
        if (v->FeedVelocity(out, ScriptVelocityLimits())) return done("joystick", true);
        if (std::abs(error) <= 3.f) {
          if (!stable) stable = FollowNowMs();
          if (FollowNowMs() - stable >= 250) { turned = true; break; }
        } else stable = 0;
        if (!ctx_->Worker().SleepMs(50)) return done("STOPPED", true);
      }
      if (!turned) return done("box_heading_timeout", true);
    }
    // ---- AIM：云台回中并对准航向，pitch=0 平视搜索 ----
    setState("AIM", "aiming"); publish();
    {
      S_MaicroGimbalAngles angle{};
      if (v->QueryTrackGimbalAngles(angle) || !std::isfinite(angle.pitch) || !std::isfinite(angle.yaw))
        return done("gimbal_telemetry", true);
      if (const char *e = check()) return done(e, true);
      // 相对 yaw 保持罗盘朝向；绝对 yaw=0 会指北，不能用。
      const auto rc = v->RotateGimbal(mount, settings.cameraPitch-angle.pitch, 0,
          std::remainder(settings.heading - angle.yaw, 360.f), 1.0, true);
      if (rc) return done("gimbal_authority",true);
      auto deadline = FollowNowMs() + 1100;
      while (FollowNowMs() < deadline) {
        if (const char *e = check()) return done(e, true);
        if (const char *e = pauseWait("AIM", deadline)) return done(e, true);
        VelocityVector out{};
        if (v->FeedVelocity(out, ScriptVelocityLimits())) return done("joystick", true);
        if (!ctx_->Worker().SleepMs(50)) return done("STOPPED", true);
      }
    }
    // ---- SEARCH：沿航向平移，边飞边确认箱子 ----
    if(const char*e=check())return done(e,true);
    beginDetection();
    setState("DETECT_START","waiting_fresh_video");publish();
    {auto readyDeadline=FollowNowMs()+20000;bool ready=false;
      while(FollowNowMs()<readyDeadline){
        if(const char*e=check())return done(e,true);
        if(const char*e=pauseWait("DETECT_START",readyDeadline))return done(e,true);
        if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return done("joystick",true);
        const int state=detectionState();if(state<0)return done("box_detection_failed",true);
        const auto frame=tracks_->Snapshot();const auto now=FollowNowMs();
        if(state>0 && frame.stamp && now>=frame.stamp && now-frame.stamp<=400){ready=true;break;}
        if(!ctx_->Worker().SleepMs(50))return done("STOPPED",true);
      }
      if(!ready)return done("video_not_ready",true);
    }
    setState("SEARCH", "searching"); publish();
    VisionMotionRamp searchRamp;
    BoxTargetSelector selector(settings.targetClass);
    uint64_t lastTick = FollowNowMs();
    {
      auto deadline = FollowNowMs() + 120000; // Independent 120s search timeout, even when distance budget remains.
      while (FollowNowMs() < deadline) {
        if (const char *e = check()) return done(e, true);
        if (const char *e = pauseWait("SEARCH", deadline)) return done(e, true);
        const uint64_t now = FollowNowMs();
        VehicleTelemetry t{};
        if (!v->ReadTelemetry(t) || !std::isfinite(t.yawDeg)) return done("telemetry", true);
        const float dt = std::min(0.2f, (now - lastTick) / 1000.f); lastTick = now;
        if(detectionState()<=0)return done("box_detection_failed",true);
        const auto frameNow=tracks_->Snapshot();
        if(!frameNow.stamp || now<frameNow.stamp || now-frameNow.stamp>400)return done("video_stale",true);
        const auto velocity = searchRamp.Apply(walk.Step(dt, VisionSpeed(settings.liveSpeed,settings.speed), t),dt);
        if (v->FeedVelocity(velocity, ScriptVelocityLimits())) return done("joystick", true);
        { std::lock_guard<std::mutex> l(m_); flownM_ = walk.Flown(); }
        const int ds = detectionState();
        if (ds <= 0) return done("box_detection_failed", true);
        if (ds > 0) {
          const auto snapshot = tracks_->Snapshot();
          const auto id = selector.Update(snapshot, now);
          if (id && tracks_->Select(snapshot.epoch, id, now)) { foundId = id; foundEpoch = snapshot.epoch; break; }
        }
        if (walk.Flown() >= settings.limitM) return done("NOT_FOUND", true);
        if (!ctx_->Worker().SleepMs(50)) return done("STOPPED", true);
      }
      if (!foundId) return done("NOT_FOUND", true);
    }
    } // automatic direction search; manual ROI starts at the current camera view
    if(!tracks_->Select(foundEpoch,foundId,FollowNowMs()))return done("target_stale",true);
    { std::lock_guard<std::mutex> l(m_); id_ = foundId; epoch_ = foundEpoch; }
    setState("FOUND", "box_confirmed"); publish();
    MAICRO_INFO("BOX_MISSION_V1 confirmed id=%llu epoch=%llu flown=%.1f heading=%.1f",
                (unsigned long long)foundId, (unsigned long long)foundEpoch, walk.Flown(), settings.heading);

    // ---- WAIT_CONFIRM：V3 confirm=1 时原地悬停，等网页操作员点确定(BOX_GO)再接近 ----
    if (settings.waitConfirm) {
      setState("WAIT_CONFIRM", "await_operator"); publish();
      while (!confirm_.load()) {
        if (const char *e = check()) return done(e, true);
        if (pause_.load()) { uint64_t noDeadline = 0; if (const char *e = pauseWait("WAIT_CONFIRM", noDeadline)) return done(e, true); }
        if (v->FeedVelocity(VelocityVector{}, ScriptVelocityLimits())) return done("joystick", true);
        if (!ctx_->Worker().SleepMs(50)) return done("STOPPED", true);
      }
      // 确认可能隔了很久：重新锁定同一目标并校验新鲜度，视频流已变/目标已丢则安全失败。
      if (!tracks_->Select(foundEpoch, foundId, FollowNowMs())) return done("target_stale", true);
      setState("FOUND", "operator_confirmed"); publish();
    }

    // ---- APPROACH：伺服居中 + 接近（复用 FollowControl 控制律）----
    setState("APPROACH", "approaching"); publish();
    FollowSettings follow; follow.speed = settings.speed; follow.heightFraction = settings.approachFraction;
    float previousSpeed = 0, lastBearing = settings.heading; uint64_t lastGimbal = 0; unsigned rejected = 0;
    uint64_t nadirSince=0;
    VisionMotionRamp approachRamp;
    uint64_t approachTick=FollowNowMs();float approachDistance=0;
    auto approachDeadline = FollowNowMs() + 90000;
    bool reached = false;
    while (FollowNowMs() < approachDeadline) {
      if (const char *e = check()) return done(e, true);
      bool paused = false;
      if (const char *e = pauseWait("APPROACH", approachDeadline, &paused)) return done(e, true);
      if (paused) { approachTick = FollowNowMs(); nadirSince = 0; }
      const uint64_t now = FollowNowMs();
      VehicleTelemetry t{}; VisualBox target;
      if (!v->ReadTelemetry(t) || !std::isfinite(t.yawDeg)) return done("telemetry", true);
      if(detectionState()<=0)return done("box_detection_failed",true);
      if (tracks_->Epoch() != foundEpoch) return done("stream_changed", true);
      if (!tracks_->Target(foundId, target)) return done("target_lost", true);
      S_MaicroGimbalAngles angle{};
      if (v->QueryTrackGimbalAngles(angle) || !std::isfinite(angle.yaw) || !std::isfinite(angle.pitch) ||
          !std::isfinite(angle.roll) || std::abs(angle.roll)>5.f || angle.pitch< -91.f || angle.pitch>10.f)
        return done("gimbal_telemetry", true);
      if(!std::isfinite(target.x)||!std::isfinite(target.y)||!std::isfinite(target.confidence)||
         target.x<0||target.x>1||target.y<0||target.y>1)return done("target_invalid",true);
      follow.speed=VisionSpeed(settings.liveSpeed,settings.speed);
      auto motion = FollowControl(target, now, follow, angle.yaw, t.yawDeg, previousSpeed, lastBearing);
      // Bounded image-based horizontal servo. It does not estimate world target coordinates.
      motion.velocity=ImageServo(target,angle.yaw,angle.pitch,follow.speed);
      motion.pitchStep=std::max(-90.f-angle.pitch,std::min(10.f-angle.pitch,motion.pitchStep));
      // No coasting through a stale/ambiguous observation.
      if(now<target.seen || now-target.seen>400 || target.klass!=settings.targetClass || target.confidence<.30f)return done("target_lost",true);
      const float dt=std::min(.2f,(now-approachTick)/1000.f);approachTick=now;
      approachDistance+=std::max(previousSpeed,t.groundSpeed)*dt;
      {std::lock_guard<std::mutex>l(m_);flownM_=walk.Flown()+approachDistance;}
      if(walk.Flown()+approachDistance>=settings.limitM)return done("search_limit",true);
      if (motion.expired) return done("target_lost", true);
      if (!motion.coast) {
        previousSpeed = std::hypot(motion.velocity.x, motion.velocity.y);
        lastBearing = angle.yaw + (target.x - 0.5f) * 65.f;
      }
      if(PhotoFramingReady(target,now,settings.targetClass,angle.pitch,t)){
        motion.velocity={};
        if(!nadirSince)nadirSince=now;
        if(now-nadirSince>=1000){reached=true;break;}
      }else nadirSince=0;
      motion.velocity=approachRamp.Apply(motion.velocity,dt);
      if(v->FeedVelocity(motion.velocity,ScriptVelocityLimits()))return done("joystick",true);
      if (now - lastGimbal >= 150 && (std::abs(motion.pitchStep) > 0.08f || std::abs(motion.yawStep) > 0.08f)) {
        const auto rc = v->RotateGimbal(mount, motion.pitchStep, 0, motion.yawStep, 0.15f, true);
        lastGimbal = now;
        if (rc) { ++rejected; } else rejected = 0;
        if (rejected >= 10) return done("gimbal_authority", true);
      }
      if (!ctx_->Worker().SleepMs(50)) return done("STOPPED", true);
    }
    if(!reached)return done("nadir_not_confirmed",true);
    setState("HOVER","visual_nadir_confirmed");publish();
    // Recheck the same target after braking; never command pitch-down as proof of arrival.
    if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return done("joystick",true);
    VisualBox finalTarget;S_MaicroGimbalAngles finalAngle{};VehicleTelemetry finalTelemetry{};
    const auto photoNow=FollowNowMs();
    if(tracks_->Epoch()!=foundEpoch || !tracks_->Target(foundId,finalTarget) ||
       photoNow<finalTarget.seen || photoNow-finalTarget.seen>400 ||
       v->QueryTrackGimbalAngles(finalAngle) || !v->ReadTelemetry(finalTelemetry) ||
       !PhotoFramingReady(finalTarget,photoNow,settings.targetClass,finalAngle.pitch,finalTelemetry))
      return done("framing_lost",true);
    // ---- SHOOT：快门一次，绝不自动重试（错误/超时仍可能对应真实曝光）----
    setState("SHOOT", "shutter"); publish();
    if (const char *e = check()) return done(e, true);
    if (v->StartTrackPhoto()) return done("camera_shutter", true);
    // ---- WAIT_PHOTO：15s 轮询，idle 且 ≥1s 判拍摄完成 ----
    setState("WAIT_PHOTO", "waiting_receipt"); publish();
    {
      const auto start = FollowNowMs(); bool captured = false;
      while (FollowNowMs() - start < 15000) {
        if (const char *e = check()) return done(e, true);
        if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return done("joystick",true);
        const int state = v->TrackPhotoState();
        if (state < 0) return done("camera_status", true);
        if (state == 0 && FollowNowMs() - start >= 1000) { captured = true; break; }
        if (!ctx_->Worker().SleepMs(100)) return done("STOPPED", true);
      }
      if (!captured) return done("camera_timeout", true);
    }
    // ---- RECENTER：拍后回中 ----
    setState("RECENTER", "recentering"); publish();
    for (int attempt = 0; attempt < 3; ++attempt) {
      if (const char *e = check()) return done(e, true);
      const auto rc = v->ResetGimbal(mount);
      if (!rc || (uint64_t)rc != 0x600000006ULL || attempt == 2) break;
      if (!ctx_->Worker().SleepMs(200)) return done("STOPPED", true);
    }
    {
      const auto deadline = FollowNowMs() + 600;
      while (FollowNowMs() < deadline) {
        if (const char *e = check()) return done(e, true);
        if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return done("joystick",true);
        if (!ctx_->Worker().SleepMs(50)) return done("STOPPED", true);
      }
    }
    return done("SUCCESS", true);
  }

 private:
  void SetState(const char *state, const char *detail) {
    std::lock_guard<std::mutex> l(m_);
    state_ = state; detail_ = detail ? detail : "-";
  }
  void Publish() {
    if (!event_) return;
    BoxSearchStatus s;
    { std::lock_guard<std::mutex> l(m_); s.state = state_; s.id = id_; s.epoch = epoch_; s.detail = detail_; s.flownM = flownM_; }
    char buf[160];
    snprintf(buf, sizeof(buf), "TRK,BOX_EVT,%s,%llu,%llu,%.1f,%s\n",
             s.state.c_str(), (unsigned long long)s.id, (unsigned long long)s.epoch, s.flownM, s.detail.c_str());
    event_(buf);
  }
  FlightContext *ctx_ = nullptr; VisualTrackStore *tracks_ = nullptr; Event event_;
  std::atomic<bool> active_{false};
  std::atomic<bool> confirm_{false}; // BOX_GO 放行标志（仅 WAIT_CONFIRM 有意义）
  std::atomic<bool> pause_{false};   // BOX_PAUSE 请求标志：飞行阶段原地悬停等 BOX_RESUME
  mutable std::mutex m_;
  BoxSearchSettings settings_;
  std::function<void()> beginDetection_; std::function<int()> detectionState_;
  uint64_t id_ = 0, epoch_ = 0; float flownM_ = 0;
  std::string state_ = "IDLE", detail_ = "-";
  std::atomic<uint64_t> request_{0}, lease_{0};
};
} // namespace maicro