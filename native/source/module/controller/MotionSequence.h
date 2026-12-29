#pragma once
#include <cmath>
#include "TrackStore.h"
namespace maicro {
// Explicit execution mode for camera-free, heading-preserving movement sequences.
// Ordinary recorded/photo/formation tracks keep their existing playback behavior.
inline bool MotionSequenceValid(const S_Track &track, int start) {
  if (start != 1 || track.pts.empty() || track.pts.size() > 200) return false;
  // imported is the legacy relative-height sentinel, NOT proof of a web upload.
  // Modern absolute-height imports intentionally persist imported=0.
  const auto reference=track.pts.front().heightReference;
  if (reference!=TrackHeightReference::AppReported && reference!=TrackHeightReference::RtkNative &&
      reference!=TrackHeightReference::Simulator) return false;
  for (const auto &p : track.pts) {
    if (p.heightReference!=reference || !p.yawAct || !std::isfinite(p.dYaw) || p.photo || p.takePhoto ||
        p.gYawAct || p.gRollAct || !std::isfinite(p.dwellS) || p.dwellS != 0) return false;
  }
  return true;
}
inline double MotionHeadingError(double target, double actual) {
  return std::remainder(target-actual,360.0);
}
}
