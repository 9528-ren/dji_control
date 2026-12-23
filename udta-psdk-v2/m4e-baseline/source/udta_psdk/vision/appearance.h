#pragma once
#include <opencv2/features2d.hpp>

namespace udta {

enum class AppearanceKind { Person, Vehicle, Uav };

struct Texture {
    std::vector<cv::KeyPoint> points;
    cv::Mat descriptors;
};

struct TextureMatch {
    int unique_matches = 0;
    int inliers = 0;
    bool accepted = false;
};

cv::Mat appearance_histogram(const cv::Mat& bgr, cv::Rect2d box, AppearanceKind kind);
cv::Mat vehicle_chroma(const cv::Mat& bgr, cv::Rect2d box);
Texture target_texture(const cv::Mat& bgr, cv::Rect2d box, AppearanceKind kind, cv::ORB& detector);
TextureMatch compare_texture(const Texture& reference, const Texture& candidate);

}  // namespace udta
