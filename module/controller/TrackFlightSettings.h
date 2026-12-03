#pragma once
#include <cmath>
#include <functional>
#include "vehicle/VehicleTypes.h"

namespace maicro {
// Track-only parameters. Voice flight/formation envelopes are not changed.
struct TrackFlightSettings {
  float horizontal = 1.0f, up = 1.0f, down = 0.5f;
  float rtkTolerance = 0.3f, gpsTolerance = 0.5f, heightTolerance = 0.2f;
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
  double baseAltitude = 0; // Captured on receipt, never incremented each loop.
  double baseRelativeHeight = 0;
  double Rise() const { return aircraftId*10.0; }
  double CruiseAltitude() const { return baseAltitude+Rise(); }
};
// Hooks observe the shared legacy return loop; they never start a second worker.
using TrackHomeObserver = std::function<const char*(const char *phase, bool landing)>;
} // namespace maicro
