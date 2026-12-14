#include <opencv2/video/tracking.hpp>

#include <pm3d/core/camera.hpp>
#include <pm3d/core/matchers.hpp>
#include <pm3d/core/mapping.hpp>
#include <pm3d/common/rectangular_lsap.h>

namespace pm3d {
    // [diag] 文件级计数, 每轮建图开始时由 ResetMatcherDiagnostics() 归零。
    static size_t s_calls = 0;
    void ResetNeighbourDiagnostics() { s_calls = 0; }

    double NeighbourFrameMatcher::matching_radius_th_ = 30;
    double NeighbourFrameMatcher::flow_distance_th_ = 10;
    int NeighbourFrameMatcher::max_level_ = 4;
    int NeighbourFrameMatcher::window_size_ = 15;

    void NeighbourFrameMatcher::LoadParametersFromConfig(cv::FileStorage config) {
        config["NeighbourMatcher.MatchRadius"] >> matching_radius_th_;
        config["NeighbourMatcher.FlowDistanceTh"] >> flow_distance_th_;
        config["NeighbourMatcher.LK.MaxLevel"] >> max_level_;
        config["NeighbourMatcher.LK.WindowSize"] >> window_size_;
    }

    double NeighbourFrameMatcher::ComputeCost(
        Camera::Ptr camera,
        Frame::Ptr frame1,
        Frame::Ptr frame2,
        size_t index1,
        size_t index2
    ) {
        FeaturePoint::Ptr feature1 = frame1->GetFeaturePoints()[index1];
        if (feature1->GetState() != FeaturePoint::FEATURE_POINT_NOT_MATCHED) {
            // 当前关键点已经被匹配过了，无需再考虑它的匹配
            return 9999.;
        }

        FeaturePoint::Ptr feature2 = frame2->GetFeaturePoints()[index2];

        cv::Point2f cvpoint1 = feature1->GetPoint();
        cv::Point2f cvpoint2 = feature2->GetPoint();

        Eigen::Vector2d point1((double) cvpoint1.x, (double) cvpoint1.y);
        Eigen::Vector2d point2((double) cvpoint2.x, (double) cvpoint2.y);

        // 旋转补偿
        Sophus::SO3d Rc2c1 = frame2->GetCameraPosSlam().so3().inverse() * frame1->GetCameraPosSlam().so3();

        Eigen::Vector2d point2_projected = camera->CameraToPixel(
            Rc2c1 * camera->PixelToNormPlane(point1)
        ); 

        double radius = (point2 - point2_projected).norm();

        if (radius > matching_radius_th_) return 9999.;

        // 最后一步确认，计算两个点之间的光流
        cv::Mat image1 = frame1->GetImage();
        cv::Mat image2 = frame2->GetImage();
        cv::Mat prevPts(1, 2, CV_32F);
        prevPts.at<float>(0, 0) = cvpoint1.x;
        prevPts.at<float>(0, 1) = cvpoint1.y;
        cv::Mat nextPts(1, 2, CV_32F);
        nextPts.at<float>(0, 0) = cvpoint2.x;
        nextPts.at<float>(0, 1) = cvpoint2.y;

        std::vector<uint8_t> status;
        std::vector<float> error;

        cv::calcOpticalFlowPyrLK(
            image1, image2, prevPts, nextPts,
            status, error,
            cv::Size(window_size_, window_size_), max_level_,
            cv::TermCriteria(cv::TermCriteria::COUNT+cv::TermCriteria::EPS, 30, 0.01),
            cv::OPTFLOW_USE_INITIAL_FLOW
        );

        // 如果光流计算失败则匹配失败
        if (!status[0]) return 9999.;

        // 光溜计算成功了，要再次检查一下光流有没有出现距离较大的移动
        // 如果出现了，则不接受此匹配结果
        if (std::abs(nextPts.at<float>(0, 0) - cvpoint2.x) > flow_distance_th_) return 9999.;
        if (std::abs(nextPts.at<float>(0, 1) - cvpoint2.y) > flow_distance_th_) return 9999.;

        // 下面返回一个距离
        return std::abs(nextPts.at<float>(0, 0) - cvpoint2.x) + std::abs(nextPts.at<float>(0, 1) - cvpoint2.y);

    }

    void NeighbourFrameMatcher::MatchFeaturePoints(Camera::Ptr camera, 
                                                   Frame::Ptr dst, 
                                                   Frame::Ptr src,
                                                   Mapping::Ptr mapping) {
        // 目标帧中所有点都已经被匹配过，无需再次匹配
        if (dst->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) == 0) return;

        const size_t nr = dst->GetTotalNumFeatures();
        const size_t nc = src->GetTotalNumFeatures();
        const size_t nmatches = std::min(nr, nc);

