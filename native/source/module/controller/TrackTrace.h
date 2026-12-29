#pragma once
#include <chrono>
#include <mutex>
#include <string>
#include <vector>
#include "TrackStore.h"
#include "vehicle/VehicleTypes.h"

namespace maicro {
struct TrackTracePoint {
  uint32_t sequence=0;
  int64_t elapsedMs=0;
  double lat=0,lon=0,relativeHeight=0,altitude=0,yaw=0;
  uint8_t rtkSolution=0;
  std::string phase;
  int target=0;
};
struct TrackTracePage {
  std::string runId="-",name,fingerprint,state="IDLE",detail="-";
  uint32_t offset=0,total=0;
  bool finished=false,truncated=false,persisted=false;
  bool rtkNative=false,simulator=false,appReported=false;
  std::vector<TrackTracePoint> points;
};
// Only actual, valid telemetry is appended. No fabricated/interpolated positions.
class TrackTrace {
 public:
  void Begin(const S_Track &track,const VehicleTelemetry &sample,float relativeHeight);
  void Resume();
  void Append(const VehicleTelemetry &sample,const std::string &phase,int target,bool force=false);
  void End(const std::string &state,const std::string &detail);
  TrackTracePage Page(const std::string &runId,uint32_t offset,uint32_t count);
  void Persist(const std::string &directory); // MOP thread only, never flight worker.
 private:
  std::mutex mutex_;
  TrackTracePage meta_;
  std::vector<TrackTracePoint> points_;
  std::chrono::steady_clock::time_point start_{},last_{};
  double startAltitude_=0,startRelative_=0;
  uint64_t generation_=0;
  uint32_t savedCount_=0;
  bool active_=false;
};
}
