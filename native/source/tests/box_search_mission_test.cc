// 找箱拍照全流程单测(桩硬件, 不依赖 PSDK)。
// 覆盖: 参数边界 / 箱子连续帧确认 / 航向里程积分 / 全流程成功 /
//       超里程未找到 / 快门失败不重试 / 检测流失败 / 取消抢占。
// 注意: 任务有 3.5s 租约, 真机由网页 BOX_STAT 轮询续租;
//       单测用后台线程模拟该续租, 否则长流程会被判 link_lost。
#include <cassert>
#include <cmath>
#include <chrono>
#include <iostream>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "controller/BoxSearchMission.h"
#include "controller/TaskWorker.h"
using namespace maicro;

namespace {
// 构造一帧 suitcase 检测(640x480, 居中)。hFrac/wFrac 控制画面尺度。
VisionFrameResult BoxFrame(uint64_t stamp, float hFrac = 0.2f, float wFrac = 0.2f,
                           float conf = 0.9f) {
  VisionFrameResult frame;
  frame.frameId = static_cast<uint32_t>(stamp);
  frame.captureMs = stamp;
  frame.imageWidth = 640; frame.imageHeight = 480;
  VisionDetection d;
  d.classId = kBoxClassId; d.confidence = conf;
  d.cx = 320; d.cy = 240;
  d.width = wFrac * 640; d.height = hFrac * 480;
  frame.detections.push_back(d);
  return frame;
}

// 线程安全事件日志(任务线程写, 喂帧/断言线程读)。
class EventLog {
 public:
  void Push(const std::string &s) { std::lock_guard<std::mutex> l(m_); events_.push_back(s); }
  bool Has(const std::string &state) const {
    std::lock_guard<std::mutex> l(m_);
    const std::string needle = "TRK,BOX_EVT," + state + ",";
    for (const auto &e : events_) if (e.rfind(needle, 0) == 0) return true;
    return false;
  }
  bool Terminal() const {
    return Has("SUCCESS") || Has("FAILED") || Has("NOT_FOUND") || Has("STOPPED");
  }
  bool Wait(const std::string &state, unsigned timeoutMs = 8000) const {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
    while (std::chrono::steady_clock::now() < deadline) {
      if (Has(state)) return true;
      std::this_thread::sleep_for(std::chrono::milliseconds(20));
    }
    return Has(state);
  }
  size_t IndexOf(const std::string &state) const {
    std::lock_guard<std::mutex> l(m_);
    const std::string needle = "TRK,BOX_EVT," + state + ",";
    for (size_t i = 0; i < events_.size(); ++i) if (events_[i].rfind(needle, 0) == 0) return i + 1;
    return 0;
  }
 private:
  mutable std::mutex m_;
  std::vector<std::string> events_;
};

class FakeVehicle : public VehicleBase {
 public:
  float yaw = 120.f;                 // 默认已对准 120°, TURN 快速通过
  std::atomic<float> gimbalPitch{0.f}; float gimbalYaw = 120.f;
  std::atomic<uint8_t> rtk{34};
  int photoCalls = 0;                // StartTrackPhoto 调用次数(验证绝不重试)
  int photoState = 0;                // 0=idle 1=capturing -1=不可核实
  int64_t shutterRc = 0;             // 快门受理返回码
  bool telemetryOk = true;
  FlightControlOwner owner = FlightControlOwner::PSDK;
  int feedCalls = 0;
  VelocityVector lastVelocity{};

