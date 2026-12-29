#pragma once
#include <atomic>
#include <cmath>
#include <cstdint>
#include "controller/FlightContext.h"

namespace maicro {
enum class VisionNavigationPolicy { FusedPosition=0, FloatOrFix=1 };
constexpr int kManualRegionClass=-2;
struct VisionTaskSettings {
  enum Kind { PERSON, PHOTO, ROI_FOLLOW, ROI_PHOTO } kind=PERSON;
  float heading=0,speed=1,limitM=20,cameraPitch=0,heightFraction=.35f;
  int targetClass=0;
  VisionNavigationPolicy navigation=VisionNavigationPolicy::FusedPosition;
  uint64_t roiEpoch=0,roiToken=0;
  bool Manual()const{return kind==ROI_FOLLOW||kind==ROI_PHOTO;}
  bool Valid()const{
    return std::isfinite(heading)&&heading>=0&&heading<360&&std::isfinite(speed)&&speed>=.2f&&speed<=2&&
      std::isfinite(limitM)&&limitM>=5&&limitM<=100&&std::isfinite(cameraPitch)&&cameraPitch>=-70&&cameraPitch<=0&&
      std::isfinite(heightFraction)&&heightFraction>=.15f&&heightFraction<=.65f&&
      (navigation==VisionNavigationPolicy::FusedPosition||navigation==VisionNavigationPolicy::FloatOrFix)&&
      (Manual()?(roiEpoch&&roiToken):(targetClass>=0&&targetClass<80));
  }
};
// One per aircraft/controller. Speed changes are read by the existing flight worker,
// rather than starting a second controller or resubmitting a mission.
struct LiveVisionSpeed {
  std::atomic<float>limit{1.f};
  bool Set(float value){if(!std::isfinite(value)||value<.2f||value>2.f)return false;limit=value;return true;}
};
inline const char* VisionNavigationError(FlightContext*ctx,const VehicleTelemetry&t,VisionNavigationPolicy policy){
  if(!std::isfinite(t.yawDeg))return "attitude_invalid";
  if(!std::isfinite(t.position.latitude)||!std::isfinite(t.position.longitude)||
     !std::isfinite(t.altitude)||!ctx->IsPositionSane(t.position))return "position_invalid";
  if(!t.velocityFresh)return "velocity_stale";
  if(!std::isfinite(t.groundSpeed)||t.groundSpeed<0)return "velocity_invalid";
  if(policy==VisionNavigationPolicy::FloatOrFix){
    if(!t.rtkSolutionFresh)return "rtk_stale";
    if(t.rtkSolution!=34&&t.rtkSolution!=50)return "rtk_solution_unusable";
  }
  return nullptr;
}
inline float VisionSpeed(const LiveVisionSpeed*live,float fallback){return live?live->limit.load():fallback;}
// Limit acceleration after speed changes. A requested halt always takes effect immediately.
class VisionMotionRamp {
 public:
  VelocityVector Apply(VelocityVector out,float dt){
    const float speed=std::hypot(out.x,out.y);
    if(speed<.001f){x_=y_=0;return out;}
    const float delta=std::hypot(out.x-x_,out.y-y_),step=.8f*std::max(0.f,std::min(.2f,dt));
    if(delta>step&&delta>0){out.x=x_+(out.x-x_)*step/delta;out.y=y_+(out.y-y_)*step/delta;}
    x_=out.x;y_=out.y;return out;
  }
 private:float x_=0,y_=0;
};
} // namespace maicro
