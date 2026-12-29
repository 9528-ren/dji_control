// 视觉跟踪"点选换目标"单测(桩硬件, 不依赖 PSDK)。
// 验证: 跟踪中再次 Reserve+Post(模拟 App/网页点框 FOLLOW_START) →
//       旧 Run 以 STOPPED(旧id) 收尾且不清选中 → 新 Run 无缝跟新 id;
//       侦察搜索中点选同样可抢占; 全程无 target_lost/link_lost/authority。
// 租约: Reserve 给 10s, 后台线程模拟 FOLLOW_PING 续租。
#include <atomic>
#include <cassert>
#include <chrono>
#include <cmath>
#include <functional>
#include <iostream>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "controller/VisualFollowMission.h"
#include "controller/TaskWorker.h"
using namespace maicro;

namespace {
// 一帧两人检测(640x480), x1/x2 为画面横向位置(0..1)。
VisionFrameResult PeopleFrame(uint64_t stamp, float x1, float x2) {
  VisionFrameResult f;
  f.frameId = static_cast<uint32_t>(stamp);
  f.captureMs = stamp;
  f.imageWidth = 640; f.imageHeight = 480;
  for (float x : {x1, x2}) {
    VisionDetection d;
    d.classId = 0; d.confidence = 0.9f;
    d.cx = x * 640; d.cy = 240;
    d.width = 0.2f * 640; d.height = 0.2f * 480;
    f.detections.push_back(d);
  }
  return f;
}
VisionFrameResult OnePersonFrame(uint64_t stamp, float x) {
  VisionFrameResult f;
  f.frameId = static_cast<uint32_t>(stamp);
  f.captureMs = stamp;
  f.imageWidth = 640; f.imageHeight = 480;
  VisionDetection d;
  d.classId = 0; d.confidence = 0.9f;
  d.cx = x * 640; d.cy = 240;
  d.width = 0.15f * 640; d.height = 0.2f * 480;
  f.detections.push_back(d);
  return f;
}

// 线程安全事件日志, 支持按完整前缀(含 id/epoch)匹配与排序。
class EventLog {
 public:
  void Push(const std::string &s) { std::lock_guard<std::mutex> l(m_); events_.push_back(s); }
  bool HasPrefix(const std::string &p) const {
    std::lock_guard<std::mutex> l(m_);
    for (const auto &e : events_) if (e.rfind(p, 0) == 0) return true;
    return false;
  }
  bool Has(const std::string &state) const { return HasPrefix("TRK,FOLLOW_EVT," + state + ","); }
  bool WaitPrefix(const std::string &p, unsigned timeoutMs = 10000) const {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
    while (std::chrono::steady_clock::now() < deadline) {
      if (HasPrefix(p)) return true;
      std::this_thread::sleep_for(std::chrono::milliseconds(20));
    }
    return HasPrefix(p);
  }
  bool Wait(const std::string &state, unsigned timeoutMs = 10000) const {
    return WaitPrefix("TRK,FOLLOW_EVT," + state + ",", timeoutMs);
  }
  size_t IndexOfPrefix(const std::string &p) const {
    std::lock_guard<std::mutex> l(m_);
    for (size_t i = 0; i < events_.size(); ++i) if (events_[i].rfind(p, 0) == 0) return i + 1;
    return 0;
  }
  // 最后一次出现的序号(0=从未出现); 用于等待"切换之后再次出现"的事件。
  size_t LastIndexOfPrefix(const std::string &p) const {
    std::lock_guard<std::mutex> l(m_);
    size_t last = 0;
    for (size_t i = 0; i < events_.size(); ++i) if (events_[i].rfind(p, 0) == 0) last = i + 1;
    return last;
  }
  bool WaitIndexAfter(const std::string &p, size_t after, unsigned timeoutMs = 10000) const {
    const auto deadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(timeoutMs);
    while (std::chrono::steady_clock::now() < deadline) {
      if (LastIndexOfPrefix(p) > after) return true;
      std::this_thread::sleep_for(std::chrono::milliseconds(20));
    }
    return LastIndexOfPrefix(p) > after;
  }
  std::string Line(const std::string &state, uint64_t id, uint64_t epoch) const {
    return "TRK,FOLLOW_EVT," + state + "," + std::to_string(id) + "," + std::to_string(epoch);
  }
 private:
  mutable std::mutex m_;
  std::vector<std::string> events_;
};

class FakeVehicle : public VehicleBase {
 public:
  float yaw = 120.f;
  std::atomic<float> gimbalPitch{0.f}; float gimbalYaw = 120.f;
  FlightControlOwner owner = FlightControlOwner::PSDK;
  VelocityVector lastVelocity{};
  std::atomic<float> lastYawRate{0.f};
  std::atomic<int> feedCalls{0};

