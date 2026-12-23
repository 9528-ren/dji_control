#pragma once

#include <atomic>
#include <chrono>
#include <future>
#include <functional>
#include <mutex>
#include <string>
#include <thread>

namespace maicro {

// Observe the camera state only. The pilot operates the physical shutter.
class ManualPhotoReceipt {
public:
  ~ManualPhotoReceipt() { Stop(); }

  const char *Start(const std::string &request, std::function<int()> readCamera) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (request == request_) return Name(state_.load());
    if (worker_.valid() &&
        worker_.wait_for(std::chrono::milliseconds(0)) != std::future_status::ready) return nullptr;
    request_ = request;
    stop_ = false;
    state_ = State::Arming;
    try {
      worker_ = std::async(std::launch::async, [this, readCamera] {
        Observe(readCamera);
      });
    } catch (...) {
      state_ = State::Unavailable;
    }
    return Name(state_.load());
  }

  const char *Status(const std::string &request) const {
    std::lock_guard<std::mutex> lock(mutex_);
    return request == request_ ? Name(state_.load()) : "UNKNOWN";
  }

  void Stop() {
    std::lock_guard<std::mutex> lock(mutex_);
    stop_ = true;
    if (worker_.valid()) worker_.wait();
  }

private:
  enum class State { Arming, Ready, Capturing, Observed, Unavailable, Timeout, Stopped };

  static const char *Name(State state) {
    switch (state) {
      case State::Arming: return "ARMING";
      case State::Ready: return "READY";
      case State::Capturing: return "CAPTURING";
      case State::Observed: return "OBSERVED";
      case State::Unavailable: return "CAMERA_UNAVAILABLE";
      case State::Timeout: return "TIMEOUT";
      case State::Stopped: return "STOPPED";
    }
    return "UNKNOWN";
  }

  void Observe(const std::function<int()> &readCamera) {
    using Clock = std::chrono::steady_clock;
    const auto deadline = Clock::now() + std::chrono::seconds(25);
    bool ready = false;
    bool capturing = false;
    try {
      while (!stop_ && Clock::now() < deadline) {
        const int camera = readCamera();
        if (stop_) break;
        if (camera < 0) { state_ = State::Unavailable; return; }
        if (!ready && camera == 0) {
          ready = true;
          state_ = State::Ready;
        } else if (ready && camera > 0) {
          capturing = true;
          state_ = State::Capturing;
        } else if (capturing && camera == 0) {
          state_ = State::Observed;
          return;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(75));
      }
    } catch (...) {
      state_ = State::Unavailable;
      return;
    }
    state_ = stop_ ? State::Stopped : State::Timeout;
  }

  mutable std::mutex mutex_;
  std::string request_;
  std::atomic<bool> stop_{false};
  std::atomic<State> state_{State::Stopped};
  std::future<void> worker_;
};

}  // namespace maicro
