#pragma once
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <mutex>
#include <string>
#include "vision/DetectionCatalog.h"
#include "vision/VisualTrackStore.h"

namespace maicro {
// Read-only image observations, separate IDs and selection from person follow.
// No camera motion, aircraft control, target geolocation or shutter actions.
class TargetObservation {
 public:
  struct Framing {
    const char *state = "STOPPED";
    uint32_t frame = 0;
    int ageMs = -1;
    int classId = -1;
  };

  bool Start(int klass, uint64_t epoch) {
    if (klass != -1 && !DetectionCatalog::Valid(klass)) return false;
    std::lock_guard<std::mutex> lock(mutex_);
    klass_ = klass; active_ = true; store_.Reset(epoch, klass); return true;
  }
  void Stop() { std::lock_guard<std::mutex> lock(mutex_); active_ = false; }
  bool Active() const { std::lock_guard<std::mutex> lock(mutex_); return active_; }
  void Update(const VisionFrameResult &frame, uint64_t now) {
    std::lock_guard<std::mutex> lock(mutex_);
    // An unknown source timestamp cannot be turned into a fresh observation.
    if (!active_ || !frame.captureMs || now < frame.captureMs || now-frame.captureMs > 500) return;
    store_.Update(frame, frame.captureMs);
  }
  // Judge the requested detection in the latest image. This is a composition
  // check for the pilot, with no position, distance, or arrival inference.
  Framing CheckFraming(uint64_t epoch, uint64_t id, uint64_t now, bool streamReady,
                       double pitchDegrees) const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!active_) return {"STOPPED"};
    if (!streamReady) return {"NOT_RUNNING"};
    const auto frame = store_.Snapshot();
    if (frame.epoch != epoch) return {"SESSION_CHANGED"};
    if (!frame.stamp) return {"WAIT_FRAME"};
    if (!Fresh(frame, now)) return {"STALE"};

    const int ageMs = static_cast<int>(now - frame.stamp);
    const auto target = std::find_if(frame.boxes.begin(), frame.boxes.end(),
        [id](const VisualBox &box) { return box.id == id; });
    if (target == frame.boxes.end()) return {"TARGET_MISSING", frame.frame, ageMs};

    const auto &box = *target;
    const char *state = "FRAMED";
    constexpr float edgeMargin = 0.02f;
    constexpr float centerTolerance = 0.10f;
    if (box.x - box.w / 2 < edgeMargin || box.x + box.w / 2 > 1 - edgeMargin ||
        box.y - box.h / 2 < edgeMargin || box.y + box.h / 2 > 1 - edgeMargin) {
      state = "FRAME_EDGE";
    } else if (std::abs(box.x - 0.5f) > centerTolerance ||
               std::abs(box.y - 0.5f) > centerTolerance) {
      state = "OFF_CENTER";
    } else if (!std::isfinite(pitchDegrees)) {
      state = "GIMBAL_UNAVAILABLE";
    } else if (pitchDegrees < -90 || pitchDegrees > -80) {
      state = "GIMBAL_NOT_DOWNWARD";
    }
    return {state, frame.frame, ageMs, box.klass};
  }

  std::string Status(uint64_t now, bool running, bool inference) const {
    std::lock_guard<std::mutex> lock(mutex_);
    const auto frame = store_.Snapshot();
    const bool fresh = Fresh(frame, now);
    const char *state = !active_ ? "STOPPED" : !running || !inference ? "NOT_RUNNING" :
                        !frame.stamp ? "WAIT_FRAME" : !fresh ? "STALE" :
                        frame.boxes.empty() ? "NO_TARGET" : "OBSERVED";
    const bool include = active_ && running && inference && fresh;
    std::string out = "OBS," + std::string(state) + "," + std::to_string(klass_) + "," +
        (klass_ == -1 ? "all" : DetectionCatalog::Name(klass_)) + "," +
        std::to_string(frame.epoch) + "," + std::to_string(frame.frame) + "," +
        (frame.stamp && now >= frame.stamp ? std::to_string(now-frame.stamp) : "-1") + "," +
        std::to_string(frame.width) + "," + std::to_string(frame.height) + "," +
        std::to_string(include ? frame.boxes.size() : 0);
    if (include) for (const auto &box : frame.boxes) {
      char row[160];
      std::snprintf(row, sizeof(row), ",%llu,%d,%.4f,%.5f,%.5f,%.5f,%.5f",
          static_cast<unsigned long long>(box.id), box.klass, box.confidence,
          box.x, box.y, box.w, box.h);
      out += row;
    }
    return out;
  }
 private:
  static bool Fresh(const VisualSnapshot &frame, uint64_t now) {
    return frame.stamp && now >= frame.stamp && now - frame.stamp <= 500;
  }

  mutable std::mutex mutex_;
  VisualTrackStore store_;
  int klass_ = -1;
  bool active_ = false;
};
} // namespace maicro
