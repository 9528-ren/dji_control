#pragma once

#include "detector.h"

namespace udta {

struct UavCandidate {
    Detection detection;
    bool checked = false;
    bool verified = false;
};

// Ports the frozen R3 public verifier. Both unchecked and rejected
// proposals remain drawable, and neither is a qualified observation.
class UavVerification {
public:
    explicit UavVerification(const char* model) : detector_(model, DetectorSource::UavR3Head) {}

    std::vector<UavCandidate> verify(const cv::Mat& bgr, cv::Rect content,
                                     const std::vector<Detection>& proposals);

private:
    Detector detector_;
};

}  // namespace udta
