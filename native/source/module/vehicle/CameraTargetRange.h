#pragma once
#include <cmath>
#include <cstdint>
namespace maicro {
struct CameraTargetRange {
  int64_t sdkResult = -1;
  bool enabled = false;
  uint8_t exception = 255;
  double latitude = 0, longitude = 0, altitude = 0, distance = 0;
  double screenX = 0, screenY = 0;
  // SDK query receipt time, NOT the camera's measurement timestamp. This API
  // does not provide source time; do not use receipt age as flight-ready proof.
  uint64_t receivedMs = 0;
  const char *State() const {
    if(sdkResult!=0)return "SDK_ERROR";
    if(!enabled)return "DISABLED";
    if(exception!=0)return "RANGE_EXCEPTION";
    if(!std::isfinite(distance)||distance<=0||!std::isfinite(screenX)||!std::isfinite(screenY)||
       screenX<0||screenX>1||screenY<0||screenY>1)return "INVALID";
    return "AVAILABLE";
  }
  bool HasCoordinates() const {
    return sdkResult==0&&enabled&&exception==0&&std::isfinite(latitude)&&std::isfinite(longitude)&&
      std::isfinite(altitude)&&latitude>=-90&&latitude<=90&&longitude>=-180&&longitude<=180&&
      (latitude!=0||longitude!=0);
  }
};
} // namespace maicro
