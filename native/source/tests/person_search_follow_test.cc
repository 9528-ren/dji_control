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
    const std::string needle = "TRK,FOLLOW_EVT," + state + ",";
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
    const std::string needle = "TRK,FOLLOW_EVT," + state + ",";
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


class PersonVehicle:public FakeVehicle{
 public:
  float maxMotion=0;bool locked=false;int before=0,after=0;VelocityVector firstMotion{};
  int64_t FeedVelocity(const VelocityVector&v,const VelocityLimits&limits)override{
    maxMotion=std::max(maxMotion,std::hypot(v.x,v.y));
    assert(std::abs(v.z)<1e-6);
    if(std::hypot(v.x,v.y)>.01){if(!before&&!after)firstMotion=v;if(locked)++after;else ++before;}
    return FakeVehicle::FeedVelocity(v,limits);
  }
};
class PersonContext:public FakeContext{public:PersonVehicle aircraft;VehicleBase*Vehicle()override{return &aircraft;}};
class PersonKeeper{
 std::atomic<bool>stop_{false};std::thread thread_;
 public:PersonKeeper(VisualFollowMission&m){thread_=std::thread([&]{while(!stop_){m.KeepAlive();std::this_thread::sleep_for(std::chrono::milliseconds(150));}});}
 ~PersonKeeper(){stop_=true;thread_.join();}
};
VisionFrameResult PersonFrame(uint64_t now,bool present=true,float height=.2f){auto f=BoxFrame(now,height);f.detections[0].classId=0;if(!present)f.detections.clear();return f;}
ReconRequest Request(){ReconRequest r;r.heading=120;r.translate=true;r.searchLimitM=20;r.searchSpeed=.3f;r.beginDetection=[]{};r.detectionState=[]{return 1;};return r;}
}
int main(){
 {PersonContext ctx;VehicleTelemetry t{};assert(ctx.aircraft.ReadTelemetry(t));
  for(int state:{0,16,34,50}){t.rtkSolution=state;t.rtkSolutionFresh=false;assert(!VisionNavigationError(&ctx,t,VisionNavigationPolicy::FusedPosition));assert(std::string(VisionNavigationError(&ctx,t,VisionNavigationPolicy::FloatOrFix))=="rtk_stale");}
  t.velocityFresh=false;assert(std::string(VisionNavigationError(&ctx,t,VisionNavigationPolicy::FusedPosition))=="velocity_stale");
  LiveVisionSpeed speed;assert(VisionSpeed(&speed,.3f)==1);assert(speed.Set(.8f)&&VisionSpeed(&speed,.3f)==.8f);assert(!speed.Set(0)&&!speed.Set(NAN)&&!speed.Set(3));
 }

 { // Confirmation requires real detections in distinct frames, not tracker predictions.
  VisualTrackStore store;store.Reset(10,0);ReconTargetSelector select(.3f);
  for(uint64_t t=1000;t<=1800;t+=200)assert(!select.Update(store.Update(PersonFrame(t,t==1000),t),t));
  for(uint64_t t=2000;t<=2600;t+=200){auto id=select.Update(store.Update(PersonFrame(t),t),t);if(t==2600)assert(id);else assert(!id);}
 }
 for(bool close:{false,true}){ // Bounded forward search -> lock -> existing moving follow or standoff HOLD.
  PersonContext ctx;VisualTrackStore store;store.Reset(close?21:20,0);VisualFollowMission mission;EventLog events;
  mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&line){events.Push(line);if(events.Has("RECON_LOCKED"))ctx.aircraft.locked=true;});
  auto r=Request();FollowSettings st;st.speed=.5;assert(!mission.ReserveRecon(r,st));PersonKeeper keeper(mission);
  std::atomic<bool>finished{false};
  std::thread frames([&]{if(!events.Wait("RECON_VIDEO_WAIT"))return;const auto start=FollowNowMs();uint64_t advance=0,locked=0;
    while(!finished&&FollowNowMs()-start<12000){const auto now=FollowNowMs();if(events.Has("RECON_ADVANCE")&&!advance)advance=now;
      store.Update(PersonFrame(now,advance&&now-advance>500,close?.5f:.2f),now);
      if(events.Has(close?"HOLD":"TRACKING")){if(!locked)locked=now;if(now-locked>250){mission.Cancel();break;}}
      std::this_thread::sleep_for(std::chrono::milliseconds(60));}});
  assert(!mission.Run());finished=true;frames.join();
  assert(events.Has("RECON_ADVANCE")&&events.Has("RECON_LOCKED")&&events.Has(close?"HOLD":"TRACKING"));
  assert(ctx.aircraft.before>0&&ctx.aircraft.firstMotion.x<0&&ctx.aircraft.firstMotion.y>0);
  assert(close?ctx.aircraft.after==0:ctx.aircraft.after>0);assert(!ctx.aircraft.photoCalls);
  assert(ctx.aircraft.owner==FlightControlOwner::RC);
 }
 { // Fresh video without a person reaches distance budget and stops, never starts following.
  PersonContext ctx;VisualTrackStore store;store.Reset(30,0);VisualFollowMission mission;EventLog events;
  mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&s){events.Push(s);});auto r=Request();r.searchLimitM=5;r.searchSpeed=2;
  assert(!mission.ReserveRecon(r,FollowSettings{}));PersonKeeper keeper(mission);std::atomic<bool>finished{false};
  std::thread frames([&]{while(!finished){const auto now=FollowNowMs();store.Update(PersonFrame(now,false),now);std::this_thread::sleep_for(std::chrono::milliseconds(60));}});
  assert(!mission.Run());finished=true;frames.join();assert(events.Has("recon_search_limit"));assert(!events.Has("RECON_LOCKED"));assert(ctx.aircraft.before>0);
 }
 { // One fresh frame then stalled stream: stop rather than flying blind.
  PersonContext ctx;VisualTrackStore store;store.Reset(31,0);VisualFollowMission mission;EventLog events;
  mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&s){events.Push(s);});auto r=Request();
  r.beginDetection=[&]{const auto now=FollowNowMs();store.Update(PersonFrame(now,false),now);};
  assert(!mission.ReserveRecon(r,FollowSettings{}));PersonKeeper keeper(mission);assert(!mission.Run());assert(events.Has("video_stale"));
 }
 { // A locked person disappears; no new acquisition or blind coast in V2.
  PersonContext ctx;VisualTrackStore store;store.Reset(32,0);VisualFollowMission mission;EventLog events;
  mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&s){events.Push(s);});auto r=Request();
  assert(!mission.ReserveRecon(r,FollowSettings{}));PersonKeeper keeper(mission);std::atomic<bool>finished{false};
  std::thread frames([&]{if(!events.Wait("RECON_VIDEO_WAIT"))return;while(!finished){auto now=FollowNowMs();store.Update(PersonFrame(now,!events.Has("RECON_LOCKED")),now);std::this_thread::sleep_for(std::chrono::milliseconds(60));}});
  assert(!mission.Run());finished=true;frames.join();assert(events.Has("RECON_LOCKED"));assert(events.Has("target_lost"));assert(!events.Has("COAST"));
 }
 { // The same running worker consumes speed updates without a new mission or authority cycle.
  PersonContext ctx;VisualTrackStore store;store.Reset(33,0);VisualFollowMission mission;EventLog events;
  mission.Configure(&ctx,&store);mission.SetEvent([&](const std::string&s){events.Push(s);});auto r=Request();r.searchLimitM=5;
  LiveVisionSpeed live;live.Set(.2f);r.liveSpeed=&live;FollowSettings settings;settings.liveSpeed=&live;
  assert(!mission.ReserveRecon(r,settings));PersonKeeper keeper(mission);std::atomic<bool>finished{false};
  std::thread frames([&]{uint64_t advance=0;while(!finished){auto now=FollowNowMs();if(events.Has("RECON_ADVANCE")){if(!advance)advance=now;if(now-advance>500)live.Set(1.f);}store.Update(PersonFrame(now,false),now);std::this_thread::sleep_for(std::chrono::milliseconds(50));}});
  assert(!mission.Run());finished=true;frames.join();assert(ctx.aircraft.maxMotion>.8f&&ctx.aircraft.maxMotion<=1.001f);assert(events.Has("recon_search_limit"));
 }
 for(int rtk:{0,34,50}){PersonContext ctx;ctx.aircraft.rtk=rtk;VisualTrackStore store;VisualFollowMission mission;mission.Configure(&ctx,&store);auto r=Request();
  auto error=mission.ReserveRecon(r,FollowSettings{});assert(!error);mission.Cancel();
  r.navigation=VisionNavigationPolicy::FloatOrFix;error=mission.ReserveRecon(r,FollowSettings{});assert(rtk==0?error&&std::string(error)=="rtk_solution_unusable":!error);mission.Cancel();}
 std::cout<<"PERSON_SEARCH_FOLLOW_TEST_OK\n";
}