  int64_t InitVehicleObject(const ConfM3Gimbal *) override { return 0; }
  int64_t StartApplication(void) override { return 0; }
  void DeInitVehicleObject(void) override {}
  int64_t ResetGimbal(E_MaicroMountPosition) override { gimbalPitch = 0; return 0; }
  int64_t RotateGimbal(E_MaicroMountPosition, float32_t pitch, float32_t,
                       float32_t yawDelta, float64_t, bool relative) override {
    if (relative) { gimbalPitch.store(gimbalPitch.load()+pitch); gimbalYaw += yawDelta; }
    else { gimbalPitch = pitch; gimbalYaw = yawDelta; }
    return 0;
  }
  int64_t SetGimbalMode(E_MaicroMountPosition, E_MaicroGimbalMode) override { return 0; }
  bool IsFlightCtrlReady(void) override { return true; }
  int64_t StartFlightControl(void) override { owner = FlightControlOwner::PSDK; return 0; }
  int64_t StopFlightControl(void) override { owner = FlightControlOwner::RC; return 0; }
  FlightControlOwner ControlOwnerSnapshot() const override { return owner; }
  int64_t FlightControlTakeoff(void) override { return 0; }
  int64_t FlightControlLanding(void) override { return 0; }
  int64_t FlightControlConfirmLanding(void) override { return 0; }
  int64_t FlightControlGoHome(void) override { return 0; }
  int64_t FlyToPosition(const S_MaicroPosition &, float32_t, uint8_t) override { return 0; }
  uint8_t QueryFlyToMissionState(void) override { return 0; }
  float32_t QueryFlyToRemainDistance(void) override { return 0; }
  int64_t SetVelocityControlBody(void) override { return 0; }
  int64_t SetVelocityControlGround(void) override { return 0; }
  int64_t FeedVelocity(const VelocityVector &v, const VelocityLimits &) override {
    ++feedCalls; lastVelocity = v; return 0;
  }
  int64_t QueryDroneStatus(E_MaicroFlightStatus &s) override { s = MAICRO_FLIGHT_STATUS_IN_AIR; return 0; }
  int64_t QueryDroneDisplayMode(uint8_t &m) override { m = MAICRO_DISPLAY_MODE_NAVI_SDK_CTRL; return 0; }
  int64_t QueryDronePosition(S_MaicroPosition &p) override { p = {}; return 0; }
  int64_t QueryDroneRelativeHeight(float32_t &h) override { h = 3.f; return 0; }
  int64_t QueryDroneHeightFusion(float32_t &h) override { h = 3.f; return 0; }
  int64_t QueryGimbalAngles(S_MaicroGimbalAngles &a) override {
    a.pitch = gimbalPitch.load(); a.roll = 0; a.yaw = gimbalYaw; return 0;
  }
  int64_t QueryDroneYaw(float32_t &y) override { y = yaw; return 0; }
  int64_t QueryRtkSolution(uint8_t &s) override { s = 50; return 0; }
  bool ReadTelemetry(VehicleTelemetry &out) override {
    if (!telemetryOk) return false;
    out = {};
    out.status = MAICRO_FLIGHT_STATUS_IN_AIR;
    out.yawDeg = yaw;
    out.altitude = 3.f;out.position.latitude=32.;out.position.longitude=118.;
    out.rtkSolutionFresh=true;out.rtkSolution=rtk.load();out.velocityFresh=true;out.groundSpeed=0;
    return true;
  }
  int64_t StartTrackPhoto() override { ++photoCalls; return shutterRc; }
  int TrackPhotoState() override { return photoState; }
};

class FakeContext : public FlightContext {
 public:
  FakeVehicle vehicle;
  TaskWorker worker;
  FakeContext() { worker.Start("box-test", [](int) {}); }
  ~FakeContext() { worker.Stop(); }
  TaskWorker &Worker() override { return worker; }
  VehicleBase *Vehicle() override { return &vehicle; }
  bool Takeoff(bool *, bool) override { return true; }
  bool IsPositionSane(const S_MaicroPosition &) override { return true; }
  E_MaicroFlightStatus Status() override { return MAICRO_FLIGHT_STATUS_IN_AIR; }
  uint8_t DisplayMode() override { return MAICRO_DISPLAY_MODE_NAVI_SDK_CTRL; }
  void Notify(const std::string &) override {}
};

// 模拟网页 1s 轮询续租, 直到任务出现终态。
class LeaseKeeper {
 public:
  LeaseKeeper(BoxSearchMission &m, const EventLog &log) : stop_(false) {
    thread_ = std::thread([&, this] {
      while (!stop_.load()) {
        m.KeepAlive();
        if (log.Terminal()) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(300));
      }
    });
  }
  ~LeaseKeeper() { stop_ = true; if (thread_.joinable()) thread_.join(); }
 private:
  std::atomic<bool> stop_;
  std::thread thread_;
};
}  // namespace

