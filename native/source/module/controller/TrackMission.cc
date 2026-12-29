#include "TrackMission.h"
#include "MotionSequence.h"
#include <algorithm>
#include <chrono>
#include <cmath>
#include <limits>
#include "MaicroLogger.inl"
#include "ControlHandover.h"

namespace maicro {
namespace {
using Clock = std::chrono::steady_clock;
constexpr double kRad = 3.14159265358979323846 / 180.0;
void Offset(const S_MaicroPosition &from, const S_MaicroPosition &to, double &n, double &e) {
  n = (to.latitude-from.latitude)*kRad*6371000.0;
  e = std::remainder(to.longitude-from.longitude,360.0)*kRad*6371000.0*std::cos(from.latitude*kRad);
}
}
void TrackMission::Init(FlightContext *ctx, TrackMissionConfig config, Event event) {
  ctx_=ctx; conf_=config; event_=event;
  if(conf_.simMode){
    conf_.settleMs=150;
    conf_.aimMoveWaitMs=150;
    conf_.gimbalStableMs=100;
  }
}
bool TrackMission::Cancelled() const {
  if (abort_.load() || ctx_->Worker().HasPending()) return true;
  // 失联保护: 控制链路(MOP会话/网口客户端)全断持续5s → 视为中止,
  // Move/HoldWait 的 Sample 每周期都查, 退出路径会零速刹停并释放控制权。
  if (conf_.linklossAbort) {
    if (ctx_->ControlLinkAlive()) {
      linkDownSince_ = Clock::time_point{};
    } else {
      if (linkDownSince_ == Clock::time_point{}) linkDownSince_ = Clock::now();
      else if (Clock::now() - linkDownSince_ >= std::chrono::seconds(5)) {
        MAICRO_ERROR("TRACK_LINKLOSS_ABORT_V1 control link down >=5s, aborting");
        return true;
      }
    }
  }
  return false;
}
void TrackMission::Publish(const char *state, const char *detail, int index) {
  TrackMissionStatus value;
  { std::lock_guard<std::mutex> lock(mutex_);
    status_.state=state; status_.detail=detail;
    if (index>=0) status_.index=index;
    value=status_;
  }
  MAICRO_INFO("TRACK_PHOTO_RETURN_V1 state=%s phase=%s index=%d/%d",state,detail,value.index,value.total);
  if (event_) event_(value);
}
bool TrackMission::ReturnReady() {
  VehicleTelemetry now{};
  if (!ctx_ || !ctx_->Vehicle()->ReadTelemetry(now) || now.status!=MAICRO_FLIGHT_STATUS_IN_AIR) return false;
  GroundTakeoffPoint home;
  return ctx_->ReadGroundHome(home) && home.valid && home.landingCount==now.landingCount;
}
bool TrackMission::ControlReleased() {std::lock_guard<std::mutex> lock(mutex_);return status_.controlReleased;}
bool TrackMission::Stop() {
  const char *failure=StopAndReleaseControl(ctx_->Vehicle(),&ctx_->Worker());
  {std::lock_guard<std::mutex> lock(mutex_);status_.controlReleased=!failure;}
  Publish(failure ? "ERR":"ABORT",failure ? failure:"stopped_control_released");
  return !failure;
}
TrackMissionStatus TrackMission::Status() {
  const bool ready=ReturnReady();
  const auto owner=ctx_ ? ctx_->Vehicle()->ControlOwnerSnapshot():FlightControlOwner::UNKNOWN;
  std::lock_guard<std::mutex> lock(mutex_);
  if(status_.state!="RUN" && status_.state!="RETURN" &&
     (owner==FlightControlOwner::RC || owner==FlightControlOwner::MSDK))status_.controlReleased=true;
  auto result=status_; result.returnReady=ready; return result;
}
const char *TrackMission::Sample(VehicleTelemetry &sample) {
  if (Cancelled()) return "interrupted";
  const bool fresh=appReported_ ? ctx_->Vehicle()->ReadAppTelemetry(sample):(rtkNative_ ? ctx_->Vehicle()->ReadRtkTelemetry(sample):ctx_->Vehicle()->ReadTelemetry(sample));
  if(rtkNative_) {
    if(!fresh)return "rtk_absolute_unavailable";
    if(!appReported_ && sample.rtkSimulatorNavigation!=rtkSimulator_)return "navigation_source_mismatch";
    sample.position=sample.rtkPosition;sample.altitude=sample.rtkPosition.altitude;
  }
  if (!fresh || !std::isfinite(sample.position.latitude) ||
      !std::isfinite(sample.position.longitude) ||
      (!rtkNative_ && !ctx_->IsPositionSane(sample.position)) ||
      !std::isfinite(sample.altitude) || !std::isfinite(sample.yawDeg)) return "telemetry";
  // Route execution requires fresh RTK status, without requiring a particular solution.
  if (!conf_.simMode && requireTrackFix_ && !TrackRtkStatusConnected(sample))
    return "rtk_status_unavailable";
  if (sample.status!=MAICRO_FLIGHT_STATUS_IN_AIR || sample.landingCount!=landings_) return "landed";
  if (acquired_ && ctx_->Vehicle()->ControlLossCount()!=loss_) return "authority";
  std::string phase;int target;
  { std::lock_guard<std::mutex> lock(mutex_); phase=status_.state=="RETURN" ? "return_"+status_.detail : status_.detail;target=status_.index; }
  trace_.Append(sample,phase,target);
  return nullptr;
}
const char *TrackMission::Move(const S_MaicroPosition &target, double altitude,
                              float speed, bool photograph, bool holdHeading, float heading) {
  VehicleTelemetry first{};
  if (const char *err=Sample(first)) return err;
  double n,e; Offset(first.position,target,n,e);
  const double distance=std::hypot(std::hypot(n,e),altitude-first.altitude);
  if (!std::isfinite(distance) || std::hypot(n,e)>conf_.maxDistance || speed<=0) return "toofar";
  const double expected=std::max(std::hypot(n,e)/speed,
    std::abs(altitude-first.altitude)/(altitude>=first.altitude ? settings_.up:settings_.down));
  const auto deadline=Clock::now()+std::chrono::seconds(30+static_cast<int>(std::ceil(expected)*3));
  Clock::time_point settled{}, progress=Clock::now();
  const bool horizontalLeg=std::hypot(n,e)>settings_.HorizontalTolerance(first);
  double bearing=std::atan2(e,n)/kRad;
  while (Clock::now()<deadline) {
    VehicleTelemetry now{};
    if (const char *err=Sample(now)) return err;
    Offset(now.position,target,n,e);
    const double z=altitude-now.altitude,horizontal=std::hypot(n,e);
    const double horizontalTolerance=settings_.HorizontalTolerance(now);
    float relative=0;const bool heightValid=!rtkNative_ && ctx_->Vehicle()->QueryDroneRelativeHeight(relative)==0;
    {std::lock_guard<std::mutex> lock(mutex_);
      status_.targetValid=true;status_.targetLat=target.latitude;status_.targetLon=target.longitude;
      status_.distance=horizontal;status_.heightError=z;
      status_.targetRelativeHeight=heightValid ? relative+z : 0;}
    VelocityVector v{};
    if (horizontal<=horizontalTolerance && std::abs(z)<=settings_.heightTolerance &&
        (!photograph || !now.velocityFresh || now.groundSpeed<=0.2f)) {
      if (settled==Clock::time_point{}) settled=Clock::now();
    } else {
      settled={};
      if(horizontal>horizontalTolerance) {
        if(horizontal>std::max(1.0,2*horizontalTolerance))bearing=std::atan2(e,n)/kRad;
        const double yawError=holdHeading ? MotionHeadingError(heading,now.yawDeg) :
            (horizontalLeg ? std::remainder(bearing-now.yawDeg,360.0):0);
        v.yaw=std::max(-25.0,std::min(25.0,yawError*0.8));
        if(std::abs(yawError)<=10.0) {
          const double scale=std::min(0.7,static_cast<double>(speed)/horizontal);
          v.x=n*scale;v.y=e*scale;
        }
      }
      if(std::abs(z)>settings_.heightTolerance)
        v.z=std::max(-static_cast<double>(settings_.down),std::min(static_cast<double>(settings_.up),z*0.7));
    }
    if (Cancelled()) return "interrupted";
    if (ctx_->Vehicle()->FeedVelocity(v,ScriptVelocityLimits())) return "joystick";
    if (settled!=Clock::time_point{} && Clock::now()-settled>=std::chrono::milliseconds(photograph ? std::max(1000u,conf_.settleMs):(holdHeading ? 150u : conf_.settleMs))) return nullptr;
    if (Clock::now()-progress>=std::chrono::seconds(1)) {
      auto s=Status(); Publish(s.state.c_str(),s.detail.c_str()); progress=Clock::now();
    }
    if (!ctx_->Worker().SleepMs(conf_.periodMs)) return "interrupted";
  }
  return "timeout";
}
const char *TrackMission::PlayGimbal(const S_TrackPoint &wp) {
  auto *v=ctx_->Vehicle();const auto mount=v->QueryGimbalMountPos();
  const bool strict=wp.gYawAct||wp.gRollAct;
  auto read=[&](S_MaicroGimbalAngles &angles){return strict?v->QueryTrackGimbalAngles(angles):v->QueryGimbalAngles(angles);};
  S_MaicroGimbalAngles now{};
  if (read(now)) return strict?"gimbal_telemetry":nullptr;  // 读不到角度就跳过回放, 不中止
  if(strict) {
    const auto limit=Clock::now()+std::chrono::milliseconds(std::max(8000u,conf_.gimbalSettleMs));
    auto next=Clock::time_point{};
    while(Clock::now()<limit){
      if(const char *err=HoldWait(100))return err;
      if(read(now))return "gimbal_telemetry";
      const float pitch=wp.gPitch-now.pitch,roll=wp.gRollAct?wp.gRoll-now.roll:0;
      const float yaw=wp.gYawAct?std::remainder(wp.gYaw-now.yaw,360.0f):0;
      if(std::abs(pitch)<1.5f && std::abs(roll)<1.5f && std::abs(yaw)<2.0f)return nullptr;
      if(Clock::now()>=next){
        auto clip=[](float x,float max){return std::max(-max,std::min(max,x));};
        if(v->RotateGimbal(mount,clip(pitch,90),clip(roll,45),clip(yaw,90),.5f,true))return "gimbal_command";
        next=Clock::now()+std::chrono::milliseconds(600);
      }
    }
    return Cancelled()?"interrupted":"gimbal_align_timeout";
  }
  float dPitch=wp.gPitch-now.pitch;
  if(dPitch>90.0f)dPitch=90.0f; if(dPitch<-90.0f)dPitch=-90.0f;
  float dRoll=0,dGyaw=0;
  if(wp.gRollAct){dRoll=wp.gRoll-now.roll;if(dRoll>45.0f)dRoll=45.0f;if(dRoll<-45.0f)dRoll=-45.0f;}
  if(wp.gYawAct){dGyaw=wp.gYaw-now.yaw;while(dGyaw>180.0f)dGyaw-=360.0f;while(dGyaw<-180.0f)dGyaw+=360.0f;if(dGyaw>90.0f)dGyaw=90.0f;if(dGyaw<-90.0f)dGyaw=-90.0f;}
  float rotateTime=conf_.gimbalSettleMs/3000.0f;
  if(rotateTime>2.0f)rotateTime=2.0f; if(rotateTime<0.3f)rotateTime=0.3f;
  if(v->RotateGimbal(mount,dPitch,dRoll,dGyaw,rotateTime,true)&&strict)return "gimbal_command";
  auto deadline=Clock::now()+std::chrono::milliseconds(conf_.gimbalSettleMs);
  while(Clock::now()<deadline){
    if(const char *err=HoldWait(200))return err;
    S_MaicroGimbalAngles chk{};
    if(!read(chk) &&
       std::abs(chk.pitch-wp.gPitch)<1.5f &&
       (!wp.gRollAct||std::abs(chk.roll-wp.gRoll)<1.5f) &&
       (!wp.gYawAct||std::abs(std::remainder(chk.yaw-wp.gYaw,360.0f))<2.0f))return Cancelled()?"interrupted":nullptr;
  }
  return Cancelled()?"interrupted":strict?"gimbal_align_timeout":nullptr;
}
// 绝对机头朝向(北0顺时针), 角速率闭环, 与返航转向同参数。
const char *TrackMission::YawAbsolute(float targetYawDeg) {
  while(targetYawDeg<0)targetYawDeg+=360.0f;
  while(targetYawDeg>=360.0f)targetYawDeg-=360.0f;
  bool aligned=false;
  auto deadline=Clock::now()+std::chrono::seconds(10);
  while(Clock::now()<deadline){
    VehicleTelemetry now{};if(const char *err=Sample(now))return err;
    double err=std::remainder(targetYawDeg-now.yawDeg,360.0);
    if(std::abs(err)<=5.0){aligned=true;break;}
    float rate=(float)(err*1.5);
    if(rate>30.0f)rate=30.0f; else if(rate<-30.0f)rate=-30.0f;
    if(rate>0&&rate<10.0f)rate=10.0f; else if(rate<0&&rate>-10.0f)rate=-10.0f;
    VelocityVector v{};v.yaw=rate;
    if(ctx_->Vehicle()->FeedVelocity(v,ScriptVelocityLimits()))return "joystick";
    if(!ctx_->Worker().SleepMs(100))return "interrupted";
  }
  VelocityVector z{};
  if(ctx_->Vehicle()->FeedVelocity(z,ScriptVelocityLimits()))return "joystick";
  return Cancelled()?"interrupted":aligned?nullptr:"heading_timeout";
}
// Continue sending zero velocity while a camera operation waits. The ordinary
// task worker remains the only writer; STOP/takeover are checked every period.
const char *TrackMission::YawTo(const S_MaicroPosition &target) {
  auto deadline=Clock::now()+std::chrono::seconds(30);
  while (Clock::now()<deadline) {
    VehicleTelemetry now{}; if (const char *err=Sample(now)) return err;
    double n,e; Offset(now.position,target,n,e);
    if (std::hypot(n,e)<=settings_.HorizontalTolerance(now)) return nullptr;
    const double error=std::remainder(std::atan2(e,n)/kRad-now.yawDeg,360.0);
    VelocityVector v{};
    if (std::abs(error)<=10.0) {
      if (ctx_->Vehicle()->FeedVelocity(v,ScriptVelocityLimits())) return "joystick";
      return nullptr;
    }
    v.yaw=std::max(-25.0,std::min(25.0,error*0.8));
    if (ctx_->Vehicle()->FeedVelocity(v,ScriptVelocityLimits())) return "joystick";
    if (!ctx_->Worker().SleepMs(conf_.periodMs)) return "interrupted";
  }
  return "heading_timeout";
}
// Continue sending zero velocity while a camera operation waits. The ordinary
// task worker remains the only writer; STOP/takeover are checked every period.
const char *TrackMission::HoldWait(unsigned durationMs) {
  const auto end=Clock::now()+std::chrono::milliseconds(durationMs);
  do {
    VehicleTelemetry now{};if(const char *err=Sample(now))return err;
    if(ctx_->Vehicle()->FeedVelocity(VelocityVector{},ScriptVelocityLimits()))return "joystick";
    if(Clock::now()>=end)break;
    const auto left=std::chrono::duration_cast<std::chrono::milliseconds>(end-Clock::now()).count();
    if(!ctx_->Worker().SleepMs(std::min<unsigned>(std::max(1u,conf_.periodMs),std::max<int64_t>(1,left))))return "interrupted";
  } while(Clock::now()<end);
  return nullptr;
}
void TrackMission::LogGimbal(const char *stage) {
  auto *v=ctx_->Vehicle();VehicleTelemetry now{};
  const bool telemetry=v->ReadTelemetry(now);
  const float unknown=std::numeric_limits<float>::quiet_NaN();
  S_MaicroGimbalAngles a{};a.pitch=a.yaw=unknown;
  const auto read=v->QueryTrackGimbalAngles(a);
  const double delta=telemetry && !read ? std::remainder(a.yaw-now.yawDeg,360.0):unknown;
  const auto current=Status();
  MAICRO_INFO("TRACK_PHOTO_GIMBAL_V3 TRACK_GIMBAL_DIAG_V1 stage=%s point=%d pitch=%.2f gimbal_yaw=%.2f aircraft_yaw=%.2f yaw_delta=%.2f read_rc=0x%llx telemetry=%d sample=%llu angle_gate=0",
    stage,current.index,a.pitch,a.yaw,telemetry ? now.yawDeg:unknown,delta,
    (unsigned long long)read,telemetry,(unsigned long long)v->TrackGimbalSampleSequence());
}
const char *TrackMission::LevelGimbal(const char *context,unsigned timeoutMs) {
  // User policy: issue recenter, then continue after a short movement interval.
  // Attitude samples are diagnostic only; no yaw/pitch threshold gates a photo.
  auto *v=ctx_->Vehicle();const auto mount=v->QueryGimbalMountPos();
  for(int attempt=0;attempt<3;++attempt) {
    VehicleTelemetry now{};if(const char *err=Sample(now))return err;
    const auto rc=v->ResetGimbal(mount);
    MAICRO_INFO("TRACK_PHOTO_SIMPLE_V1 context=%s action=recenter attempt=%d sdk_rc=0x%llx angle_gate=0",
      context,attempt+1,(unsigned long long)rc);
    if(!rc || (uint64_t)rc!=0x600000006ULL || attempt==2)break;
    if(const char *err=HoldWait(conf_.gimbalRetryMs))return err;
  }
  const unsigned wait=std::max(conf_.gimbalStableMs,conf_.aimMoveWaitMs);
  if(const char *err=HoldWait(timeoutMs ? std::min(wait,timeoutMs):wait))return err;
  LogGimbal(context);
  // Retain the older image marker without claiming an angle was confirmed.
  MAICRO_INFO("TRACK_PHOTO_GIMBAL_V2 policy=command_then_continue context=%s",context);
  return Cancelled() ? "interrupted":nullptr;
}
const char *TrackMission::Photo(bool confirmedBeforeRetry) {
  auto *v=ctx_->Vehicle();const auto mount=v->QueryGimbalMountPos();
  if(!confirmedBeforeRetry) {
    if(const char *err=LevelGimbal("pre"))return err;
    S_MaicroGimbalAngles angle{};const auto read=v->QueryTrackGimbalAngles(angle);
    // Use a valid pitch only to calculate the relative command. Missing or
    // discrepant feedback never prevents the requested shutter operation.
    const float delta=!read && std::isfinite(angle.pitch) ? -45.0f-angle.pitch:-45.0f;
    for(int attempt=0;attempt<3;++attempt) {
      VehicleTelemetry now{};if(const char *err=Sample(now))return err;
      const auto rc=v->RotateGimbal(mount,delta,0,0,0.5,true);
      MAICRO_INFO("TRACK_PHOTO_SIMPLE_V1 action=pitch_down target=-45 relative=%.2f attempt=%d sdk_rc=0x%llx angle_gate=0",
        delta,attempt+1,(unsigned long long)rc);
      if(!rc || (uint64_t)rc!=0x600000006ULL || attempt==2)break;
      if(const char *err=HoldWait(conf_.gimbalRetryMs))return err;
    }
    if(const char *err=HoldWait(conf_.aimMoveWaitMs))return err;
    LogGimbal("before_shutter");
    if(Cancelled())return "interrupted";
    // Never automatically retry a shutter request: an error/timeout can still
    // correspond to a real exposure. Only confirmed captures can be resumed.
    if(v->StartTrackPhoto())return "camera_shutter";
    const auto start=Clock::now();bool captured=false;
    while(Clock::now()-start<std::chrono::seconds(15)) {
      VehicleTelemetry now{};if(const char *err=Sample(now))return err;
      const int state=v->TrackPhotoState();
      if(state<0)return "camera_status";
      if(state==0 && Clock::now()-start>=std::chrono::milliseconds(conf_.photoMinWaitMs)){captured=true;break;}
      if(const char *err=HoldWait(conf_.periodMs))return err;
    }
    if(!captured)return "camera_timeout";
    const auto current=Status();photoReceiptIndex_=current.index;photoReceiptLandings_=landings_;
    // Fingerprint is set by Run before this capture and retained only for a
    // retry of the same interrupted post-capture recenter in this flight.
    Publish("RUN","photo_captured",current.index);
  }
  const auto current=Status();Publish("RUN","photo_recenter",current.index);
  MAICRO_INFO("TRACK_PHOTO_GIMBAL_V3 stage=post_photo_recenter already_captured=%d",confirmedBeforeRetry);
  if(const char *err=LevelGimbal("post"))return err;
  photoReceiptIndex_=0;
  return nullptr;
}
bool TrackMission::Finish(const char *failure, bool landed) {
  auto *v=ctx_->Vehicle();
  if (failure && landing_ && v->ExternalControlLossCount()==externalLoss_) {
    const auto cancelled=v->CancelAutoLanding();
    MAICRO_INFO("TRACK_PHOTO_RETURN_V1 cancel landing result=%lld",(long long)cancelled);
    if (cancelled) failure="landing_cancel_failed";
  }
  if (acquired_ && v->ControlLossCount()==loss_) {
    if (!landed) {
      if(const char *error=StopAndReleaseControl(v,&ctx_->Worker())) failure=error;
    } else if(v->StopFlightControl()) failure="control_release_failed";
  }
  const auto owner=v->ControlOwnerSnapshot();
  const bool released=owner==FlightControlOwner::RC || owner==FlightControlOwner::MSDK;
  {std::lock_guard<std::mutex> lock(mutex_);status_.controlReleased=released;}
  acquired_=false; landing_=false;
  const char *state=failure ? (std::string(failure)=="interrupted" ? "ABORT" : "ERR") : (landed ? "LANDED" : "DONE");
  const char *detail=failure ? failure : (landed ? "landed" : "hover_at_end");
  if (traceOwned_) {
    VehicleTelemetry last{};
    if ((appReported_ ? v->ReadAppTelemetry(last):(rtkNative_ ? v->ReadRtkTelemetry(last):v->ReadTelemetry(last))) && (rtkNative_ || ctx_->IsPositionSane(last.position))) {
      if(rtkNative_){last.position=last.rtkPosition;last.altitude=last.rtkPosition.altitude;}
      std::string phase;int target;
      {std::lock_guard<std::mutex> lock(mutex_);phase=status_.state=="RETURN" ? "return_"+status_.detail : status_.detail;target=status_.index;}
      trace_.Append(last,phase,target,true);
    }
    trace_.End(state,detail);
  }
  traceOwned_=false;
  Publish(state,detail);
  return !failure;
}
bool TrackMission::Run(const S_Track &track, int startIndex, float speed) {
  TrackFlightSettings settings;settings.horizontal=speed;
  return Run(track,startIndex,settings);
}
bool TrackMission::Run(const S_Track &track,int startIndex,const TrackFlightSettings &settings) {
  if(!settings.Valid() || !ctx_ || track.pts.empty() || startIndex<1 || startIndex>static_cast<int>(track.pts.size()))return false;
  if(settings.motionSequence && (!MotionSequenceValid(track,startIndex) || TrackStore::Fingerprint(track)!=settings.motionFingerprint))return Finish("motion_track_required");
  appReported_=track.pts.front().heightReference==TrackHeightReference::AppReported;
  rtkSimulator_=track.pts.front().heightReference==TrackHeightReference::Simulator;
  rtkNative_=appReported_ || rtkSimulator_ || track.pts.front().heightReference==TrackHeightReference::RtkNative;
  if(std::any_of(track.pts.begin(),track.pts.end(),[&](const S_TrackPoint &p){return p.heightReference!=track.pts.front().heightReference;}))return Finish("height_reference");
  requireTrackFix_ = true;
  requireFleetHeight_ = track.name.compare(0, 3, "ud_") == 0;
  if (requireFleetHeight_ && startIndex != 1) return false;
  const auto previous=Status();
  const auto fingerprint=TrackStore::Fingerprint(track);
  const bool retryConfirmed=previous.state=="ERR" && previous.name==track.name &&
    previous.index==startIndex && previous.detail.compare(0,12,"camera_post_")==0 &&
    photoReceiptIndex_==startIndex && photoReceiptFingerprint_==fingerprint;
  if(!retryConfirmed)photoReceiptIndex_=0;
  photoReceiptFingerprint_=fingerprint;
  settings_=settings;const float speed=settings.horizontal;
  {std::lock_guard<std::mutex> lock(mutex_);status_.state="RUN";status_.detail="acquiring";status_.settings=settings;status_.motionSequence=settings.motionSequence;status_.motionCompleted=0;status_.controlReleased=false;status_.targetValid=false;}
  acquired_=false; landing_=false; traceOwned_=false;
  { std::lock_guard<std::mutex> lock(mutex_); status_.name=track.name; status_.total=track.pts.size(); status_.index=startIndex-1; }
  VehicleTelemetry first{};
  if (!(appReported_ ? ctx_->Vehicle()->ReadAppTelemetry(first):(rtkNative_ ? ctx_->Vehicle()->ReadRtkTelemetry(first):ctx_->Vehicle()->ReadTelemetry(first)))) return Finish(rtkNative_?"rtk_absolute_unavailable":"telemetry");
  landings_=first.landingCount; acquired_=false; landing_=false;
  if (const char *err=Sample(first)) return Finish(err);
  loss_=ctx_->Vehicle()->ControlLossCount();
  externalLoss_=ctx_->Vehicle()->ExternalControlLossCount();
  if (ctx_->Vehicle()->StartFlightControl()) return Finish("authority");
  acquired_=true;
  if(const char *err=WaitForTrackControl(ctx_->Vehicle(),&ctx_->Worker()))return Finish(err);
  if (ctx_->Vehicle()->SetVelocityControlGround()) return Finish("mode");
  // Commit a new origin only once the replay really has flight control. A
  // rejected attempt must not replace the previous valid return reference.
  if (const char *err=Sample(first)) return Finish(err);
  { std::lock_guard<std::mutex> lock(mutex_); origin_=first; originValid_=!rtkNative_; /* Legacy return planner uses relative/fused height. */ }
  float32_t initialRelative=0;
  if(!rtkNative_ && (ctx_->Vehicle()->QueryDroneRelativeHeight(initialRelative) || !std::isfinite(initialRelative))) return Finish("height");
  if (requireFleetHeight_) {
    const auto &start = track.pts.front();
    S_MaicroPosition target=first.position;
    target.latitude=start.lat; target.longitude=start.lon;
    double north,east; Offset(first.position,target,north,east);
    if (std::hypot(north,east)>1.0 || std::abs(rtkNative_ ? first.altitude-start.absoluteHeight:initialRelative-start.relH)>1.0)
      return Finish("formation_start_changed");
  }
  trace_.Begin(track,first,initialRelative);traceOwned_=true;
  const auto follow=settings.motionSequence ? 0 : ctx_->Vehicle()->SetGimbalMode(ctx_->Vehicle()->QueryGimbalMountPos(),MAICRO_GIMBAL_MODE_YAW_FOLLOW);
  if(settings.motionSequence)MAICRO_INFO("MOTION_SEQUENCE_V1 begin points=%d gimbal_untouched=1",(int)track.pts.size());
  else MAICRO_INFO("TRACK_PHOTO_SIMPLE_V1 action=yaw_follow sdk_rc=0x%llx angle_gate=0",(unsigned long long)follow);
  MAICRO_INFO("TRACK_ROUTE_SPEED_V1 run speed=%.3f m/s",(double)speed);
  MAICRO_INFO("TRACK_GPS_PREPARE_POLICY_V1 replay started solution=%u fresh=%d satellites=%u",first.rtkSolution,first.rtkSolutionFresh,first.position.satelliteNum);
  for (int i=startIndex-1;i<static_cast<int>(track.pts.size());++i) {
    Publish("RUN","flying",i+1);
    VehicleTelemetry now{}; if (const char *err=Sample(now)) return Finish(err);
    float32_t height=0;
    if(!rtkNative_ && (ctx_->Vehicle()->QueryDroneRelativeHeight(height) || !std::isfinite(height))) return Finish("height");
    const auto &wp=track.pts[i];
    const double delta=wp.relH-height;
    if (!track.imported && wp.heightReference==TrackHeightReference::SeaLevel &&
        (!now.seaLevelAltitudeFresh || std::abs(now.altitude+delta-wp.absoluteHeight)>conf_.altitudeCrossCheck))
      return Finish("height_reference");
    if(i==startIndex-1 && !track.imported && wp.heightReference==TrackHeightReference::LegacyEllipsoid)
      MAICRO_WARN("TRACK_HEIGHT_LEGACY relative-only replay; historical ellipsoid is not MSL");
    S_MaicroPosition target=now.position; target.latitude=wp.lat; target.longitude=wp.lon;
    if(settings.motionSequence) {
      Publish("RUN","motion_heading",i+1);
      if(const char *err=YawAbsolute(wp.dYaw))return Finish(err);
    } else if(const char *err=YawTo(target))return Finish(err);
    // Keep the existing forward/level operation between legs. There is no
    // angle-confirmation wait and no angle-based failure path.
    Publish("RUN",settings.motionSequence?"motion_move":"heading_gimbal",i+1);
    if(!conf_.simMode && !settings.motionSequence){
      if(const char *err=LevelGimbal("heading",std::min(1500u,conf_.gimbalTimeoutMs)))return Finish(err);
    }
    Publish("RUN","flying",i+1);
    float legSpeed=speed;
    if(wp.speed>0){legSpeed=wp.speed;if(legSpeed<0.3f)legSpeed=0.3f;if(legSpeed>3.0f)legSpeed=3.0f;}
    if(rtkNative_ && std::abs(wp.absoluteHeight-now.altitude)>conf_.maxDistance)return Finish("toofar");
    if (const char *err=Move(target,rtkNative_ ? wp.absoluteHeight:now.altitude+delta,legSpeed,wp.takePhoto,settings.motionSequence,wp.dYaw)) return Finish(err);
    if(wp.yawAct && !settings.motionSequence){
      Publish("RUN","yaw_turn",i+1);
      if(const char *err=YawAbsolute(wp.dYaw))return Finish(err);
    }
    if(!settings.motionSequence) {
      if(const char *err=PlayGimbal(wp))return Finish(err);
    } else {
      {std::lock_guard<std::mutex> lock(mutex_);status_.motionCompleted=i+1;}
      Publish("RUN","motion_point_done",i+1);
      MAICRO_INFO("MOTION_SEQUENCE_V1 completed=%d/%d yaw=%.2f speed=%.2f",i+1,(int)track.pts.size(),(double)wp.dYaw,(double)legSpeed);
    }
    if (wp.takePhoto) {
      Publish("RUN","photo_aim",i+1);
      const bool confirmed=retryConfirmed && i==startIndex-1 && photoReceiptLandings_==landings_;
      if (const char *err=Photo(confirmed)) return Finish(err);
      Publish("RUN","photo_complete",i+1);
    }
    if(wp.dwellS>0){
      Publish("RUN","dwell",i+1);
      unsigned ms=(unsigned)(wp.dwellS*1000.0f);
      if(ms>600000u)ms=600000u;
      if(const char *err=HoldWait(ms))return Finish(err);
    }
  }
  return Finish(nullptr);
}
bool TrackMission::ReturnToStart(const TrackHomeReturn &request) {
  rtkNative_=false;
  if(request.aircraftId<1 || request.aircraftId>3 || !request.settings.Valid() ||
     !request.home.valid || !std::isfinite(request.baseAltitude) ||
     !std::isfinite(request.baseRelativeHeight)) return false;
  requireTrackFix_ = requireFleetHeight_ = false;
  settings_=request.settings;
  acquired_=false;landing_=false;traceOwned_=false;landings_=request.home.landingCount;
  {std::lock_guard<std::mutex> lock(mutex_);status_.state="RETURN";status_.detail="acquiring";status_.settings=settings_;status_.controlReleased=false;status_.targetValid=false;}
  VehicleTelemetry now{};if(const char *err=Sample(now))return Finish(err);
  if(request.CruiseRelativeHeight()>500)return Finish("return_height");
  double n,e;Offset(now.position,request.home.position,n,e);
  if(std::hypot(n,e)>conf_.maxDistance)return Finish("toofar");
  loss_=ctx_->Vehicle()->ControlLossCount();externalLoss_=ctx_->Vehicle()->ExternalControlLossCount();
  if(ctx_->Vehicle()->StartFlightControl())return Finish("authority");
  acquired_=true;
  if(const char *err=WaitForTrackControl(ctx_->Vehicle(),&ctx_->Worker()))return Finish(err);
  if(ctx_->Vehicle()->SetVelocityControlGround())return Finish("mode");
  if(trace_.Page("-",0,0).runId=="-") {
    S_Track empty;empty.name="航迹返航";
    trace_.Begin(empty,now,request.baseRelativeHeight);
  } else trace_.Resume();
  traceOwned_=true;
  Publish("RETURN",("height_"+std::to_string(request.aircraftId*10)+"m").c_str(),0);
  const auto climbPosition=now.position;
  MAICRO_INFO("TRACK_HOME_RETURN_V2 TRACK_HOME_ALTITUDE_V3 aircraft=%d requested_ground_height=%.1f effective_ground_height=%.3f ground_alt=%.3f target_alt=%.3f ground_home=%.9f,%.9f landing_epoch=%u",
    request.aircraftId,request.ReturnHeight(),request.CruiseRelativeHeight(),request.GroundAltitude(),request.CruiseAltitude(),
    request.home.position.latitude,request.home.position.longitude,landings_);
  if(const char *err=Move(climbPosition,request.CruiseAltitude(),settings_.horizontal))return Finish(err);
  const char *reason=nullptr;
  auto nextReturnLog=Clock::now();
  const TrackHomeObserver observe=[&](const char *phase,bool landing)->const char* {
    if(landing)landing_=true; // The SDK landing command has already been accepted.
    std::string previous;{std::lock_guard<std::mutex> lock(mutex_);previous=status_.detail;}
    if(previous!=phase)Publish("RETURN",phase,0);
    if(Cancelled())return "interrupted";
    VehicleTelemetry sample{};
    if(landing) {
      landing_=true;
      if(!ctx_->Vehicle()->ReadTelemetry(sample))return "telemetry";
      if(ctx_->Vehicle()->ExternalControlLossCount()!=externalLoss_)return "authority";
      trace_.Append(sample,"return_landing",0);
    } else if(const char *error=Sample(sample))return error;
    Offset(sample.position,request.home.position,n,e);
    if(Clock::now()>=nextReturnLog) {
      MAICRO_INFO("TRACK_RETURN_POSITION_V3 phase=%s solution=%u fresh=%d home=%.9f,%.9f position=%.9f,%.9f home_error=%.3f north_error=%.3f east_error=%.3f owner=%d",
        phase,sample.rtkSolution,sample.rtkSolutionFresh,request.home.position.latitude,request.home.position.longitude,
        sample.position.latitude,sample.position.longitude,std::hypot(n,e),-n,-e,(int)ctx_->Vehicle()->ControlOwnerSnapshot());
      nextReturnLog=Clock::now()+std::chrono::seconds(1);
    }
    {std::lock_guard<std::mutex> lock(mutex_);
      status_.targetValid=true;status_.targetLat=request.home.position.latitude;status_.targetLon=request.home.position.longitude;
      status_.targetRelativeHeight=landing ? 0:request.CruiseRelativeHeight();
      status_.distance=std::hypot(n,e);status_.heightError=landing ? request.GroundAltitude()-sample.altitude:request.CruiseAltitude()-sample.altitude;}
    return nullptr;
  };
  if(!ctx_->RunTrackHomeReturn(request,observe,&reason))return Finish(reason ? reason:"return_failed");
  if(!ctx_->Vehicle()->ReadTelemetry(now) || now.status!=MAICRO_FLIGHT_STATUS_STOPED || now.landingCount==landings_)
    return Finish("landing_unconfirmed");
  return Finish(nullptr,true);
}
} // namespace maicro
