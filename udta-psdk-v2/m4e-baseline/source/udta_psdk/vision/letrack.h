#pragma once

#include <memory>
#include <opencv2/core.hpp>
#include <onnxruntime_cxx_api.h>

namespace udta {

// The predictor proposes a box. The caller must confirm identity with the
// detector and association logic before publishing a flight observation.
class TrackPredictor {
public:
    virtual ~TrackPredictor() = default;
    virtual void initialize(const cv::Mat& rgb, cv::Rect2d box) = 0;
    virtual cv::Rect2d track(const cv::Mat& rgb) = 0;
};

class LeTrack final : public TrackPredictor {
public:
    LeTrack(const char* cold_model, const char* warm_model);
    void initialize(const cv::Mat& rgb, cv::Rect2d box) override;
    cv::Rect2d track(const cv::Mat& rgb) override;

private:
    Ort::Env environment_{ORT_LOGGING_LEVEL_WARNING, "udta-letrack"};
    Ort::Session cold_{nullptr};
    Ort::Session warm_{nullptr};
    cv::Rect2d box_;
    std::vector<float> template_;
    std::vector<float> memory_;
};

}  // namespace udta