int main() {
  { // Nadir alone, large image scale, stale track, NaN speed/pitch cannot authorize a shutter.
    VehicleTelemetry t{};t.velocityFresh=true;t.groundSpeed=0;
    VisualBox b{};b.seen=1000;b.klass=28;b.x=b.y=.5f;b.confidence=.9f;
    assert(BoxSearchMission::PhotoFramingReady(b,1000,28,-89,t));
    assert(!BoxSearchMission::PhotoFramingReady(b,1500,28,-89,t));
    assert(!BoxSearchMission::PhotoFramingReady(b,1000,0,-89,t));
    assert(!BoxSearchMission::PhotoFramingReady(b,1000,28,-30,t));
    b.x=.6;assert(!BoxSearchMission::PhotoFramingReady(b,1000,28,-89,t));b.x=.5;
    assert(!BoxSearchMission::PhotoFramingReady(b,1000,28,NAN,t));
    t.groundSpeed=NAN;assert(!BoxSearchMission::PhotoFramingReady(b,1000,28,-89,t));
  }
  { // Ground NE axes, camera yaw and near-nadir slowdown.
    VisualBox b{};b.x=b.y=.5f;
    auto v=BoxSearchMission::ImageServo(b,0,0,.3f);assert(std::abs(v.x-.3)<1e-5&&std::abs(v.y)<1e-5);
    v=BoxSearchMission::ImageServo(b,90,0,.3f);assert(std::abs(v.y-.3)<1e-5&&std::abs(v.x)<1e-5);
    v=BoxSearchMission::ImageServo(b,180,0,.3f);assert(std::abs(v.x+.3)<1e-5);
    v=BoxSearchMission::ImageServo(b,0,-90,.3f);assert(std::hypot(v.x,v.y)<.001);
    b.x=.7f;v=BoxSearchMission::ImageServo(b,0,-90,.3f);assert(v.y>0&&std::abs(v.x)<1e-5);
  }
  // ---- 参数边界 ----
  {
    BoxSearchSettings s;
    assert(s.Valid());s.targetClass=80;assert(!s.Valid());s.targetClass=-1;assert(!s.Valid());s.targetClass=28; // 默认: 120° / 100m / 1m/s / 0.45
    s.heading = 360.f; assert(!s.Valid());
    s.heading = -1.f; assert(!s.Valid());
    s = BoxSearchSettings{}; s.limitM = 4.9f; assert(!s.Valid());
    s.limitM = 100.1f; assert(!s.Valid());
    s = BoxSearchSettings{}; s.speed = 0.1f; assert(!s.Valid());
    s.speed = 2.1f; assert(!s.Valid());
    s = BoxSearchSettings{}; s.approachFraction = 0.1f; assert(!s.Valid());
    s.approachFraction = 0.7f; assert(!s.Valid());
  }
  // ---- 箱子确认: 3帧+600ms, 类别/置信度过滤 ----
  {
    VisualTrackStore store; store.Reset(7, kBoxClassId);
    BoxTargetSelector selector;
    uint64_t id = 0;
    for (uint64_t t = 1000; t <= 1600; t += 200) {
      const auto snap = store.Update(BoxFrame(t), t);
      id = selector.Update(snap, t);
      if (t < 1600) assert(id == 0);  // 1000/1200/1400 三帧但仅持续400ms
    }
    assert(id != 0);  // 1600: 4帧持续600ms → 确认
    // A tracker prediction in fresh empty frames is not repeated YOLO evidence.
    VisualTrackStore missing;missing.Reset(70,kBoxClassId);BoxTargetSelector missingSel;
    for(uint64_t t=1000;t<=1800;t+=200){auto frame=BoxFrame(t);if(t>1000)frame.detections.clear();
      const auto snap=missing.Update(frame,t);assert(missingSel.Update(snap,t)==0);}
    // 低置信度不确认
    VisualTrackStore low; low.Reset(8, kBoxClassId);
    BoxTargetSelector lowSel;
    for (uint64_t t = 2000; t <= 2800; t += 200) {
      const auto snap = low.Update(BoxFrame(t, 0.2f, 0.2f, 0.2f), t);
      assert(lowSel.Update(snap, t) == 0);
    }
    // 人员类别不进箱子选择器
    VisualTrackStore person; person.Reset(9, 0);
    BoxTargetSelector personSel;
    VisionFrameResult pf = BoxFrame(3000); pf.detections[0].classId = 0;
    for (uint64_t t = 3000; t <= 3800; t += 200) {
      pf.captureMs = t; pf.frameId = (uint32_t)t;
      const auto snap = person.Update(pf, t);
      assert(personSel.Update(snap, t) == 0);
    }
  }
  // ---- 里程积分: 120° → x负(南) y正(东); 实测地速取大 ----
  {
    BoxSearchWalk walk(120.f);
    VehicleTelemetry t{};
    const auto v = walk.Step(0.1f, 1.f, t);
    assert(std::abs(v.x - (-0.5f)) < 1e-4f);
    assert(std::abs(v.y - 0.8660254f) < 1e-4f);
    assert(v.z == 0.f);
    assert(std::abs(walk.Flown() - 0.1f) < 1e-4f);
    t.velocityFresh = true; t.groundSpeed = 2.f;
    walk.Step(0.1f, 1.f, t);
    assert(std::abs(walk.Flown() - 0.3f) < 1e-4f);  // max(0.1, 0.2)
  }
  // ---- 全流程成功: 转向→搜索→确认→接近→俯拍→快门一次→SUCCESS ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(100, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    int detectionCalls = 0;
    assert(mission.Reserve(s, [&] { ++detectionCalls; }, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      // 任务进入 SEARCH 后开始喂帧: 小箱确认 → FOUND 后换大箱触发接近到位
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 15000) {
        const auto now = FollowNowMs();
        const bool approached = events.Has("FOUND");
        if(approached)ctx.vehicle.gimbalPitch=-89.f;
        store.Update(BoxFrame(now, approached ? 0.5f : 0.2f), now);
        if (events.Terminal()) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
      }
    });
    const bool ok = mission.Run();
    feeder.join();
    assert(ok);
    assert(detectionCalls == 1);
    assert(ctx.vehicle.photoCalls == 1);  // 快门恰一次
    assert(events.Has("TURN") && events.Has("AIM") && events.Has("SEARCH"));
    assert(events.Has("FOUND") && events.Has("APPROACH") && events.Has("SHOOT"));
    assert(events.Has("SUCCESS"));
    const auto status = mission.Status();
    assert(status.state == "SUCCESS");
    assert(status.id != 0 && status.epoch == 100);
    assert(!mission.Active());
    assert(ctx.vehicle.owner == FlightControlOwner::RC);  // 控制权已释放
    // PITCH_DOWN 必须先于 SHOOT
    const size_t holdIdx = events.IndexOf("HOVER"), shootIdx = events.IndexOf("SHOOT");
    assert(!events.Has("PITCH_DOWN") && holdIdx && shootIdx > holdIdx);
  }
  // ---- 超里程未找到: limit=5m speed=2m/s, 不喂箱子 → NOT_FOUND ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(200, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.limitM = 5.f; s.speed = 2.f;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::atomic<bool> feed{true};
    std::thread video([&]{while(feed){auto f=BoxFrame(FollowNowMs());f.detections.clear();store.Update(f,FollowNowMs());std::this_thread::sleep_for(std::chrono::milliseconds(80));}});
    const bool ok = mission.Run();feed=false;video.join();
    assert(!ok);
    assert(events.Has("NOT_FOUND"));
    assert(!events.Has("SUCCESS"));
    assert(ctx.vehicle.photoCalls == 0);
    const auto status = mission.Status();
    assert(status.state == "NOT_FOUND");
    assert(status.flownM >= 5.f);
    assert(ctx.vehicle.owner == FlightControlOwner::RC);
  }
  // ---- 快门失败: 报 camera_shutter, 绝不重试 ----
  {
    FakeContext ctx;
    ctx.vehicle.shutterRc = -1;ctx.vehicle.rtk=50;
    VisualTrackStore store; store.Reset(300, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    assert(mission.Reserve(BoxSearchSettings{}, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 15000) {
        const auto now = FollowNowMs();
        if(events.Has("FOUND"))ctx.vehicle.gimbalPitch=-89.f;
        store.Update(BoxFrame(now, events.Has("FOUND") ? 0.5f : 0.2f), now);
        if (events.Terminal()) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
      }
    });
    const bool ok = mission.Run();
    feeder.join();
    assert(!ok);
    assert(ctx.vehicle.photoCalls == 1);  // 失败也不重试
    const auto status = mission.Status();
    assert(status.state == "FAILED" && status.detail == "camera_shutter");
  }
  // ---- 检测流失败: SEARCH 立即报 box_detection_failed ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(400, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    assert(mission.Reserve(BoxSearchSettings{}, [] {}, [] { return -1; }) == nullptr);
    assert(!mission.Run());
    const auto status = mission.Status();
    assert(status.state == "FAILED" && status.detail == "box_detection_failed");
    assert(ctx.vehicle.photoCalls == 0);
  }
  // ---- 取消抢占: 搜索中 Cancel → STOPPED, 不再拍照 ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(500, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    assert(mission.Reserve(BoxSearchSettings{}, [] {}, [] { return 1; }) == nullptr);
    std::thread canceller([&] {
      if (events.Wait("DETECT_START")) mission.Cancel();
    });
    const bool ok = mission.Run();
    canceller.join();
    assert(!ok);
    assert(events.Has("STOPPED"));
    assert(ctx.vehicle.photoCalls == 0);
    assert(ctx.vehicle.owner == FlightControlOwner::RC);
  }
  { // An initially fresh empty frame that stops updating must halt translation.
    FakeContext ctx;VisualTrackStore store;store.Reset(550,kBoxClassId);BoxSearchMission mission;EventLog events;
    mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&s){events.Push(s);});
    assert(!mission.Reserve(BoxSearchSettings{},[&]{auto f=BoxFrame(FollowNowMs());f.detections.clear();store.Update(f,FollowNowMs());},[]{return 1;}));
    LeaseKeeper keeper(mission,events);assert(!mission.Run());
    assert(mission.Status().detail=="video_stale");assert(!ctx.vehicle.photoCalls);
  }
  { // Reject no-solution before acquiring control; Float and FIX succeed above.
    FakeContext ctx;ctx.vehicle.rtk=0;VisualTrackStore store;BoxSearchMission mission;mission.Configure(&ctx,&store);
    assert(!mission.Reserve(BoxSearchSettings{},[]{},[]{return 1;}));mission.Cancel();
    BoxSearchSettings strict;strict.navigation=VisionNavigationPolicy::FloatOrFix;
    assert(std::string(mission.Reserve(strict,[]{},[]{return 1;}))=="rtk_solution_unusable");
    assert(!ctx.vehicle.photoCalls);
  }
  { // Confirmed manual ROI bypasses compass turn/search, but keeps framing and one-shot photo guards.
    FakeContext ctx;ctx.vehicle.rtk=0;ctx.vehicle.gimbalPitch=-89;VisualTrackStore store;store.Reset(777,-2);
    const auto stamp=FollowNowMs();store.UpdateManual(777,99,stamp,1,640,480,.5f,.5f,.2f,.2f,.99f,true);
    BoxSearchMission mission;EventLog events;mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&s){events.Push(s);});
    BoxSearchSettings settings;settings.targetClass=-2;settings.manualEpoch=777;settings.manualId=99;
    assert(!mission.Reserve(settings,[]{assert(false&&"manual ROI must not restart detection");},[]{return 1;}));
    LeaseKeeper keeper(mission,events);std::atomic<bool>finished{false};
    std::thread frames([&]{while(!finished){auto now=FollowNowMs();store.UpdateManual(777,99,now,2,640,480,.5f,.5f,.2f,.2f,.99f,true);std::this_thread::sleep_for(std::chrono::milliseconds(50));}});
    assert(mission.Run());finished=true;frames.join();assert(ctx.vehicle.photoCalls==1);assert(!events.Has("TURN")&&!events.Has("AIM")&&!events.Has("SEARCH"));
  }
  // ---- 遥测不可用: Reserve 直接拒绝 ----
  {
    FakeContext ctx;
    ctx.vehicle.telemetryOk = false;
    VisualTrackStore store; store.Reset(600, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    assert(std::string(mission.Reserve(BoxSearchSettings{}, [] {}, [] { return 1; })) == "telemetry");
  }
  // ---- confirm gate: waitConfirm=1 hover at WAIT_CONFIRM, BOX_GO releases approach ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(700, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    s.waitConfirm = true;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 20000) {
        const auto now = FollowNowMs();
        const bool approached = events.Has("FOUND");
        if (approached) ctx.vehicle.gimbalPitch = -89.f;
        store.Update(BoxFrame(now, approached ? 0.5f : 0.2f), now);
        if (events.Terminal()) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
      }
    });
    std::thread operatorThread([&] {
      if (!events.Wait("WAIT_CONFIRM", 15000)) return;
      // Hold ~600ms: mission must stay hovering with zero velocity and no shutter.
      std::this_thread::sleep_for(std::chrono::milliseconds(600));
      assert(ctx.vehicle.photoCalls == 0);
      assert(!events.Has("APPROACH"));
      assert(ctx.vehicle.lastVelocity.x == 0.f && ctx.vehicle.lastVelocity.y == 0.f &&
             ctx.vehicle.lastVelocity.z == 0.f);
      assert(mission.Status().state == "WAIT_CONFIRM");
      assert(mission.Status().detail == "await_operator");
      mission.Confirm();  // web BOX_GO
    });
    const bool ok = mission.Run();
    operatorThread.join();
    feeder.join();
    assert(ok);
    assert(ctx.vehicle.photoCalls == 1);
    assert(events.Has("WAIT_CONFIRM") && events.Has("APPROACH") && events.Has("SUCCESS"));
    assert(events.IndexOf("WAIT_CONFIRM") < events.IndexOf("APPROACH"));
    assert(mission.Status().state == "SUCCESS");
    assert(ctx.vehicle.owner == FlightControlOwner::RC);
  }
  // ---- confirm gate: Cancel while waiting -> STOPPED, no shutter, control released ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(701, kBoxClassId);
    std::atomic<bool> runOk{false};
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    s.waitConfirm = true;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 15000) {
        const auto now = FollowNowMs();
        store.Update(BoxFrame(now), now);
        if (events.Terminal()) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
      }
    });
    std::thread runner([&] { runOk = mission.Run(); });
    assert(events.Wait("WAIT_CONFIRM", 15000));
    std::this_thread::sleep_for(std::chrono::milliseconds(300));
    assert(ctx.vehicle.photoCalls == 0);
    mission.Cancel();
    runner.join();
    feeder.join();
    const bool ok = runOk.load();
    assert(!ok);
    assert(events.Has("STOPPED"));
    assert(!events.Has("APPROACH") && !events.Has("SHOOT") && !events.Has("SUCCESS"));
    assert(ctx.vehicle.photoCalls == 0);
    assert(mission.Status().state == "STOPPED");
    assert(ctx.vehicle.owner == FlightControlOwner::RC);
  }
  // ---- confirm gate: lease expires while waiting (web polling stops) -> FAILED/link_lost ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(702, kBoxClassId);
    std::atomic<bool> runOk{false};
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    s.waitConfirm = true;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    // Manual lease keeper: renew until WAIT_CONFIRM appears, then stop (simulates lost link).
    std::atomic<bool> renew{true};
    std::thread keeperThread([&] {
      while (renew.load()) {
        mission.KeepAlive();
        if (events.Has("WAIT_CONFIRM")) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(200));
      }
    });
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 15000) {
        const auto now = FollowNowMs();
        store.Update(BoxFrame(now), now);
        if (events.Terminal()) break;
        std::this_thread::sleep_for(std::chrono::milliseconds(80));
      }
    });
    std::thread runner([&] { runOk = mission.Run(); });
    assert(events.Wait("WAIT_CONFIRM", 15000));
    renew = false;
    keeperThread.join();
    // No KeepAlive from here: 3.5s lease must expire inside the wait loop.
    runner.join();
    feeder.join();
    const bool ok = runOk.load();
    assert(!ok);
    assert(events.Has("FAILED"));
    assert(mission.Status().state == "FAILED");
    assert(mission.Status().detail == "link_lost");
    assert(!events.Has("APPROACH") && !events.Has("SHOOT"));
    assert(ctx.vehicle.photoCalls == 0);
    assert(ctx.vehicle.owner == FlightControlOwner::RC);
  }
  std::cout << "BOX_SEARCH_MISSION_TEST_OK\n";
  return 0;
}