  int64_t InitVehicleObject(const ConfM3Gimbal *) override { return 0; }
  int64_t StartApplication(void) override { return 0; }
  void DeInitVehicleObject(void) override {}
  int64_t ResetGimbal(E_MaicroMountPosition) override { gimbalPitch = 0; return 0; }
  int64_t RotateGimbal(E_MaicroMountPosition, float32_t pitch, float32_t,
                       float32_t yawDelta, float64_t, bool relative) override {
    if (relative) { gimbalPitch.store(gimbalPitch.load() + pitch); gimbalYaw += yawDelta; }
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
    ++feedCalls; lastVelocity = v; lastYawRate.store(v.yaw); return 0;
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
    out = {};
    out.status = MAICRO_FLIGHT_STATUS_IN_AIR;
    out.yawDeg = yaw;
    out.altitude = 3.f;
    out.position.latitude = 32.; out.position.longitude = 118.;
    out.rtkSolutionFresh = true; out.rtkSolution = 50;
    out.velocityFresh = true; out.groundSpeed = 0;
    return true;
  }
};

// 共享单槽执行器 + generation 令牌, 模拟 FlightController 的 Execute 语义。
class TestContext : public FlightContext {
 public:
  FakeVehicle vehicle;
  TaskWorker worker;
  std::function<void(int)> execute;
  TestContext() {
    worker.Start("follow-retarget-test", [this](int cmd) { if (execute) execute(cmd); });
  }
  ~TestContext() { worker.Stop(); }
  TaskWorker &Worker() override { return worker; }
  VehicleBase *Vehicle() override { return &vehicle; }
  bool Takeoff(bool *, bool) override { return true; }
  bool IsPositionSane(const S_MaicroPosition &) override { return true; }
  E_MaicroFlightStatus Status() override { return MAICRO_FLIGHT_STATUS_IN_AIR; }
  uint8_t DisplayMode() override { return MAICRO_DISPLAY_MODE_NAVI_SDK_CTRL; }
  void Notify(const std::string &) override {}
};

// 模拟 App 1s FOLLOW_PING 续租。
class LeaseKeeper {
 public:
  explicit LeaseKeeper(VisualFollowMission &m) : stop_(false) {
    thread_ = std::thread([&, this] {
      while (!stop_.load()) {
        m.KeepAlive();
        std::this_thread::sleep_for(std::chrono::milliseconds(400));
      }
    });
  }
  ~LeaseKeeper() { stop_ = true; if (thread_.joinable()) thread_.join(); }
 private:
  std::atomic<bool> stop_;
  std::thread thread_;
};

// 与 FlightController 相同的命令号约定: 1=VISUAL_FOLLOW, 2=VISUAL_FOLLOW_STOP。
constexpr int kCmdFollow = 1;
constexpr int kCmdFollowStop = 2;

struct Harness {
  TestContext ctx;
  VisualTrackStore store;
  VisualFollowMission mission;
  EventLog events;
  std::atomic<uint64_t> generation{0};
  std::atomic<bool> busy{false};
  FollowSettings settings;

  explicit Harness(uint64_t epoch) {
    store.Reset(epoch, 0);
    mission.Configure(&ctx, &store);
    mission.SetEvent([this](const std::string &s) { events.Push(s); });
    ctx.execute = [this](int cmd) {
      if (ctx.worker.ExecutingToken() != generation.load()) return;
      if (cmd != kCmdFollow && busy.exchange(false)) {
        mission.Cancel();
        mission.ReportStopped();
      }
      if (cmd == kCmdFollow) {
        mission.Run();
        if (ctx.worker.ExecutingToken() == generation.load()) busy = false;
      }
    };
  }
  // 模拟 RequestVisualFollow: Reserve 成功后 ++generation 并 Post。
  const char *Request(uint64_t epoch, uint64_t id) {
    const char *err = mission.Reserve(epoch, id, settings);
    if (err) return err;
    busy = true;
    const auto gen = generation.load() + 1;
    generation.store(gen);
    ctx.worker.Post(kCmdFollow, gen);
    return nullptr;
  }
  const char *RequestRecon(const ReconRequest &r) {
    const char *err = mission.ReserveRecon(r, settings);
    if (err) return err;
    busy = true;
    const auto gen = generation.load() + 1;
    generation.store(gen);
    ctx.worker.Post(kCmdFollow, gen);
    return nullptr;
  }
  void Stop() {
    const auto gen = generation.load() + 1;
    generation.store(gen);
    ctx.worker.Post(kCmdFollowStop, gen);
  }
};
}  // namespace

