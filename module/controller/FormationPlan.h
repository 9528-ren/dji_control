#pragma once
#include <array>
#include <cmath>
#include <cstddef>

namespace maicro {
namespace formation {

// Coordinates are metres FORWARD / RIGHT / UP in the heading frozen at DEPART
// completion. This planner deliberately has no dependency on DJI or the clock.
struct Point {
  double forward = 0.0;
  double right = 0.0;
  double up = 0.0;
};

enum class Pose { ORIGIN, FRONT, VERTICAL };
struct Leg { Point from; Point to; };
struct Plan { std::array<Leg, 2> legs{}; std::size_t count = 0; };

inline Point Sub(Point a, Point b) {
  return {a.forward-b.forward, a.right-b.right, a.up-b.up};
}
inline double Dot(Point a, Point b) {
  return a.forward*b.forward + a.right*b.right + a.up*b.up;
}
inline double Length(Point a) { return std::sqrt(Dot(a, a)); }
inline bool Finite(Point a) {
  return std::isfinite(a.forward) && std::isfinite(a.right) && std::isfinite(a.up);
}
inline Point Position(int role, Pose pose) {
  const double s = role == 1 ? 1.0 : role == 3 ? -1.0 : 0.0;
  if (pose == Pose::FRONT) return {5*s, 5*s, 0};
  if (pose == Pose::VERTICAL) return {0, 5*s, 5*s};
  return {};
}
inline bool Build(int role, Pose from, Pose to, Plan &plan) {
  plan = {};
  if (role < 1 || role > 3) return false;
  if (!((from == Pose::ORIGIN && to == Pose::FRONT) ||
        (from == Pose::FRONT && to == Pose::VERTICAL) ||
        (from == Pose::VERTICAL && to == Pose::ORIGIN))) return false;
  const double s = role == 1 ? 1.0 : role == 3 ? -1.0 : 0.0;
  Point start = Position(role, from);
  Point corner;
  if (to == Pose::FRONT) corner = {5*s, 0, 0};
  else if (to == Pose::VERTICAL) corner = {5*s, 5*s, 5*s};
  else corner = {0, 0, 5*s};
  plan.legs[0] = {start, corner};
  plan.legs[1] = {corner, Position(role, to)};
  plan.count = role == 2 ? 1 : 2;
  return true;
}
inline double SegmentDistance(Point p, const Leg &leg) {
  const Point d = Sub(leg.to, leg.from);
  const double l2 = Dot(d,d);
  double t = l2 > 1e-12 ? Dot(Sub(p,leg.from),d)/l2 : 0.0;
  if (t < 0) t = 0;
  if (t > 1) t = 1;
  return Length(Sub(p,{leg.from.forward+t*d.forward,
                       leg.from.right+t*d.right, leg.from.up+t*d.up}));
}
inline Point RelativeToCentre(int role, Point p) {
  // Initial layout: aircraft 1 at LEFT 5m, aircraft 2 at centre,
  // aircraft 3 at RIGHT 5m, same height and heading.
  p.right += role == 1 ? -5.0 : role == 3 ? 5.0 : 0.0;
  return p;
}

}  // namespace formation
}  // namespace maicro
