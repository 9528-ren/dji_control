#pragma once
#include <algorithm>
#include <cmath>
#include <string>
#include <functional>
#include "vehicle/VehicleTypes.h"

namespace maicro {
inline bool TrackRtkUsable(const VehicleTelemetry &v) {
  return v.rtkSolutionFresh && (v.rtkSolution==34 || v.rtkSolution==50);
}
// Route admission/monitoring accepts readable, fresh RTK status, including solution 0.
// Position, altitude, attitude and flight-state validity are checked separately.
inline bool TrackRtkStatusConnected(const VehicleTelemetry &v) {
  return v.rtkSolutionFresh;
}
// Track-only parameters. Voice flight/formation envelopes are not changed.
struct TrackFlightSettings {
  float horizontal = 1.0f, up = 1.0f, down = 0.5f;
  float rtkTolerance = 0.3f, gpsTolerance = 0.5f, heightTolerance = 0.2f;
  std::string motionFingerprint;
  bool motionSequence = false; // Explicit MOTION_V1; never inferred from a track name.
  bool Valid() const {
    return std::isfinite(horizontal) && horizontal>=0.3f && horizontal<=3.0f &&
      std::isfinite(up) && up>=0.2f && up<=3.0f &&
      std::isfinite(down) && down>=0.2f && down<=3.0f &&
      std::isfinite(rtkTolerance) && rtkTolerance>=0.2f && rtkTolerance<=0.8f &&
      std::isfinite(gpsTolerance) && gpsTolerance>=0.2f && gpsTolerance<=0.8f;
  }
  double HorizontalTolerance(const VehicleTelemetry &v) const {
    return v.rtkSolutionFresh && v.rtkSolution==50 ? rtkTolerance : gpsTolerance;
  }
};
struct TrackHomeReturn {
  GroundTakeoffPoint home;
  TrackFlightSettings settings;
  int aircraftId = 0;
  double baseAltitude = 0; // Receipt-time navigation altitude, in the same frame as telemetry.
  double baseRelativeHeight = 0;
  double ReturnHeight() const { return aircraftId*10.0; }
  // Fusion relative height is referenced to this flight's ground takeoff point.
  // Capture the frame offset once; never add the target height to current height.
  double GroundAltitude() const { return baseAltitude-baseRelativeHeight; }
  double CruiseRelativeHeight() const { return std::max(baseRelativeHeight,ReturnHeight()); }
  double CruiseAltitude() const { return GroundAltitude()+CruiseRelativeHeight(); }
};
// Hooks observe the shared legacy return loop; they never start a second worker.
using TrackHomeObserver = std::function<const char*(const char *phase, bool landing)>;
} // namespace maicro
