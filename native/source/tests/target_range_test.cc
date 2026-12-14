#include <cassert>
#include <atomic>
#include <iostream>
#include <limits>
#include <thread>
#include "mop/CameraRangeProbe.h"
using namespace maicro;
int main(){
  CameraTargetRange r;
  assert(std::string(r.State())=="SDK_ERROR");
  r.sdkResult=0;assert(std::string(r.State())=="DISABLED");
  r.enabled=true;assert(std::string(r.State())=="RANGE_EXCEPTION");
  r.exception=0;assert(std::string(r.State())=="INVALID");
  r.distance=5;r.screenX=r.screenY=.5;
  assert(std::string(r.State())=="AVAILABLE"&&!r.HasCoordinates());
  r.latitude=30;r.longitude=120;assert(r.HasCoordinates());
  r.latitude=std::numeric_limits<double>::quiet_NaN();assert(!r.HasCoordinates());
  r.screenX=1.001;assert(std::string(r.State())=="INVALID");r.screenX=.5;
  CameraRangeProbe probe;std::atomic<int> calls{0};std::atomic<bool> release{false};
  assert(std::string(probe.Start("once",[&]{++calls;while(!release)std::this_thread::yield();r.receivedMs=CameraRangeProbe::Now();return r;}))=="OK");
  assert(std::string(probe.Start("twice",[]{return CameraTargetRange{};}))=="busy");
  assert(std::string(probe.Start("once",[]{return CameraTargetRange{};}))=="OK");
  assert(probe.Status("once")=="RANGE,once,READING");
  assert(probe.Status("wrong")=="RANGE,wrong,UNKNOWN");
  release=true;
  for(int i=0;i<1000&&probe.Status("once")=="RANGE,once,READING";++i)std::this_thread::sleep_for(std::chrono::milliseconds(1));
  assert(probe.Status("once").find("RANGE,once,AVAILABLE,")==0 && calls==1);
  assert(std::string(probe.Start("new",[]{return CameraTargetRange{};}))=="range_rate_limit");
  std::this_thread::sleep_for(std::chrono::milliseconds(260));
  assert(std::string(probe.Start("old",[]{auto s=CameraTargetRange{};s.sdkResult=0;s.enabled=true;s.exception=0;s.distance=5;s.screenX=s.screenY=.5;s.receivedMs=CameraRangeProbe::Now()-2000;return s;}))=="OK");
  for(int i=0;i<1000&&probe.Status("old")=="RANGE,old,READING";++i)std::this_thread::sleep_for(std::chrono::milliseconds(1));
  assert(probe.Status("old").find("RANGE,old,STALE,")==0);
  std::cout<<"CAMERA_RANGE_TEST_OK\n";
}
