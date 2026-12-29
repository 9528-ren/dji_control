#include "TrackTrace.h"
#include "MaicroLogger.inl"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <fstream>
#include <iomanip>
#include <sstream>
#include <unistd.h>

namespace maicro {
void TrackTrace::Begin(const S_Track &track,const VehicleTelemetry &sample,float relativeHeight) {
  {
    std::lock_guard<std::mutex> lock(mutex_);
    meta_=TrackTracePage{};
    const auto now=std::chrono::system_clock::now().time_since_epoch();
    meta_.runId=std::to_string(std::chrono::duration_cast<std::chrono::milliseconds>(now).count())+"_"+std::to_string(getpid())+"_"+std::to_string(++generation_);
    meta_.appReported=!track.pts.empty() && track.pts.front().heightReference==TrackHeightReference::AppReported;
    meta_.simulator=!track.pts.empty() && track.pts.front().heightReference==TrackHeightReference::Simulator;
    meta_.rtkNative=meta_.appReported || meta_.simulator || (!track.pts.empty() && track.pts.front().heightReference==TrackHeightReference::RtkNative);
    meta_.name=track.name;meta_.fingerprint=TrackStore::Fingerprint(track);
    meta_.state="RUN";meta_.detail="flying";
    points_.clear();savedCount_=0;start_=std::chrono::steady_clock::now();last_={};
    startAltitude_=sample.altitude;startRelative_=relativeHeight;active_=true;
    MAICRO_INFO("TRACK_LIVE_TRACE_V1 begin id=%s route=%s plan=%s",meta_.runId.c_str(),meta_.name.c_str(),meta_.fingerprint.c_str());
  }
  Append(sample,"flying",1);
}
void TrackTrace::Resume() {
  std::lock_guard<std::mutex> lock(mutex_);
  if (meta_.runId=="-") return;
  active_=true;meta_.finished=false;meta_.persisted=false;meta_.state="RETURN";last_={};
}
void TrackTrace::Append(const VehicleTelemetry &s,const std::string &phase,int target,bool force) {
  if (!std::isfinite(s.position.latitude) || !std::isfinite(s.position.longitude) ||
      !std::isfinite(s.altitude) || !std::isfinite(s.yawDeg) ||
      std::abs(s.position.latitude)>90 || std::abs(s.position.longitude)>180 ||
      std::abs(s.position.latitude)<1e-4 || std::abs(s.position.longitude)<1e-4) return;
  const auto now=std::chrono::steady_clock::now();
  std::lock_guard<std::mutex> lock(mutex_);
  if (!active_ || (!force && last_!=std::chrono::steady_clock::time_point{} && now-last_<std::chrono::milliseconds(200))) return;
  if (points_.size()>=36000) {meta_.truncated=true;return;}
  TrackTracePoint p;
  p.sequence=points_.size();p.elapsedMs=std::chrono::duration_cast<std::chrono::milliseconds>(now-start_).count();
  p.lat=s.position.latitude;p.lon=s.position.longitude;p.altitude=s.altitude;
  p.relativeHeight=meta_.rtkNative ? 0:startRelative_+s.altitude-startAltitude_;p.yaw=s.yawDeg;
  p.rtkSolution=s.rtkSolutionFresh ? s.rtkSolution : 0;p.phase=phase;p.target=target;
  points_.push_back(p);last_=now;
}
void TrackTrace::End(const std::string &state,const std::string &detail) {
  std::lock_guard<std::mutex> lock(mutex_);
  if (meta_.runId=="-") return;
  active_=false;meta_.state=state;meta_.detail=detail;meta_.finished=true;
}
TrackTracePage TrackTrace::Page(const std::string &id,uint32_t offset,uint32_t count) {
  std::lock_guard<std::mutex> lock(mutex_);
  auto value=meta_;value.total=points_.size();value.offset=offset;
  if (id!="-" && id!=meta_.runId) {value.runId="changed";return value;}
  if (offset>points_.size()) {value.runId="bad_offset";return value;}
  const auto end=std::min(points_.size(),static_cast<size_t>(offset)+std::min(count,128u));
  value.points.assign(points_.begin()+offset,points_.begin()+end);
  return value;
}
void TrackTrace::Persist(const std::string &directory) {
  TrackTracePage meta;
  std::vector<TrackTracePoint> points;
  {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!meta_.finished || meta_.runId=="-" || savedCount_==points_.size() || points_.empty()) return;
    meta=meta_;points=points_;
  }
  const auto path=directory+"/trace_"+meta.runId+".csv",stage=path+".tmp";
  std::ofstream out(stage,std::ios::trunc);
  out<<"#route,"<<meta.name<<"\n#run,"<<meta.runId<<"\n#plan,"<<meta.fingerprint<<"\n";
  out<<"#height_reference,"<<(meta.appReported?"app_fused":meta.simulator?"simulator":meta.rtkNative?"rtk_native":"legacy_fused")<<"\n";
  out<<(meta.appReported ? "sequence,elapsed_ms,latitude,longitude,unused_relative_height_m,app_reported_absolute_height_m,yaw_deg,rtk_solution,phase,target\n":meta.rtkNative ? "sequence,elapsed_ms,latitude,longitude,unused_relative_height_m,rtk_absolute_height_m,yaw_deg,rtk_solution,phase,target\n":"sequence,elapsed_ms,latitude,longitude,relative_height_m,fused_altitude_m,yaw_deg,rtk_solution,phase,target\n")<<std::setprecision(12);
  for (const auto &p:points) out<<p.sequence<<','<<p.elapsedMs<<','<<p.lat<<','<<p.lon<<','<<p.relativeHeight<<','<<p.altitude<<','<<p.yaw<<','<<(unsigned)p.rtkSolution<<','<<p.phase<<','<<p.target<<'\n';
  out.close();
  if (!out || std::rename(stage.c_str(),path.c_str())!=0) {
    std::remove(stage.c_str());MAICRO_WARN("TRACK_LIVE_TRACE_V1 persist failed path=%s",path.c_str());return;
  }
  std::lock_guard<std::mutex> lock(mutex_);
  if (meta_.runId==meta.runId && meta_.finished && points_.size()==points.size()) {savedCount_=points.size();meta_.persisted=true;}
}
}
