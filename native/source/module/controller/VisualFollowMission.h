#pragma once
#include <atomic>
#include <cmath>
#include <functional>
#include <mutex>
#include <string>
#include "controller/ControlHandover.h"
#include "controller/FlightContext.h"
#include "controller/ReconPreparation.h"
#include "vision/VisualTrackStore.h"
namespace maicro {
inline uint64_t FollowNowMs(){return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();}
struct FollowSettings {
  float speed=1.0f,heightFraction=0.35f;
  unsigned lossMs=3000;
  const LiveVisionSpeed* liveSpeed=nullptr;
  bool requireNavigation=false;int targetClass=0;float limitM=100;VisionNavigationPolicy navigation=VisionNavigationPolicy::FusedPosition;
  bool Valid()const{return std::isfinite(speed)&&std::isfinite(heightFraction)&&speed>=0.2f&&speed<=2.f&&heightFraction>=0.15f&&heightFraction<=0.65f&&lossMs<=3000;}
};
struct AutoFollowRequest {
  uint64_t epoch=0,preferredId=0;
  std::function<void()> beginDetection;
  std::function<int()> detectionState; // 0 loading, 1 ready, -1 failed/cancelled
  bool Valid()const{return beginDetection&&detectionState;}
};
struct FollowMotion {
  VelocityVector velocity{};float pitchStep=0,yawStep=0;bool coast=false,hold=false,expired=false,overheadHold=false;
};
// Pure control law: world horizontal velocity only; image scale is not metres.
inline FollowMotion FollowControl(const VisualBox&box,uint64_t now,const FollowSettings&s,
                                  float cameraYaw,float bodyYaw,float lastSpeed,float lastBearing){
  FollowMotion out;
  if(now<box.seen){out.expired=true;return out;}
  const uint64_t age=now-box.seen;
  if(age>=s.lossMs){out.expired=true;return out;}
  float speed=0,bearing=cameraYaw+(box.x-0.5f)*65.f;
  if(age>300){out.coast=true;speed=std::min(0.3f,std::max(0.f,lastSpeed));bearing=lastBearing;}
  else {
    const float scale=std::max(box.h/s.heightFraction,box.w/0.70f);
    out.hold=scale>=1.f;
    speed=out.hold?0:s.speed*std::min(1.f,std::max(0.f,(1.f-scale)*1.6f));
    if(std::abs(box.x-0.5f)>0.30f)speed=0;
    out.pitchStep=std::max(-2.0f,std::min(2.0f,-(box.y-0.5f)*9.f));
    out.yawStep=std::max(-2.0f,std::min(2.0f,(box.x-0.5f)*9.f));
    out.velocity.yaw=std::max(-15.f,std::min(15.f,std::remainder(bearing-bodyYaw,360.f)*0.6f));
  }
  const float rad=bearing*3.14159265358979323846f/180.f;
  out.velocity.x=speed*std::cos(rad);out.velocity.y=speed*std::sin(rad);out.velocity.z=0;
  return out;
}
// Stateful per selected target. Image size alone is not a stopping condition
// near nadir: a person can become smaller as the aircraft passes overhead.
class FollowOverheadGuard {
 public:
  bool Held()const{return held_;}
  void Apply(FollowMotion&motion,const VisualBox&box,uint64_t now,float pitch){
    const bool fresh=now>=box.seen && now-box.seen<=300;
    if(pitch<=-85.f && box.y>0.5f){held_=true;centerSince_=lastCentered_=0;}
    if(!held_)return;
    const bool centered=fresh && pitch>=-80.f &&
        std::abs(box.x-0.5f)<=0.10f && std::abs(box.y-0.5f)<=0.10f;
    if(!centered){centerSince_=lastCentered_=0;}
    else if(box.seen!=lastCentered_){
      if(!centerSince_)centerSince_=box.seen;
      lastCentered_=box.seen;
      if(box.seen>=centerSince_ && box.seen-centerSince_>=300){
        held_=false;centerSince_=lastCentered_=0;return;
      }
    }
    // Apply AFTER normal tracking/coast computation, so neither a small box
    // nor the 3-second lost-target branch can restart horizontal motion.
    motion.velocity={};motion.hold=true;motion.coast=false;motion.overheadHold=true;
    if(!fresh)motion.pitchStep=motion.yawStep=0;
    else if(pitch<=-85.f && motion.pitchStep<0)motion.pitchStep=0;
  }
 private:
  bool held_=false;
  uint64_t centerSince_=0,lastCentered_=0;
};
class VisualFollowMission {
 public:
  using Event=std::function<void(const std::string&)>;
  void Configure(FlightContext*ctx,VisualTrackStore*tracks){ctx_=ctx;tracks_=tracks;}
  void SetEvent(Event event){event_=std::move(event);}
  const char* Reserve(uint64_t epoch,uint64_t id,const FollowSettings&s){
    if(!ctx_||!tracks_||!s.Valid())return "follow_args";
    VehicleTelemetry t{};
    if(!ctx_->Vehicle()->ReadTelemetry(t))return "telemetry";
    if(t.status!=MAICRO_FLIGHT_STATUS_IN_AIR)return "notinair";
    if(s.requireNavigation)if(const char*e=VisionNavigationError(ctx_,t,s.navigation))return e;
    if(!tracks_->Select(epoch,id,FollowNowMs()))return "target_stale";
    {std::lock_guard<std::mutex> l(m_);id_=id;epoch_=epoch;settings_=s;recon_=false;autoAcquire_=false;}
    ++request_;lease_=FollowNowMs()+10000;active_=true;return nullptr;
  }
  const char* ReserveRecon(const ReconRequest&r,const FollowSettings&s){
    if(!ctx_||!tracks_||!r.Valid()||!s.Valid())return "follow_args";
    VehicleTelemetry t{};if(!ctx_->Vehicle()->ReadTelemetry(t)||!std::isfinite(t.yawDeg))return "telemetry";
    if(t.status!=MAICRO_FLIGHT_STATUS_IN_AIR)return "notinair";
    if(r.translate)if(const char*e=VisionNavigationError(ctx_,t,r.navigation))return e;
    tracks_->ClearSelection();
    {std::lock_guard<std::mutex>l(m_);id_=epoch_=0;settings_=s;recon_=true;autoAcquire_=false;reconRequest_=r;}
    ++request_;lease_=FollowNowMs()+10000;active_=true;return nullptr;
  }
  const char* ReserveAuto(const AutoFollowRequest&r,const FollowSettings&s){
    if(!ctx_||!tracks_||!r.Valid()||!s.Valid())return "follow_args";
    VehicleTelemetry t{};if(!ctx_->Vehicle()->ReadTelemetry(t)||!std::isfinite(t.yawDeg))return "telemetry";
    if(t.status!=MAICRO_FLIGHT_STATUS_IN_AIR)return "notinair";
    tracks_->ClearSelection();
    {std::lock_guard<std::mutex>l(m_);id_=r.preferredId;epoch_=r.epoch;settings_=s;recon_=false;autoAcquire_=true;autoRequest_=r;}
    ++request_;lease_=FollowNowMs()+10000;active_=true;return nullptr;
  }
  void Cancel(){active_=false;++request_;if(tracks_)tracks_->ClearSelection();}
  void KeepAlive(){if(active_)lease_=FollowNowMs()+5000;}
  bool Active()const{return active_.load();}
  void ReportStopped(){if(event_)event_("TRK,FOLLOW_EVT,STOPPED,0\n");}
  bool Run(){
    if(!active_||!ctx_||!tracks_)return false;
    const auto token=request_.load();auto*v=ctx_->Vehicle();uint64_t id,epoch;FollowSettings settings;
    bool recon=false,autoAcquire=false;ReconRequest reconRequest;AutoFollowRequest autoRequest;
    {std::lock_guard<std::mutex> l(m_);id=id_;epoch=epoch_;settings=settings_;recon=recon_;autoAcquire=autoAcquire_;reconRequest=reconRequest_;autoRequest=autoRequest_;}
    const auto ownerLoss=v->ControlLossCount();
    std::string phase;auto publish=[&](const std::string&s){if(s!=phase){phase=s;if(event_)event_("TRK,FOLLOW_EVT,"+s+","+std::to_string(id)+","+std::to_string(epoch)+"\n");}};
    auto done=[&](const char*reason,bool acquired){
      if(acquired && v->ControlLossCount()==ownerLoss && v->ControlOwnerSnapshot()==FlightControlOwner::PSDK){if(const char*error=StopAndReleaseControl(v,&ctx_->Worker()))reason=error;}
      if(token==request_.load()){active_=false;tracks_->ClearSelection();}publish(reason);return false;
    };
    VehicleTelemetry first{};
    if(!v->ReadTelemetry(first)||first.status!=MAICRO_FLIGHT_STATUS_IN_AIR)return done("telemetry",false);
    if(recon&&reconRequest.translate)if(const char*e=VisionNavigationError(ctx_,first,reconRequest.navigation))return done(e,false);
    const auto loss=v->ControlLossCount();
    if(v->StartFlightControl())return done("authority",false);
    if(const char*err=WaitForTrackControl(v,&ctx_->Worker()))return done(err,true);
    if(v->SetVelocityControlGround())return done("mode",true);
    if(recon){
      auto check=[&]()->const char*{
        if(!active_||request_.load()!=token||ctx_->Worker().HasPending())return "STOPPED";
        if(FollowNowMs()>lease_.load())return "link_lost";
        VehicleTelemetry t{};if(!v->ReadTelemetry(t))return "telemetry";
        if(reconRequest.translate)if(const char*e=VisionNavigationError(ctx_,t,reconRequest.navigation))return e;
        if(t.status!=MAICRO_FLIGHT_STATUS_IN_AIR||t.landingCount!=first.landingCount)return "landed";
        if(v->ControlLossCount()!=loss||v->ControlOwnerSnapshot()!=FlightControlOwner::PSDK)return "authority";
        return nullptr;
      };
      const auto target=PrepareRecon(ctx_,tracks_,reconRequest,check,publish);
      if(target.error)return done(target.error,true);
      id=target.id;epoch=target.epoch;
      if(const char*e=check())return done(e,true);
      {std::lock_guard<std::mutex>l(m_);if(token==request_){id_=id;epoch_=epoch;recon_=false;}}
      publish("RECON_LOCKED");
      MAICRO_INFO("VOICE_RECON_V1 locked heading=%.1f id=%llu speed=%.2f goal=%.3f",reconRequest.heading,(unsigned long long)id,settings.speed,settings.heightFraction);
    }
    if(autoAcquire){
      autoRequest.beginDetection();
      publish("ACQUIRING");
      const uint64_t acquireDeadline=FollowNowMs()+15000;
      bool locked=false;
      while(active_&&request_.load()==token&&!ctx_->Worker().HasPending()){
        const uint64_t now=FollowNowMs();
        if(now>lease_.load())return done("link_lost",true);
        if(now>=acquireDeadline)return done("target_not_found",true);
        VehicleTelemetry t{};if(!v->ReadTelemetry(t)||!std::isfinite(t.yawDeg))return done("telemetry",true);
        if(t.status!=MAICRO_FLIGHT_STATUS_IN_AIR||t.landingCount!=first.landingCount)return done("landed",true);
        if(v->ControlLossCount()!=loss||v->ControlOwnerSnapshot()!=FlightControlOwner::PSDK)return done("authority",false);
        if(v->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return done("joystick",true);
        const int state=autoRequest.detectionState();
        if(state<0)return done("follow_not_ready",true);
        if(state>0){
          uint64_t lockedEpoch=0,lockedId=0;
          if(tracks_->SelectBest(autoRequest.epoch,autoRequest.preferredId,now,lockedEpoch,lockedId)){
            id=lockedId;epoch=lockedEpoch;locked=true;
            {std::lock_guard<std::mutex>l(m_);if(token==request_){id_=id;epoch_=epoch;autoAcquire_=false;}}
            publish("LOCKED");
            MAICRO_INFO("VISUAL_FOLLOW_V1 auto_locked id=%llu epoch=%llu speed=%.2f goal=%.3f",(unsigned long long)id,(unsigned long long)epoch,settings.speed,settings.heightFraction);
            break;
          }
        }
        if(!ctx_->Worker().SleepMs(50))break;
      }
      if(!locked)return done("STOPPED",true);
    }
    float previousSpeed=0,lastBearing=first.yawDeg;uint64_t lastGimbal=0,lastLog=0;unsigned rejected=0;
    VisionMotionRamp ramp;uint64_t motionTick=FollowNowMs();float travelled=0;
    FollowOverheadGuard overhead;
    bool loggedOverhead=false;
    while(active_&&request_.load()==token&&!ctx_->Worker().HasPending()){
      const uint64_t now=FollowNowMs();VehicleTelemetry t{};VisualBox target;
      if(now>lease_.load())return done("link_lost",true);
      if(!v->ReadTelemetry(t)||!std::isfinite(t.yawDeg))return done("telemetry",true);
      if(t.status!=MAICRO_FLIGHT_STATUS_IN_AIR||t.landingCount!=first.landingCount)return done("landed",true);
      if(v->ControlLossCount()!=loss||v->ControlOwnerSnapshot()!=FlightControlOwner::PSDK)return done("authority",false);
      if((recon&&reconRequest.translate)||settings.requireNavigation){
        if(const char*e=VisionNavigationError(ctx_,t,settings.requireNavigation?settings.navigation:reconRequest.navigation))return done(e,true);
        if(PersonSearchDistance(first.position,t.position)>settings.limitM)return done("follow_range_limit",true);
      }
      if(tracks_->Epoch()!=epoch)return done("stream_changed",true);
      if(!tracks_->Target(id,target))return done("target_lost",true);
      if(((recon&&reconRequest.translate)||settings.requireNavigation)&&(target.klass!=(settings.requireNavigation?settings.targetClass:reconRequest.targetClass)||now<target.seen||now-target.seen>400||
         !std::isfinite(target.x)||!std::isfinite(target.y)||!std::isfinite(target.confidence)||target.confidence<.3f))return done("target_lost",true);
      S_MaicroGimbalAngles angle{};
      const bool hasGimbal=v->IsGimbalAvailable();
      if(hasGimbal){
        if(v->QueryTrackGimbalAngles(angle)||!std::isfinite(angle.yaw)||!std::isfinite(angle.pitch))return done("gimbal_telemetry",true);
      }else{
        angle.yaw=t.yawDeg;angle.pitch=0.f;angle.roll=0.f;
      }
      settings.speed=VisionSpeed(settings.liveSpeed,settings.speed);
      auto motion=FollowControl(target,now,settings,angle.yaw,t.yawDeg,previousSpeed,lastBearing);
      // V2 holds as soon as an observation becomes older than 300ms; unlike legacy follow it never coasts.
      if(((recon&&reconRequest.translate)||settings.requireNavigation)&&motion.coast){motion.velocity={};motion.pitchStep=motion.yawStep=0;motion.coast=false;motion.hold=true;}
      overhead.Apply(motion,target,now,angle.pitch);
      if(overhead.Held()!=loggedOverhead){
        loggedOverhead=overhead.Held();
        MAICRO_WARN("FOLLOW_OVERHEAD_HOLD_V2 action=%s id=%llu pitch=%.2f cx=%.4f cy=%.4f height_fraction=%.4f age=%llu",
            loggedOverhead?"HOLD":"RESUME",(unsigned long long)id,angle.pitch,target.x,target.y,target.h,(unsigned long long)(now-target.seen));
      }
      if(motion.expired)return done("target_lost",true);
      const float dt=std::min(.2f,(now-motionTick)/1000.f);motionTick=now;
      if(settings.requireNavigation){travelled+=std::max(previousSpeed,t.groundSpeed)*dt;if(travelled>=settings.limitM)return done("follow_range_limit",true);}
      motion.velocity=ramp.Apply(motion.velocity,dt);
      if(v->FeedVelocity(motion.velocity,ScriptVelocityLimits()))return done("joystick",true);
      if(!motion.coast){previousSpeed=std::hypot(motion.velocity.x,motion.velocity.y);lastBearing=angle.yaw+(target.x-0.5f)*65.f;}
      publish(motion.coast?"COAST":motion.hold?"HOLD":"TRACKING");
      if(hasGimbal && !motion.coast && now-lastGimbal>=150 && (std::abs(motion.pitchStep)>0.08f||std::abs(motion.yawStep)>0.08f)){
        const auto rc=v->RotateGimbal(v->QueryGimbalMountPos(),motion.pitchStep,0,motion.yawStep,0.15f,true);lastGimbal=now;
        if(rc){++rejected;if(now-lastLog>=1000)MAICRO_WARN("VISUAL_FOLLOW_V1 gimbal rejected=0x%llx",(unsigned long long)rc);}
        else rejected=0;
        if(rejected>=10)return done("gimbal_authority",true);
      }
      if(now-lastLog>=1000){lastLog=now;MAICRO_INFO("VISUAL_FOLLOW_V1 id=%llu state=%s age=%llu speed=%.2f height_fraction=%.3f cx=%.4f cy=%.4f pitch=%.2f overhead_hold=%d",(unsigned long long)id,phase.c_str(),(unsigned long long)(now-target.seen),std::hypot(motion.velocity.x,motion.velocity.y),target.h,target.x,target.y,angle.pitch,motion.overheadHold?1:0);}
      if(!ctx_->Worker().SleepMs(50))break;
    }
    return done("STOPPED",true);
  }
 private:
  FlightContext*ctx_=nullptr;VisualTrackStore*tracks_=nullptr;Event event_;std::atomic<bool>active_{false};
  mutable std::mutex m_;uint64_t id_=0,epoch_=0;FollowSettings settings_;
  bool recon_=false,autoAcquire_=false;ReconRequest reconRequest_;AutoFollowRequest autoRequest_;
  std::atomic<uint64_t>request_{0},lease_{0};
};
} // namespace maicro
