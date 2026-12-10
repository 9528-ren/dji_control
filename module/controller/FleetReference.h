#pragma once
#include <cmath>
#include "FormationPlan.h"
#include "vehicle/VehicleTypes.h"

namespace maicro { namespace fleet {
// Site preset, not a per-aircraft takeoff or arrival measurement. All three
// aircraft must use this identical file. Heights are WGS84 ellipsoid metres.
constexpr double kPi = 3.14159265358979323846;
constexpr double kRadius = 6371000.0;
constexpr double kLatitude = 32.037418212;
constexpr double kLongitude = 118.934119883;
constexpr double kGroundHeight = 21.943;
constexpr double kHeading = 33.0;
constexpr double kSpacing = 5.0;
constexpr double kFirstHorizontal = 20.0 * 0.86602540378443864676;
constexpr double kFinalHorizontal = kFirstHorizontal + 10.0;
constexpr double kFlightHeight = 7.0;
inline bool Role(int role) { return role >= 1 && role <= 3; }
inline formation::Point Offset(const S_MaicroPosition &p) {
  const double n=(p.latitude-kLatitude)*kPi/180.0*kRadius;
  const double e=std::remainder(p.longitude-kLongitude,360.0)*kPi/180.0*
    kRadius*std::cos(kLatitude*kPi/180.0);
  const double yaw=kHeading*kPi/180.0;
  return {n*std::cos(yaw)+e*std::sin(yaw),
          -n*std::sin(yaw)+e*std::cos(yaw), p.altitude-kGroundHeight};
}
inline formation::Point Slot(int role, double forward=kFinalHorizontal) {
  return {forward,(role-2)*kSpacing,kFlightHeight};
}
inline S_MaicroPosition Position(const formation::Point &p) {
  const double yaw=kHeading*kPi/180.0;
  const double n=p.forward*std::cos(yaw)-p.right*std::sin(yaw);
  const double e=p.forward*std::sin(yaw)+p.right*std::cos(yaw);
  return {kLongitude+e/(kRadius*std::cos(kLatitude*kPi/180.0))*180.0/kPi,
          kLatitude+n/kRadius*180.0/kPi,
          static_cast<float32_t>(kGroundHeight+p.up), 0};
}
// Use the same WGS84 fused position as PREPARE, consistently for every fleet
// leg. RTK state is advisory, not a second coordinate source or motion gate.
inline const S_MaicroPosition &NavigationPosition(const VehicleTelemetry &s) {
  return s.position;
}
inline VehicleTelemetry Frame(int role,uint32_t landingCount) {
  VehicleTelemetry s{};
  s.position=Position(Slot(role));
  s.altitude=s.position.altitude; s.yawDeg=kHeading;
  s.landingCount=landingCount;
  return s;
}
}} // namespace maicro::fleet
