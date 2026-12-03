#pragma once
#include <cmath>
#include "VehicleTypes.h"

namespace maicro {
// One-flight ground reference. Updated by existing subscription callbacks only;
// no flight actions, home-point writes, thread or network dependency.
class GroundTakeoffTracker {
 public:
  void Observe(E_MaicroFlightStatus state,uint32_t landingEpoch,
               const S_MaicroPosition &position,bool freshPosition,int64_t nowMs) {
    if(state!=MAICRO_FLIGHT_STATUS_STOPED && state!=MAICRO_FLIGHT_STATUS_ON_GROUND && state!=MAICRO_FLIGHT_STATUS_IN_AIR){candidateValid_=false;haveState_=false;return;}
    if(state==MAICRO_FLIGHT_STATUS_IN_AIR) {
      if(haveState_ && previous_!=MAICRO_FLIGHT_STATUS_IN_AIR) {
        home_.valid=candidateValid_ && nowMs>=candidateAt_ && nowMs-candidateAt_<=2000;
        if(home_.valid){home_.position=candidate_;home_.landingCount=landingEpoch;}
      }
    } else {
      if(haveState_ && previous_==MAICRO_FLIGHT_STATUS_IN_AIR){home_.valid=false;candidateValid_=false;}
      if(freshPosition) {
        candidateValid_=std::isfinite(position.latitude) && std::isfinite(position.longitude) &&
          std::isfinite(position.altitude) && std::abs(position.latitude)>=1e-4 &&
          std::abs(position.longitude)>=1e-4 && std::abs(position.latitude)<=90 &&
          std::abs(position.longitude)<=180 && position.satelliteNum>=10;
        if(candidateValid_){candidate_=position;candidateAt_=nowMs;}
      }
    }
    previous_=state;haveState_=true;
  }
  GroundTakeoffPoint Read(uint32_t landingEpoch) const {
    auto value=home_;value.valid=value.valid && value.landingCount==landingEpoch;return value;
  }
 private:
  GroundTakeoffPoint home_;
  S_MaicroPosition candidate_{};
  int64_t candidateAt_=0;
  bool candidateValid_=false,haveState_=false;
  E_MaicroFlightStatus previous_=MAICRO_FLIGHT_STATUS_STOPED;
};
} // namespace maicro
