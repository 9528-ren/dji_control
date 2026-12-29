// 找箱任务暂停/恢复单测(桩硬件, 不依赖 PSDK; 独立文件, 不入 git)。
// 覆盖: SEARCH 暂停悬停不终态 / 恢复继续直至 SUCCESS / WAIT_CONFIRM 暂停恢复 /
//       SHOOT 后拒绝暂停 / 暂停中断续租仍 link_lost 刹停 / 未激活与未暂停的拒绝。
#include <cassert>
#include <atomic>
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

class EventLog {
 public:
  void Push(const std::string &s) { std::lock_guard<std::mutex> l(m_); events_.push_back(s); }
  bool Has(const std::string &state) const {
    std::lock_guard<std::mutex> l(m_);
    const std::string needle = "TRK,BOX_EVT," + state + ",";
    for (const auto &e : events_) if (e.rfind(needle, 0) == 0) return true;
    return false;
  }
  bool HasDetail(const std::string &state, const std::string &detail) const {
    std::lock_guard<std::mutex> l(m_);
    const std::string needle = "TRK,BOX_EVT," + state + ",";
    for (const auto &raw : events_) {
      std::string e = raw;
      if (!e.empty() && e.back() == '\n') e.pop_back();
      if (e.rfind(needle, 0) == 0 && e.size() > detail.size() &&
          e.compare(e.size() - detail.size() - 1, detail.size() + 1, "," + detail) == 0) return true;
    }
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
  float yaw = 120.f;
  std::atomic<float> gimbalPitch{0.f}; float gimbalYaw = 120.f;
  std::atomic<uint8_t> rtk{34};
  int photoCalls = 0;
  int photoState = 0;
  int64_t shutterRc = 0;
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
  FakeContext() { worker.Start("box-pause-test", [](int) {}); }
  ~FakeContext() { worker.Stop(); }
  TaskWorker &Worker() override { return worker; }
  VehicleBase *Vehicle() override { return &vehicle; }
  bool Takeoff(bool *, bool) override { return true; }
  bool IsPositionSane(const S_MaicroPosition &) override { return true; }
  E_MaicroFlightStatus Status() override { return MAICRO_FLIGHT_STATUS_IN_AIR; }
  uint8_t DisplayMode() override { return MAICRO_DISPLAY_MODE_NAVI_SDK_CTRL; }
  void Notify(const std::string &) override {}
};

// 模拟网页续租; keep=false 时不续租(验证暂停中失联照样刹停)。
class LeaseKeeper {
 public:
  LeaseKeeper(BoxSearchMission &m, const EventLog &log, bool keep = true) : stop_(false) {
    thread_ = std::thread([&, this, keep] {
      while (!stop_.load()) {
        if (keep) m.KeepAlive();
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
void SleepMs(unsigned ms) { std::this_thread::sleep_for(std::chrono::milliseconds(ms)); }
}  // namespace

int main() {
  // ---- 1. SEARCH 中暂停: PAUSED 事件、原地悬停(零速)、不终态; 恢复后继续直至 SUCCESS ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(100, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    assert(!mission.Pause());   // 未激活拒绝(Reserve 之前, 无竞态)
    assert(!mission.Resume());
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 25000) {
        const auto now = FollowNowMs();
        const bool approached = events.Has("FOUND");
        if (approached) ctx.vehicle.gimbalPitch = -89.f;
        store.Update(BoxFrame(now, approached ? 0.5f : 0.2f), now);
        if (events.Terminal()) break;
        SleepMs(80);
      }
    });
    std::thread controller([&] {
      assert(events.Wait("SEARCH"));
      assert(mission.Pause());
      assert(events.Wait("PAUSED"));
      SleepMs(1200);
      assert(!events.Terminal());          // 暂停不结束任务
      assert(mission.Paused());
      assert(ctx.vehicle.lastVelocity.x == 0.f && ctx.vehicle.lastVelocity.y == 0.f &&
             ctx.vehicle.lastVelocity.yaw == 0.f);  // 原地悬停
      assert(mission.Resume());
      assert(!mission.Resume());           // 已恢复后再 Resume 拒绝
      assert(!mission.Paused());
    });
    const bool ok = mission.Run();
    feeder.join(); controller.join();
    assert(ok);
    assert(ctx.vehicle.photoCalls == 1);
    assert(events.Has("PAUSED") && events.HasDetail("SEARCH", "resumed"));
    assert(events.IndexOf("PAUSED") < events.IndexOf("SUCCESS"));
    assert(events.Has("SUCCESS"));
  }
  // ---- 2. WAIT_CONFIRM 中暂停/恢复: 恢复后仍等 BOX_GO, 确认后成功 ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(200, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f; s.waitConfirm = true;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 25000) {
        const auto now = FollowNowMs();
        const bool approached = events.HasDetail("FOUND", "operator_confirmed");
        if (approached) ctx.vehicle.gimbalPitch = -89.f;
        store.Update(BoxFrame(now, approached ? 0.5f : 0.2f), now);
        if (events.Terminal()) break;
        SleepMs(80);
      }
    });
    std::thread controller([&] {
      assert(events.Wait("WAIT_CONFIRM"));
      assert(mission.Pause());
      assert(events.Wait("PAUSED"));
      SleepMs(800);
      assert(!events.Terminal());
      assert(mission.Resume());
      SleepMs(300);
      assert(mission.Status().state == "WAIT_CONFIRM");  // 恢复后仍在等确认
      mission.Confirm();
    });
    const bool ok = mission.Run();
    feeder.join(); controller.join();
    assert(ok);
    assert(ctx.vehicle.photoCalls == 1);
    assert(events.HasDetail("WAIT_CONFIRM", "resumed"));
    assert(events.HasDetail("FOUND", "operator_confirmed"));
    assert(events.Has("SUCCESS"));
  }
  // ---- 3. SHOOT 后拒绝暂停: 快门已触发必须走完收尾 ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(300, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events);
    std::thread feeder([&] {
      if (!events.Wait("DETECT_START")) return;
      const auto t0 = FollowNowMs();
      while (FollowNowMs() - t0 < 25000) {
        const auto now = FollowNowMs();
        const bool approached = events.Has("FOUND");
        if (approached) ctx.vehicle.gimbalPitch = -89.f;
        store.Update(BoxFrame(now, approached ? 0.5f : 0.2f), now);
        if (events.Terminal()) break;
        SleepMs(80);
      }
    });
    std::thread controller([&] {
      assert(events.Wait("WAIT_PHOTO", 15000));
      assert(!mission.Pause());            // SHOOT/WAIT_PHOTO 阶段拒绝
      assert(!mission.Paused());
    });
    const bool ok = mission.Run();
    feeder.join(); controller.join();
    assert(ok);
    assert(!events.Has("PAUSED"));
    assert(events.Has("SUCCESS"));
  }
  // ---- 4. 暂停中停止续租: 3.5s 租约到期照样 link_lost 刹停 ----
  {
    FakeContext ctx;
    VisualTrackStore store; store.Reset(400, kBoxClassId);
    BoxSearchMission mission;
    mission.Configure(&ctx, &store);
    EventLog events;
    mission.SetEvent([&](const std::string &s) { events.Push(s); });
    BoxSearchSettings s; s.heading = 120.f; s.limitM = 100.f; s.speed = 1.f;
    assert(mission.Reserve(s, [] {}, [] { return 1; }) == nullptr);
    LeaseKeeper keeper(mission, events, false);  // 不续租
    std::atomic<bool> feed{true};
    std::thread video([&] {
      while (feed) {
        auto f = BoxFrame(FollowNowMs()); f.detections.clear();
        store.Update(f, FollowNowMs());
        SleepMs(80);
      }
    });
    std::thread controller([&] {
      assert(events.Wait("SEARCH"));
      assert(mission.Pause());
      assert(events.Wait("PAUSED"));
    });
    const bool ok = mission.Run();
    feed = false; video.join(); controller.join();
    assert(!ok);
    assert(events.HasDetail("FAILED", "link_lost"));
    assert(ctx.vehicle.photoCalls == 0);
    assert(ctx.vehicle.owner == FlightControlOwner::RC);  // 控制权已释放
  }
  std::cout << "BOX_PAUSE_TEST_OK" << std::endl;
  return 0;
}