        // 没有可匹配的关键点
        if (nc == 0 || nr == 0) return;

        // [bugfix/性能] 原实现对 nr*nc 每一对候选点各跑一次单点光流,
        // 每帧数千次 LK, 嵌入式上必然卡死。改为: 每帧对**一次批量光流**
        // (dst 全部点 -> src), 代价矩阵只用旋转补偿投影距离 + 批量光流一致性。
        cv::Mat image1 = dst->GetImage();
        cv::Mat image2 = src->GetImage();
        std::vector<cv::Point2f> prevPts, nextPts;
        prevPts.reserve(nr);
        for (auto& f : dst->GetFeaturePoints()) prevPts.push_back(f->GetPoint());
        nextPts = prevPts;
        std::vector<uint8_t> status;
        std::vector<float> err;
        bool flow_ok = !image1.empty() && !image2.empty() &&
                       image1.size() == image2.size();
        if (flow_ok) {
            cv::calcOpticalFlowPyrLK(
                image1, image2, prevPts, nextPts, status, err,
                cv::Size(window_size_, window_size_), max_level_,
                cv::TermCriteria(cv::TermCriteria::COUNT + cv::TermCriteria::EPS, 30, 0.01),
                cv::OPTFLOW_USE_INITIAL_FLOW);
        }

        Sophus::SO3d Rc2c1 =
            src->GetCameraPosSlam().so3().inverse() * dst->GetCameraPosSlam().so3();

        std::vector<double> cost(nr * nc, 9999.);
        std::vector<int64_t> index1(nmatches, -1);
        std::vector<int64_t> index2(nmatches, -1);

        for (size_t r = 0; r < nr; ++r) {
            FeaturePoint::Ptr f1 = dst->GetFeaturePoints()[r];
            if (f1->GetState() != FeaturePoint::FEATURE_POINT_NOT_MATCHED) continue;
            cv::Point2f p1 = f1->GetPoint();
            Eigen::Vector2d proj = camera->CameraToPixel(
                Rc2c1 * camera->PixelToNormPlane(Eigen::Vector2d(p1.x, p1.y)));
            for (size_t c = 0; c < nc; ++c) {
                cv::Point2f p2 = src->GetFeaturePoints()[c]->GetPoint();
                double radius = std::hypot(p2.x - proj.x(), p2.y - proj.y());
                if (radius > matching_radius_th_) continue;
                double extra = 0.;
                if (flow_ok && status[r]) {
                    double dx = std::abs(nextPts[r].x - p2.x);
                    double dy = std::abs(nextPts[r].y - p2.y);
                    if (dx > flow_distance_th_ || dy > flow_distance_th_) continue;
                    extra = dx + dy;
                }
                cost[r * nc + c] = radius + extra;
            }
        }

        solve_rectangular_linear_sum_assignment(nr, nc, cost.data(), false, index1.data(), index2.data());

        // [diag] 匹配汇总: 候选对里有多少落在半径内、最终接受多少、光流是否可用。
        size_t nCandidate = 0, nAccepted = 0;
        for (size_t k = 0; k < cost.size(); ++k) if (cost[k] < 9998.) nCandidate++;

        for (size_t n = 0; n < nmatches; ++n) {
            const int64_t ridx = index1[n];
            const int64_t cidx = index2[n];
            if (ridx == -1 || cidx == -1) continue; // 没有匹配上
            if (cost[ridx * nc + cidx] <= matching_radius_th_ + flow_distance_th_ * 2) {
                nAccepted++;
                FeaturePoint::Ptr feature1 = dst->GetFeaturePoints()[ridx];
                FeaturePoint::Ptr feature2 = src->GetFeaturePoints()[cidx];

                // 看一下feature2是否已经有地图点匹配
                MapPoint* map_point = feature2->GetMapPoint();
                if (map_point) {
                    map_point->AddObservation(feature1);
                }
                else {
                    MapPoint::Ptr map_point = std::make_shared<MapPoint>();
                    map_point->AddObservation(feature1);
                    map_point->AddObservation(feature2);
                    mapping->AddMapPoint(map_point);
                }
            }
        }

        // [diag] 每 20 次匹配打一条汇总(逐点日志已移除, 避免刷屏)。
        s_calls++;
        if (s_calls <= 5 || s_calls % 20 == 0) {
            LOG(INFO) << "[nbr] call=" << s_calls << " dst=" << nr << " src=" << nc
                      << " flow=" << (flow_ok ? "ok" : "NA")
                      << " candidates=" << nCandidate << " accepted=" << nAccepted
                      << " radiusTh=" << matching_radius_th_;
        }
    }
}
