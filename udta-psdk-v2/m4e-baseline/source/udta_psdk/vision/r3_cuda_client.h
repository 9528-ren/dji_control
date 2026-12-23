#pragma once

#include "letrack.h"
#include "uav_verification.h"
#include <chrono>
#include <sys/types.h>

namespace udta {
class R3CudaClient final : public TrackPredictor {
public:
    static bool configured();
    explicit R3CudaClient(const std::string& tracking_models);
    ~R3CudaClient();
    R3CudaClient(const R3CudaClient&) = delete;
    R3CudaClient& operator=(const R3CudaClient&) = delete;

    enum class Mode : int32_t { Discovery, Selected, Recovery, TrackInitialize, TrackUpdate };
    std::vector<UavCandidate> search(const cv::Mat& image, cv::Rect content, Mode mode, uint64_t deadline_ms,
                                     cv::Rect2d tracked = {});
    void initialize(const cv::Mat& rgb, cv::Rect2d box) override;
    cv::Rect2d track(const cv::Mat& rgb) override;
private:
    using Clock = std::chrono::steady_clock;
    void transfer(void* data, size_t size, bool sending, Clock::time_point deadline);
    void close() noexcept;
    int channel_ = -1;
    pid_t worker_ = -1;
};
} // namespace udta
