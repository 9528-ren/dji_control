#include <cassert>
#include <atomic>
#include <cmath>
#include <iostream>
#include <functional>
#include "controller/TrackMission.h"
#include "controller/MotionSequence.h"
using namespace maicro;
class FakeVehicle : public VehicleBase {
 public:
  float yaw = 0;
  double lat=30,lon=114,height=100;
  int gimbalCalls=0,acquisitions=0;
  std::function<void()> onFeed;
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
  int64_t ResetGimbal(E_MaicroMountPosition) override { ++gimbalCalls;gimbalPitch = 0; return 0; }
  int64_t RotateGimbal(E_MaicroMountPosition, float32_t pitch, float32_t,
                       float32_t yawDelta, float64_t, bool relative) override {
    ++gimbalCalls; if (relative) { gimbalPitch.store(gimbalPitch.load()+pitch); gimbalYaw += yawDelta; }
    else { gimbalPitch = pitch; gimbalYaw = yawDelta; }
    return 0;
  }
  int64_t SetGimbalMode(E_MaicroMountPosition, E_MaicroGimbalMode) override { ++gimbalCalls;return 0; }
  bool IsFlightCtrlReady(void) override { return true; }
  int64_t StartFlightControl(void) override { ++acquisitions;owner = FlightControlOwner::PSDK; return 0; }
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
    ++feedCalls;lastVelocity=v;
    lat+=v.x*.15/6371000.0*180/3.141592653589793;
    lon+=v.y*.15/6371000.0*180/3.141592653589793/std::cos(lat*3.141592653589793/180);
    height+=v.z*.15;yaw+=v.yaw*.15;
    if(onFeed)onFeed();return 0;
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
    out.altitude=height;out.position.latitude=lat;out.position.longitude=lon;
    out.rtkPosition=out.position;out.rtkPosition.altitude=height;out.rtkPositionFresh=true;out.landingCount=0;
    out.rtkSolutionFresh=true;out.rtkSolution=rtk.load();out.velocityFresh=true;out.groundSpeed=0;
    return true;
  }
  bool ReadAppTelemetry(VehicleTelemetry &out) override {return ReadTelemetry(out);}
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

#include <unistd.h>
#include <cstdlib>
S_Track route() {
 S_Track t;t.name="motion_test";t.imported=false;
 for(int i=0;i<3;i++) {
  S_TrackPoint p{};p.idx=i+1;p.lat=30+(i>=1?1.0/6371000*180/3.141592653589793:0);
  p.lon=114+(i==2?1.0/6371000*180/3.141592653589793/std::cos(30*3.141592653589793/180):0);
  p.absoluteHeight=100;p.heightReference=TrackHeightReference::AppReported;p.yawAct=1;p.dYaw=0;p.speed=1;
  t.pts.push_back(p);
 }
 return t;
}
int main() {
 // Exercise the same import -> write -> reload path as PTE_RTK/GET/EXEC.
 char path[]="/tmp/motion-import-XXXXXX";assert(mkdtemp(path));
 TrackStore store;assert(store.Init(path)==0);
 const auto input=route();assert(store.ImportRtkTrack(input.name,input.pts,true,false,true)==0);
 S_Track t;assert(store.LoadTrack(input.name,t)==0);assert(!t.imported);
 assert(t.pts.front().heightReference==TrackHeightReference::AppReported);
 TrackFlightSettings s;s.motionSequence=true;s.motionFingerprint=TrackStore::Fingerprint(t);
 assert(MotionSequenceValid(t,1));auto bad=t;bad.pts[0].photo=1;assert(!MotionSequenceValid(bad,1));
 bad=t;bad.pts[0].gYawAct=1;assert(!MotionSequenceValid(bad,1));
 assert(!MotionSequenceValid(t,2));assert(std::abs(MotionHeadingError(359,1)+2)<.0001);
 bad=t;for(auto &p:bad.pts)p.heightReference=TrackHeightReference::RelativeOnly;bad.imported=true;
 assert(!MotionSequenceValid(bad,1));
 bad=t;bad.pts.back().heightReference=TrackHeightReference::RtkNative;assert(!MotionSequenceValid(bad,1));
 {
  FakeContext c;TrackMission m;m.Init(&c,TrackMissionConfig{},{});
  assert(m.Run(t,1,s));auto status=m.Status();
  assert(status.state=="DONE"&&status.motionSequence&&status.motionCompleted==3);
  assert(c.vehicle.gimbalCalls==0&&c.vehicle.acquisitions==1);
  assert(std::abs(c.vehicle.yaw)<.01);
  assert(c.vehicle.lat>30&&c.vehicle.lon>114);
 }
 {
  FakeContext c;TrackMission m;m.Init(&c,TrackMissionConfig{},{});
  auto wrong=s;wrong.motionFingerprint="12345678";
  assert(!m.Run(t,1,wrong));assert(c.vehicle.acquisitions==0);
 }
 {
  FakeContext c;TrackMission m;m.Init(&c,TrackMissionConfig{},{});
  c.vehicle.onFeed=[&]{if(c.vehicle.feedCalls==6)m.Abort();};
  assert(!m.Run(t,1,s));auto status=m.Status();
  assert(status.motionCompleted<3&&status.detail=="interrupted");
  assert(c.vehicle.owner==FlightControlOwner::RC);
 }
 {
  FakeContext c;c.vehicle.telemetryOk=false;TrackMission m;m.Init(&c,TrackMissionConfig{},{});
  assert(!m.Run(t,1,s));assert(c.vehicle.acquisitions==0);
 }
 assert(store.DeleteTrack(input.name)==0);assert(rmdir(path)==0);
 std::cout<<"MOTION_REAL_IMPORT_RELOAD_EXECUTION_TESTS_PASSED\n";
}
