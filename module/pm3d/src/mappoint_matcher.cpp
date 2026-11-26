#include <pm3d/common/rectangular_lsap.h>
#include <pm3d/core/matchers.hpp>

namespace pm3d {
    double MapPointMatcher::matching_radius_th_ = 10;

    void MapPointMatcher::LoadParametersFromConfig(cv::FileStorage config) {
        config["MapPointMatcher.MatchRadius"] >> matching_radius_th_;
    }

    double MapPointMatcher::ComputeCost(
        Camera::Ptr camera,
        Sophus::SE3d camera_pos,
        FeaturePoint::Ptr feature,
        MapPoint::Ptr map_point
    ) {
       if (!map_point->IsGood()) return 9999.;

       if (feature->GetState() != FeaturePoint::FEATURE_POINT_NOT_MATCHED) return 9999.;

       // 根据相机位姿，将地图点投影到当前图像
       Eigen::Vector3d p3d = map_point->GetP3DSLAM();

       Eigen::Vector3d p3d_camera = camera->WorldToCamera(camera_pos, p3d);

       if (p3d_camera.z() <= 1e-3) return 9999.;

       Eigen::Vector2d p2d_projected = camera->CameraToPixel(p3d_camera);

       // 计算与当前地图点之间的距离
       cv::Point2f point = feature->GetPoint();

       Eigen::Vector2d p2d((double) point.x, (double) point.y);

       return (p2d - p2d_projected).norm();

    }

    void MapPointMatcher::MatchFeaturePoints(
        Camera::Ptr camera,
        Frame::Ptr frame,
        Mapping::Ptr mapping
    ) {
        if (frame->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) == 0) return;

        size_t nr = frame->GetTotalNumFeatures();
        size_t nc = mapping->GetMapPoints().size();

        if (nr == 0 || nc == 0) return;

        const size_t nmatches = std::min(nr, nc);
        std::vector<double> cost(nr * nc);
        std::vector<int64_t> featureid(nmatches, -1);
        std::vector<int64_t> mappointid(nmatches, -1);

        size_t index = 0;
        for (int r = 0; r < nr; ++r) {
            for (int c = 0; c < nc; ++c) {
                FeaturePoint::Ptr feature = frame->GetFeaturePoints()[r];
                MapPoint::Ptr mappoint = mapping->GetMapPoints()[c];
                cost[index++] = ComputeCost(camera,
                                            frame->GetCameraPosSlam(),
                                            feature, mappoint);
            }
        }

        solve_rectangular_linear_sum_assignment(nr, nc, cost.data(), false, featureid.data(), mappointid.data());

        for (int n = 0; n < nmatches; ++n) {
            const int64_t r = featureid[n];
            const int64_t c = mappointid[n];
            if (r == -1 || c == -1) continue;
            if (cost[r * nc + c] <= matching_radius_th_) {
                FeaturePoint::Ptr feature = frame->GetFeaturePoints()[r];
                MapPoint::Ptr mappoint = mapping->GetMapPoints()[c];
                mappoint->AddObservation(feature);

                LOG(INFO) << "Map point matched with cost: " << cost[r * nc + c];
            }else {
                LOG(INFO) << "Map point cost: " << cost[r * nc + c] << " > " << matching_radius_th_;
            }
        }
    }
}
