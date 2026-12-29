#pragma once
#include <algorithm>
#include <cmath>
#include <functional>
#include "MaicroLogger.inl"
#include "controller/FlightContext.h"
#include "controller/VisionTaskSettings.h"
#include "vision/VisualTrackStore.h"

namespace maicro {
struct ReconRequest {
  float heading=0;
  bool translate=false;
  float searchLimitM=20.f,searchSpeed=1.f,cameraPitch=0;
  int targetClass=0;
  VisionNavigationPolicy navigation=VisionNavigationPolicy::FusedPosition;
  const LiveVisionSpeed* liveSpeed=nullptr;
  std::function<void()> beginDetection;
  std::function<int()> detectionState; // 0 loading, 1 ready, -1 failed/cancelled
  bool Valid()const{return std::isfinite(heading)&&heading>=0&&heading<360&&
    std::isfinite(searchLimitM)&&searchLimitM>=5&&searchLimitM<=100&&
    std::isfinite(searchSpeed)&&searchSpeed>=.2f&&searchSpeed<=2.f&&std::isfinite(cameraPitch)&&cameraPitch>=-70&&cameraPitch<=0&&targetClass>=0&&targetClass<80&&beginDetection&&detectionState;}
};
// Person-only, stable identity, fresh distinct frames. No UI box index is used.
class ReconTargetSelector {
 public:
  explicit ReconTargetSelector(float confidence=kMinBoxConfidence,int klass=0):minConfidence_(confidence),klass_(klass){}
  uint64_t Update(const VisualSnapshot&s,uint64_t now){
    if(s.epoch!=epoch_){Reset();epoch_=s.epoch;}
    if(!s.stamp||now<s.stamp||now-s.stamp>400){Reset();return 0;}
    if(s.stamp==stamp_)return 0;
    stamp_=s.stamp;
    const VisualBox*best=nullptr;float score=-1;
    for(const auto&b:s.boxes){
      if(b.seen!=s.stamp||b.klass!=klass_||!std::isfinite(b.confidence)||!std::isfinite(b.x)||!std::isfinite(b.y)||!std::isfinite(b.w)||!std::isfinite(b.h)||
         b.w<=0||b.h<=0||b.confidence<minConfidence_||std::abs(b.x-0.5f)>0.4f||std::abs(b.y-0.5f)>0.4f)continue;
      const float rank=0.70f*(1-std::min(1.f,std::hypot(b.x-0.5f,b.y-0.5f)/0.57f))+
                       0.30f*std::min(1.f,std::sqrt(b.w*b.h)/0.5f);
      if(rank>score){score=rank;best=&b;}
    }
    if(!best){id_=since_=0;frames_=0;return 0;}
    if(best->id!=id_||!since_||s.stamp-last_>300){id_=best->id;since_=s.stamp;frames_=0;}
    last_=s.stamp;++frames_;
    return frames_>=3&&s.stamp-since_>=600?id_:0;
  }
 private:
  float minConfidence_;int klass_;
  void Reset(){id_=since_=stamp_=last_=0;frames_=0;}
  uint64_t epoch_=0,id_=0,since_=0,stamp_=0,last_=0;unsigned frames_=0;
};
struct ReconTarget {uint64_t epoch=0,id=0;const char*error=nullptr;};
// First ten seconds face the requested bearing. Then visit both +/-30 degree
// endpoints at a bounded yaw rate; no translational search is introduced.
class ReconSweep {
 public:
  explicit ReconSweep(float heading):center_(heading){}
  bool Sweeping()const{return started_;}
  float Heading(uint64_t elapsedMs,float actualYaw){
    if(elapsedMs<10000)return center_;
    if(!started_){started_=true;side_=1;}
    const float target=std::remainder(center_+side_*30.f+360.f,360.f);
    if(std::abs(std::remainder(target-actualYaw,360.f))<=3.f){
      if(!at_)at_=elapsedMs;
      if(elapsedMs-at_>=250){side_=-side_;at_=0;}
    }else at_=0;
    return std::remainder(center_+side_*30.f+360.f,360.f);
  }
 private:
  float center_=0;int side_=0;bool started_=false;uint64_t at_=0;
};
inline bool PersonSearchNavigation(FlightContext*ctx,const VehicleTelemetry&t,VisionNavigationPolicy policy=VisionNavigationPolicy::FusedPosition){
  return !VisionNavigationError(ctx,t,policy);
}
inline double PersonSearchDistance(const S_MaicroPosition&a,const S_MaicroPosition&b){
  return std::hypot((a.latitude-b.latitude)*111320.,(a.longitude-b.longitude)*111320.*std::cos(a.latitude*3.141592653589793/180.));
}
// A bounded search before handing exactly one confirmed person to the existing follower.
inline ReconTarget AdvancePersonSearch(FlightContext*ctx,VisualTrackStore*tracks,const ReconRequest&r,
    const std::function<const char*()>&check,const std::function<void(const std::string&)>&publish){
  using Clock=std::chrono::steady_clock;
  auto nowMs=[](){return (uint64_t)std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now().time_since_epoch()).count();};
  auto*v=ctx->Vehicle();auto&worker=ctx->Worker();VehicleTelemetry origin{};
  if(!v->ReadTelemetry(origin))return {0,0,"telemetry"};
  if(const char*e=VisionNavigationError(ctx,origin,r.navigation))return {0,0,e};
  publish("RECON_VIDEO_WAIT");
  {const auto deadline=nowMs()+20000;bool ready=false;
    while(nowMs()<deadline){
      if(const char*e=check())return {0,0,e};
      if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return {0,0,"joystick"};
      const int state=r.detectionState();if(state<0)return {0,0,"recon_detection_failed"};
      const auto snap=tracks->Snapshot();const auto now=nowMs();
      if(state>0&&snap.stamp&&now>=snap.stamp&&now-snap.stamp<=400){ready=true;break;}
      if(!worker.SleepMs(50))return {0,0,"STOPPED"};
    }
    if(!ready)return {0,0,"video_not_ready"};
  }
  publish("RECON_ADVANCE");ReconTargetSelector selector(.3f,r.targetClass);
  VisionMotionRamp ramp;
  uint64_t last=nowMs();const auto deadline=last+120000;float travelled=0,previousSpeed=0;
  while(nowMs()<deadline){
    if(const char*e=check())return {0,0,e};
    VehicleTelemetry t{};if(!v->ReadTelemetry(t))return {0,0,"telemetry"};
    if(const char*e=VisionNavigationError(ctx,t,r.navigation))return {0,0,e};
    const auto now=nowMs();const float dt=std::min(.2f,(now-last)/1000.f);last=now;
    travelled+=std::max(previousSpeed,t.groundSpeed)*dt;
    if(travelled>=r.searchLimitM||PersonSearchDistance(origin.position,t.position)>=r.searchLimitM)return {0,0,"recon_search_limit"};
    if(r.detectionState()<=0)return {0,0,"recon_detection_failed"};
    const auto snap=tracks->Snapshot();
    if(!snap.stamp||now<snap.stamp||now-snap.stamp>400)return {0,0,"video_stale"};
    const auto id=selector.Update(snap,now);
    if(id&&tracks->Select(snap.epoch,id,now)){
      if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return {0,0,"joystick"};
      return {snap.epoch,id,nullptr};
    }
    bool candidate=false;
    for(const auto&b:snap.boxes)if(b.klass==r.targetClass&&b.seen==snap.stamp&&std::isfinite(b.confidence)&&b.confidence>=.3f&&
      std::isfinite(b.x)&&std::isfinite(b.y)&&std::abs(b.x-.5f)<=.4f&&std::abs(b.y-.5f)<=.4f)candidate=true;
    // Pause forward motion while confirming a visible person; never blindly creep towards them.
    VelocityVector out{};previousSpeed=candidate?0:VisionSpeed(r.liveSpeed,r.searchSpeed);
    const float rad=r.heading*3.14159265358979323846f/180.f;
    out.x=previousSpeed*std::cos(rad);out.y=previousSpeed*std::sin(rad);
    const float err=std::remainder(r.heading-t.yawDeg,360.f);
    if(std::abs(err)>3.f)out.yaw=std::max(-12.f,std::min(12.f,err*.8f));
    if(std::abs(err)>10.f){out.x=out.y=0;previousSpeed=0;}
    out=ramp.Apply(out,dt);previousSpeed=std::hypot(out.x,out.y);
    if(v->FeedVelocity(out,ScriptVelocityLimits()))return {0,0,"joystick"};
    if(!worker.SleepMs(50))return {0,0,"STOPPED"};
  }
  return {0,0,"recon_search_timeout"};
}
// Runs only on the existing shared flight worker, after authority is obtained.
// Search never translates or changes altitude. No RTK-fixed requirement is added.
inline ReconTarget PrepareRecon(FlightContext*ctx,VisualTrackStore*tracks,const ReconRequest&request,
    const std::function<const char*()>&check,const std::function<void(const std::string&)>&publish){
  using Clock=std::chrono::steady_clock;
  auto*v=ctx->Vehicle();auto&worker=ctx->Worker();
  float desiredHeading=request.heading,yawLimit=20.f;
  auto hold=[&](bool rotate)->const char*{
    if(const char*e=check())return e;
    VehicleTelemetry sample{};if(!v->ReadTelemetry(sample)||!std::isfinite(sample.yawDeg))return "telemetry";
    VelocityVector out{};
    if(rotate){const float error=std::remainder(desiredHeading-sample.yawDeg,360.f);
      if(std::abs(error)>3.f)out.yaw=std::max(-yawLimit,std::min(yawLimit,error*0.8f));}
    return v->FeedVelocity(out,ScriptVelocityLimits())?"joystick":nullptr;
  };
  MAICRO_INFO("VOICE_RECON_BEARING_V3 requested_heading=%.1f",request.heading);
  publish("RECON_TURN");
  const auto mount=v->QueryGimbalMountPos();
  const auto mode=v->SetGimbalMode(mount,MAICRO_GIMBAL_MODE_YAW_FOLLOW);
  if(const char*e=check())return {0,0,e};
  const auto center=v->ResetGimbal(mount);
  if(request.translate&&(mode||center))return {0,0,"gimbal_authority"};
  if(mode||center)MAICRO_WARN("VOICE_RECON_V1 recenter/mode warning mode=%lld center=%lld",(long long)mode,(long long)center);
  auto deadline=Clock::now()+std::chrono::seconds(30);auto stable=Clock::time_point{};
  bool turned=false;
  while(Clock::now()<deadline){
    if(const char*e=hold(true))return {0,0,e};
    VehicleTelemetry sample{};if(!v->ReadTelemetry(sample))return {0,0,"telemetry"};
    if(std::abs(std::remainder(request.heading-sample.yawDeg,360.f))<=3.f){
      if(stable==Clock::time_point{})stable=Clock::now();
      if(Clock::now()-stable>=std::chrono::milliseconds(250)){turned=true;break;}
    }else stable={};
    if(!worker.SleepMs(50))return {0,0,"STOPPED"};
  }
  if(!turned)return {0,0,"recon_heading_timeout"};
  if(const char*e=check())return {0,0,e};
  publish("RECON_AIM");
  S_MaicroGimbalAngles angle{};
  const bool hasGimbal=v->IsGimbalAvailable();
  if(hasGimbal){
    if(v->QueryTrackGimbalAngles(angle)||!std::isfinite(angle.pitch)||!std::isfinite(angle.yaw))return {0,0,"gimbal_telemetry"};
    if(const char*e=check())return {0,0,e};
    // Relative yaw preserves the compass heading; absolute yaw=0 would point north
    // even when another direction was requested.
    const auto aim=v->RotateGimbal(mount,request.cameraPitch-angle.pitch,0,
        std::remainder(request.heading-angle.yaw,360.f),1.0,true);
    MAICRO_INFO("VOICE_RECON_SWEEP_V2 heading=%.1f pitch=0 initial_search_ms=10000 sweep_half_angle=30 yaw_limit=12",request.heading);
    if(request.translate&&aim)return {0,0,"gimbal_authority"};
    if(aim)MAICRO_WARN("VOICE_RECON_V1 gimbal aim warning rc=%lld",(long long)aim);
    deadline=Clock::now()+std::chrono::milliseconds(1100);
    while(Clock::now()<deadline){if(const char*e=hold(true))return {0,0,e};if(!worker.SleepMs(50))return {0,0,"STOPPED"};}
  }else{
    VehicleTelemetry sample{};
    if(!v->ReadTelemetry(sample)||!std::isfinite(sample.yawDeg))return {0,0,"telemetry"};
    angle.yaw=sample.yawDeg;angle.pitch=0.f;angle.roll=0.f;
    MAICRO_INFO("VOICE_RECON_SWEEP_V2 fpv_fixed_camera=1 heading=%.1f",request.heading);
  }
  if(const char*e=check())return {0,0,e};
  if(request.translate&&hasGimbal){
    if(v->QueryTrackGimbalAngles(angle)||!std::isfinite(angle.pitch)||!std::isfinite(angle.yaw)||
       std::abs(angle.pitch-request.cameraPitch)>5.f||std::abs(std::remainder(request.heading-angle.yaw,360.f))>5.f)return {0,0,"recon_camera_alignment"};
  }
  request.beginDetection();
  if(request.translate)return AdvancePersonSearch(ctx,tracks,request,check,publish);
  publish("RECON_SEARCH");ReconTargetSelector select;
  const auto searchBegin=Clock::now();deadline=searchBegin+std::chrono::seconds(30);
  ReconSweep sweep(request.heading);bool sweeping=false;
  while(Clock::now()<deadline){
    VehicleTelemetry sample{};if(!v->ReadTelemetry(sample)||!std::isfinite(sample.yawDeg))return {0,0,"telemetry"};
    const auto elapsed=std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now()-searchBegin).count();
    desiredHeading=sweep.Heading(elapsed,sample.yawDeg);
    if(sweep.Sweeping()){
      yawLimit=12.f;
      if(!sweeping){publish("RECON_SWEEP");sweeping=true;}
    }
    if(const char*e=hold(true))return {0,0,e};
    const int state=request.detectionState();if(state<0)return {0,0,"recon_detection_failed"};
    if(state>0){
      const auto now=std::chrono::duration_cast<std::chrono::milliseconds>(Clock::now().time_since_epoch()).count();
      const auto snapshot=tracks->Snapshot();const auto id=select.Update(snapshot,now);
      if(id&&tracks->Select(snapshot.epoch,id,now))return {snapshot.epoch,id,nullptr};
    }
    if(!worker.SleepMs(50))return {0,0,"STOPPED"};
  }
  return {0,0,"recon_not_found"};
}
} // namespace maicro
