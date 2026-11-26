#include <pm3d/core/frame.hpp>

namespace pm3d {
    Frame::Frame(cv::Mat image,
                 const std::vector<cv::Point2f>& points,
                 Sophus::SE3d camera_pos_slam,
                 Sophus::SE3d camera_pos_global) {
        image.copyTo(image_);

        feature_points_.clear();
        num_features_ = std::vector<size_t>((int) FeaturePoint::FEATURE_POINT_STATE_NUM, 0);
        total_num_features_ = 0;

        for (auto point : points) AddFeaturePoint(point);

        camera_pos_slam_ = camera_pos_slam;
        camera_pos_global_ = camera_pos_global;
    }

    void Frame::AddFeaturePoint(cv::Point2f point) {
        feature_points_.emplace_back(
            std::make_shared<FeaturePoint>(point, this)
        );

        total_num_features_ += 1;

        num_features_[(int) FeaturePoint::FEATURE_POINT_NOT_MATCHED] += 1;
    }
}
