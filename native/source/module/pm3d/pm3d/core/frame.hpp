#pragma once

#include <memory>
#include <vector>

#include <glog/logging.h>
#include <sophus/se3.hpp>
#include <opencv2/core.hpp>

#include <pm3d/core/feature.hpp>

namespace pm3d {

class Frame {
public:
    typedef std::shared_ptr<Frame> Ptr;

    /**
     * @brief 构建一个Frame对象
     * @param image: 与此帧构建对应的opencv图像
     * @param points: 此帧图像中检出的关键点
     * @param camera_pos_slam: 此帧图像在slam算法跟踪后返回的位置
     * @param camera_pos_global: 此帧图像的GPS位姿
     */
    Frame(cv::Mat image,
          const std::vector<cv::Point2f>& points,
          Sophus::SE3d camera_pos_slam,
          Sophus::SE3d camera_pos_global);

    inline size_t GetNumFeatures(const FeaturePoint::FeaturePointState state) const {
        return num_features_[(int) state];
    }

    inline size_t GetTotalNumFeatures() const {
        return total_num_features_;
    }

    inline cv::Mat GetImage() const {
        return image_;
    }
    
    // 将Frame中的opencv图像数据清除以节省空间
    inline void ClearRawImage() {
        image_ = cv::Mat();
    }

    inline const std::vector<FeaturePoint::Ptr>& GetFeaturePoints() const {
        return feature_points_;
    }

    inline Sophus::SE3d GetCameraPosSlam() const {return camera_pos_slam_;}

    inline Sophus::SE3d GetCameraPosGlobal() const {return camera_pos_global_;}

private:
    /**
     * @brief 在此图像帧中添加一个特征点
     * @param point: 待添加的特征点位置
     */
    void AddFeaturePoint(cv::Point2f point);

    inline Frame& ReduceFeatureWithState(FeaturePoint::FeaturePointState state) {
        CHECK(num_features_[(int) state] > 0);

        num_features_[(int) state] --;

        return *this;
    }

    inline Frame& IncreaseFeatureWithState(FeaturePoint::FeaturePointState state) {
        CHECK(num_features_[(int) state] < total_num_features_);

        num_features_[(int) state] ++;

        return *this;
    }

private:
    // 此图像帧相关联的opencv图像
    cv::Mat image_;

    // 此图像帧中检出的所有特征点
    std::vector<FeaturePoint::Ptr> feature_points_;

    // 此图像帧中处于所有不同状态的特征点的个数
    std::vector<size_t> num_features_;

    // 此图像帧中所有关键点的个数
    size_t total_num_features_;

    // 此图像在SLAM中恢复出来的相机位置
    Sophus::SE3d camera_pos_slam_;

    // 此图像在世界坐标系中读取到的坐标
    Sophus::SE3d camera_pos_global_;

    friend class FeaturePoint;
};

}
