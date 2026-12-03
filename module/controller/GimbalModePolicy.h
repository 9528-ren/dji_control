#pragma once
#include "vehicle/VehicleBase.h"
namespace maicro {
struct GimbalModeAttempt {
  E_MaicroGimbalMode selected=MAICRO_GIMBAL_MODE_FREE;
  int64_t followResult=0,finalResult=0;
};
// PSDK 3.17 release notes include Manifold 3 yaw-follow pitch fixes.
// Aircraft that reject the mode keep the previously supported FREE behavior.
inline GimbalModeAttempt ConfigureForwardGimbal(VehicleBase *vehicle,E_MaicroMountPosition mount) {
  GimbalModeAttempt result;
  result.followResult=vehicle->SetGimbalMode(mount,MAICRO_GIMBAL_MODE_YAW_FOLLOW);
  if(result.followResult==0){result.selected=MAICRO_GIMBAL_MODE_YAW_FOLLOW;return result;}
  result.finalResult=vehicle->SetGimbalMode(mount,MAICRO_GIMBAL_MODE_FREE);
  return result;
}
}
