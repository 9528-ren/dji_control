#pragma once
#include <chrono>
#include <atomic>
#include <functional>
#include <mutex>
#include "FlightContext.h"
#include "TrackStore.h"
#include "TrackTrace.h"

namespace maicro {
struct TrackMissionConfig {
  double maxDistance = 500.0;
  double altitudeCrossCheck = 10.0;
  unsigned periodMs = 50;
  unsigned settleMs = 400;
  unsigned photoMinWaitMs = 1000;
  unsigned gimbalSettleMs = 3000;
  unsigned gimbalTimeoutMs = 8000;
  unsigned gimbalStableMs = 200;
  unsigned gimbalRetryMs = 200;
  unsigned aimMoveWaitMs = 600;
  bool autoConfirmLanding = false;
  bool simMode = false;       // 模拟器: 豁免云台等待/新鲜度闸
  bool linklossAbort = true;  // 失联保护: 控制链路全断5s自动中止刹停
};
struct TrackMissionStatus {
  std::string state = "IDLE", detail = "-", name;
  int index = 0, total = 0;
  bool motionSequence = false;
  int motionCompleted = 0;
  bool returnReady = false;
  bool targetValid=false, controlReleased=true;
  double targetLat=0,targetLon=0,targetRelativeHeight=0,distance=0,heightError=0;
  TrackFlightSettings settings;
};
// 与语音/按钮共享 FlightContext 的唯一 worker；本类不创建飞行线程。
class TrackMission {
 public:
  using Event = std::function<void(const TrackMissionStatus&)>;
  void Init(FlightContext *context, TrackMissionConfig config, Event event);
  bool Run(const S_Track &track, int startIndex, float speed=0.3f);
  bool Run(const S_Track &track, int startIndex, const TrackFlightSettings &settings);
  bool ReturnToStart(const TrackHomeReturn &request);
  bool Stop();
  bool ControlReleased();
  void Abort() { abort_.store(true); }
  void Arm() { abort_.store(false); }
  TrackMissionStatus Status();
  bool ReturnReady();
  TrackTracePage TracePage(const std::string &id,uint32_t offset,uint32_t count) { return trace_.Page(id,offset,count); }
  void PersistTrace(const std::string &directory) { trace_.Persist(directory); }
 private:
  const char *Sample(VehicleTelemetry &sample);
  const char *Move(const S_MaicroPosition &position, double altitude,
                   float speed, bool photograph=false, bool holdHeading=false, float heading=0);
  const char *PlayGimbal(const S_TrackPoint &wp);
  const char *YawAbsolute(float targetYawDeg);
  const char *YawTo(const S_MaicroPosition &position);
  const char *Photo(bool confirmedBeforeRetry = false);
  const char *LevelGimbal(const char *context, unsigned timeoutMs = 0);
  void LogGimbal(const char *stage);
  const char *HoldWait(unsigned durationMs);
  bool Finish(const char *failure, bool landed = false);
  bool Cancelled() const;
  void Publish(const char *state, const char *detail, int index = -1);
  FlightContext *ctx_ = nullptr;
  TrackMissionConfig conf_;
  Event event_;
  std::atomic<bool> abort_{false};
  std::mutex mutex_;
  TrackMissionStatus status_;
  TrackFlightSettings settings_;
  VehicleTelemetry origin_{};
  bool originValid_ = false;
  uint32_t loss_ = 0, externalLoss_ = 0, landings_ = 0;
  bool acquired_ = false, landing_ = false;
  bool rtkNative_=false,rtkSimulator_=false,appReported_=false;
  bool requireTrackFix_ = false;
  bool requireFleetHeight_ = false;
  TrackTrace trace_;
  mutable std::chrono::steady_clock::time_point linkDownSince_{};
  bool traceOwned_=false;
  std::string photoReceiptFingerprint_;
  int photoReceiptIndex_=0;
  uint32_t photoReceiptLandings_=0;
};
} // namespace maicro
