#include <cassert>
#include <limits>
#include <set>
#include <thread>
#include <iostream>
#include "vision/TargetObservation.h"
using namespace maicro;
VisionFrameResult Frame(uint64_t stamp, int klass, float x=.5f) {
  VisionFrameResult frame; frame.frameId=static_cast<uint32_t>(stamp);
  frame.captureMs=stamp; frame.imageWidth=640; frame.imageHeight=480;
  VisionDetection d; d.classId=klass; d.confidence=.9f;
  d.cx=x*640; d.cy=240; d.width=80; d.height=100;
  frame.detections.push_back(d); return frame;
}
int main() {
  std::set<int> indexes;
  for(int i=0;i<80;++i) {
    const auto index=DetectionCatalog::PilotType(i);
    assert(index>=0 && index<80);indexes.insert(index);
    assert(std::string(DetectionCatalog::PilotNames()[index])==DetectionCatalog::Name(i));
  }
  assert(indexes.size()==80);
  assert(DetectionCatalog::PilotType(2)==0 && DetectionCatalog::PilotType(7)==1);
  assert(DetectionCatalog::PilotType(5)==2 && DetectionCatalog::PilotType(0)==3 && DetectionCatalog::PilotType(1)==4);
  assert(DetectionCatalog::PilotType(28)!=4 && std::string(DetectionCatalog::Name(28))=="suitcase");
  assert(DetectionCatalog::PilotType(-1)==-1 && DetectionCatalog::PilotType(80)==-1);
  VisualTrackStore legacy;legacy.Reset(11);
  assert(legacy.Update(Frame(1000,28),1000).boxes.empty());
  assert(legacy.Update(Frame(1100,0),1100).boxes.size()==1);
  VisualTrackStore all;all.Reset(12,-1);
  const auto first=all.Update(Frame(1000,28),1000).boxes.front().id;
  assert(all.Update(Frame(1100,28),1100).boxes.front().id==first);
  assert(all.Update(Frame(1200,24),1200).boxes.front().id!=first);
  auto invalid=Frame(1300,28);invalid.detections[0].confidence=std::numeric_limits<float>::quiet_NaN();
  assert(all.Update(invalid,1300).boxes.empty());
  TargetObservation obs;
  assert(!obs.Start(80,10) && !obs.Active());
  assert(obs.Start(28,100));
  obs.Update(Frame(1000,0),1000);
  assert(obs.Status(1000,true,true).find("OBS,NO_TARGET,28,suitcase,")==0);
  obs.Update(Frame(1100,28),1100);
  auto ready=obs.Status(1100,true,true);
  assert(ready.find("OBS,OBSERVED,28,suitcase,100,")==0);
  assert(ready.find(",1,28,0.9000,")!=std::string::npos);
  assert(obs.Status(1601,true,true).find("OBS,STALE,")==0);
  obs.Update(Frame(0,28),1700); // no receive-time substitution
  assert(obs.Status(1700,true,true).find("OBS,STALE,")==0);
  obs.Update(Frame(2000,28),1800); // future source timestamp rejected
  assert(obs.Status(1800,true,true).find("OBS,STALE,")==0);
  assert(obs.Start(24,101));
  assert(obs.Status(1900,true,true).find("OBS,WAIT_FRAME,24,backpack,101,")==0);
  obs.Update(Frame(2000,24),2000);
  assert(obs.Status(2000,false,true).find("OBS,NOT_RUNNING,")==0);
  assert(obs.Status(2000,true,false).find("OBS,NOT_RUNNING,")==0);
  obs.Stop();
  assert(obs.Status(2000,true,true).find("OBS,STOPPED,")==0);
  // A selected ID must be visible in the current observation session. A
  // centered image alone cannot report the expected downward composition.
  TargetObservation framing;
  assert(framing.Start(28, 300));
  const auto check = [&](uint64_t epoch, uint64_t id, uint64_t now, double pitch,
                         bool streamReady = true) {
    return std::string(framing.CheckFraming(epoch, id, now, streamReady, pitch).state);
  };
  assert(check(300, 1, 6000, -85) == "WAIT_FRAME");
  framing.Update(Frame(6010, 28), 6010);
  assert(check(299, 1, 6010, -85) == "SESSION_CHANGED");
  assert(check(300, 2, 6010, -85) == "TARGET_MISSING");
  assert(check(300, 1, 6010, -85, false) == "NOT_RUNNING");
  assert(check(300, 1, 6511, -85) == "STALE");
  assert(check(300, 1, 6010, std::numeric_limits<double>::quiet_NaN()) == "GIMBAL_UNAVAILABLE");
  assert(check(300, 1, 6010, -75) == "GIMBAL_NOT_DOWNWARD");
  const auto composed = framing.CheckFraming(300, 1, 6030, true, -85);
  assert(std::string(composed.state) == "FRAMED");
  assert(composed.frame == 6010 && composed.ageMs == 20 && composed.classId == 28);
  framing.Update(Frame(6050, 0), 6050);
  assert(check(300, 1, 6050, -85) == "TARGET_MISSING");
  assert(framing.Start(28, 301));
  framing.Update(Frame(6070, 28, .7f), 6070);
  assert(check(301, 1, 6070, -85) == "OFF_CENTER");
  assert(framing.Start(28, 302));
  framing.Update(Frame(6080, 28, .04f), 6080);
  assert(check(302, 1, 6080, -85) == "FRAME_EDGE");
  framing.Stop();
  assert(check(302, 1, 6080, -85) == "STOPPED");
  // Exercise concurrent model callbacks and class/stream changes.
  std::thread writer([&]{for(uint64_t i=3000;i<5000;++i)obs.Update(Frame(i,28),i);});
  for(int i=0;i<2000;++i){obs.Start(i%2?28:24,200+i);obs.Status(5000,true,true);}
  writer.join();
  std::cout<<"TARGET_OBSERVATION_TEST_OK\n";
}
