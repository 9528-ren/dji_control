#pragma once

#include "detector.h"

namespace udta {

class UavSearch {
public:
    UavSearch(const char* primary, const char* secondary);

    // These return proposals. Independent verification or operator review
    // still applies before a proposal can become a confirmed observation.
    std::vector<Detection> scan(const cv::Mat& bgr, cv::Rect content);
    std::vector<Detection> scan_selected(const cv::Mat& bgr, cv::Rect content, cv::Rect2d tracked);

private:
    Detector primary_,secondary_;
};

}  // namespace udta
