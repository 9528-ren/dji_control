#pragma once

#include <memory>

#include <sophus/se3.hpp>
#include <Eigen/Core>
#include <opencv2/core.hpp>

namespace pm3d {

class Camera {
public:
    typedef std::shared_ptr<Camera> Ptr;

    Camera(const double fx, const double fy, const double cx, const double cy) {
        fx_ = fx; fy_ = fy;
        cx_ = cx; cy_ = cy;
    }

    Eigen::Vector3d WorldToCamera(const Sophus::SE3d camera_pos, const Eigen::Vector3d pw) {
        return camera_pos.inverse() * pw;
    }

    Eigen::Vector3d CameraToWorld(const Sophus::SE3d camera_pos, const Eigen::Vector3d pc) {
        return camera_pos * pc;
    }

    Eigen::Vector2d CameraToPixel(const Eigen::Vector3d pc) {
        Eigen::Matrix3d intrinsic;
        intrinsic << fx_, 0, cx_,
                     0, fy_, cy_,
                     0, 0, 1;

        Eigen::Vector3d u = intrinsic * pc;

        // [bugfix] z≈0 时原实现除零产生 inf/nan, 污染代价矩阵与指派结果。
        const double z = std::abs(u.z()) < 1e-9 ? 1e-9 : u.z();
        return Eigen::Vector2d(u.x() / z, u.y() / z);
    }

    Eigen::Vector2d WorldToPixel(const Sophus::SE3d camera_pos, const Eigen::Vector3d pw) {
        return CameraToPixel(
            WorldToCamera(camera_pos, pw)
        );
    }

    Eigen::Vector3d PixelToNormPlane(Eigen::Vector2d pix) {
        return Eigen::Vector3d(
            (pix.x() - cx_) / fx_,
            (pix.y() - cy_) / fy_,
            1
        );
    }
private:
    double fx_;
    double fy_;
    double cx_;
    double cy_;
};

}
