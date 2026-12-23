#pragma once

#include <opencv2/core.hpp>
#include <onnxruntime_cxx_api.h>

namespace udta {

struct Detection {
    cv::Rect2d box;
    float confidence;
    int class_id;
};

enum class DetectorSource { Coco, UavProposal, UavR3Head };

// Use the original exports. UAV results are unverified proposals. Class 0 in
// the UAV model is independent of class 0 (person) in the COCO model.
class Detector {
public:
    Detector(const char* model, DetectorSource source);
    std::vector<Detection> detect(const cv::Mat& bgr);
    bool uses_cpu() const { return uses_cpu_; }

private:
    const DetectorSource source_;
    const bool uses_cpu_;
    Ort::Env environment_{ORT_LOGGING_LEVEL_WARNING, "udta-detector"};
    Ort::Session session_{nullptr};
};

}  // namespace udta