int main() {
  // ---- 参数/新鲜度拒绝 ----
  {
    Harness h(800);
    FollowSettings bad = h.settings; bad.speed = 3.f;
    assert(std::string(h.mission.Reserve(800, 1, bad)) == "follow_args");
    assert(std::string(h.mission.Reserve(801, 1, h.settings)) == "target_stale");
    assert(std::string(h.mission.Reserve(800, 99, h.settings)) == "target_stale");
    assert(!h.mission.Active());
  }
  // ---- 核心: 跟踪 A 中点选 B → 旧 Run STOPPED(A) → 新 Run TRACKING(B) ----
  {
    Harness h(900);
    LeaseKeeper keeper(h.mission);
    std::atomic<bool> feed{true};
    std::thread feeder([&] {
      while (feed.load()) {
        const auto now = FollowNowMs();
        h.store.Update(PeopleFrame(now, 0.35f, 0.65f), now);
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
      }
    });
    std::this_thread::sleep_for(std::chrono::milliseconds(250));
    const auto snap = h.store.Snapshot();
    assert(snap.boxes.size() == 2);
    const uint64_t idA = snap.boxes[0].id, idB = snap.boxes[1].id;
    assert(idA != 0 && idB != 0 && idA != idB);

    assert(h.Request(900, idA) == nullptr);
    assert(h.events.WaitPrefix(h.events.Line("TRACKING", idA, 900)));
    assert(h.busy.load() && h.mission.Active());
    assert(h.store.Selected() == idA);
    std::this_thread::sleep_for(std::chrono::milliseconds(300));
    // A 在画面左侧(x=0.35): 期望机头向左修正(yaw 速率负)。
    assert(h.ctx.vehicle.lastYawRate.load() < 0.f);

    // 跟踪中点选 B(模拟 FOLLOW_START epoch,idB): 不被 busy 拒绝。
    assert(h.Request(900, idB) == nullptr);
    assert(h.events.WaitPrefix(h.events.Line("TRACKING", idB, 900)));
    assert(h.events.HasPrefix(h.events.Line("STOPPED", idA, 900)));
    assert(h.events.IndexOfPrefix(h.events.Line("STOPPED", idA, 900)) <
           h.events.IndexOfPrefix(h.events.Line("TRACKING", idB, 900)));
    assert(h.store.Selected() == idB);
    assert(h.mission.Active() && h.busy.load());
    std::this_thread::sleep_for(std::chrono::milliseconds(300));
    // B 在画面右侧(x=0.65): 机头向右修正(yaw 速率正), 证明控制律已切到 B。
    assert(h.ctx.vehicle.lastYawRate.load() > 0.f);
    // 换目标全程不得出现丢目标/失联/控制权异常。
    assert(!h.events.Has("target_lost") && !h.events.Has("link_lost") &&
           !h.events.Has("stream_changed") && !h.events.Has("authority") &&
           !h.events.Has("telemetry"));

    // 再点回 A: 双向切换同样成立(等待 STOPPED(B) 之后再次出现 TRACKING(A))。
    assert(h.Request(900, idA) == nullptr);
    assert(h.events.WaitPrefix(h.events.Line("STOPPED", idB, 900)));
    const size_t stoppedBIdx = h.events.IndexOfPrefix(h.events.Line("STOPPED", idB, 900));
    assert(h.events.WaitIndexAfter(h.events.Line("TRACKING", idA, 900), stoppedBIdx));
    assert(h.store.Selected() == idA);
    assert(h.mission.Active() && h.busy.load());

    h.Stop();
    const size_t trackingAIdx = h.events.LastIndexOfPrefix(h.events.Line("TRACKING", idA, 900));
    assert(h.events.WaitIndexAfter(h.events.Line("STOPPED", idA, 900), trackingAIdx));
    feed = false; feeder.join();
    assert(!h.mission.Active());
    assert(!h.busy.load());
    assert(h.ctx.vehicle.owner == FlightControlOwner::RC);
  }
  // ---- 侦察搜索中点选抢占: RECON_SEARCH 阶段直接 Reserve 指定人 ----
  {
    Harness h(950);
    LeaseKeeper keeper(h.mission);
    std::atomic<bool> feed{true};
    // 人在画面边缘(x=0.95): 侦察选择器(|x-0.5|<=0.4)不会自动锁定,
    // 保证抢占发生在搜索阶段而非锁定之后。
    std::thread feeder([&] {
      while (feed.load()) {
        const auto now = FollowNowMs();
        h.store.Update(OnePersonFrame(now, 0.95f), now);
        std::this_thread::sleep_for(std::chrono::milliseconds(60));
      }
    });
    std::this_thread::sleep_for(std::chrono::milliseconds(250));
    const auto snap = h.store.Snapshot();
    assert(snap.boxes.size() == 1);
    const uint64_t id = snap.boxes[0].id;

    ReconRequest r;
    r.heading = 120.f;
    r.beginDetection = [] {};
    r.detectionState = [] { return 1; };
    assert(h.RequestRecon(r) == nullptr);
    assert(h.events.Wait("RECON_SEARCH"));
    assert(!h.events.Has("RECON_LOCKED"));
    std::this_thread::sleep_for(std::chrono::milliseconds(200));
    assert(!h.events.Has("RECON_LOCKED"));

    // 搜索中人工点选 → 抢占侦察, 直接跟指定目标。
    assert(h.Request(950, id) == nullptr);
    assert(h.events.WaitPrefix(h.events.Line("TRACKING", id, 950)));
    assert(!h.events.Has("RECON_LOCKED"));
    assert(h.store.Selected() == id);
    assert(h.mission.Active());

    h.Stop();
    assert(h.events.WaitPrefix(h.events.Line("STOPPED", id, 950)));
    feed = false; feeder.join();
    assert(!h.mission.Active());
    assert(h.ctx.vehicle.owner == FlightControlOwner::RC);
  }
  std::cout << "FOLLOW_RETARGET_TEST_OK\n";
  return 0;
}