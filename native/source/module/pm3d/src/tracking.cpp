#include <stdlib.h>
#include <glog/logging.h>

#include <Eigen/Core>
#include <Eigen/SVD>
#include <opencv2/core/persistence.hpp>

#include <pm3d/core/tracking.hpp>
#include <pm3d/common/types.h>
#include <pm3d/core/matchers.hpp>

namespace pm3d {

const char* Tracking::StateNames[5] = {
    "TRACKING_NO_FRAME_YET",
    "TRACKING_FIRST_FRAME",
    "TRACKING_INITIALIZING",
    "TRACKING_NORMAL",
    "TRACKING_LOST"
};

Tracking::Tracking(const std::string& config) {
    // [diag] 每次新建 Tracking = 重新开启一轮建图, 先把各模块诊断计数归零,
    // 否则 [tri]/[nbr]/[mp]/[geo]/[cull] 的累计数会串上一轮, 无法判断本轮情况。
    ResetAllDiagnostics();

    cv::FileStorage config_data(config, cv::FileStorage::READ);
    // [bugfix] 原实现不检查文件是否打开: 配置路径错时所有 >> 静默失败,
    // 变量保持未初始化, 随后 CHECK 崩溃或带着垃圾参数运行。
    if (!config_data.isOpened()) {
        LOG(ERROR) << "pm3d: cannot open config: " << config;
        valid_ = false;
        return;
    }

    NeighbourFrameMatcher::LoadParametersFromConfig(config_data);
    MapPointMatcher::LoadParametersFromConfig(config_data);
    GeometricMatcher::LoadParametersFromConfig(config_data);

    // 构建地图
    map_global_ = std::make_shared<Mapping>();
    map_local_ = std::make_shared<Mapping>();

    // 构建相机。[bugfix] 全部给默认值并校验, 缺项不再崩溃。
    int imgW = 1440, imgH = 1080, resizedW = 800, resizedH = 600;
    config_data["Camera.width"] >> imgW;
    config_data["Camera.height"] >> imgH;
    config_data["Camera.newWidth"] >> resizedW;
    config_data["Camera.newHeight"] >> resizedH;
    if (imgW <= 0 || imgH <= 0 || resizedW <= 0 || resizedH <= 0) {
        LOG(ERROR) << "pm3d: invalid camera resolution in config";
        valid_ = false;
        return;
    }
    resized_resolution_ = cv::Size(resizedW, resizedH);

    scalex_ = (double) resizedW / imgW;
    scaley_ = (double) resizedH / imgH;

    double fx = 0, fy = 0, cx = 0, cy = 0;
    config_data["Camera1.fx"] >> fx;
    config_data["Camera1.fy"] >> fy;
    config_data["Camera1.cx"] >> cx;
    config_data["Camera1.cy"] >> cy;
    if (fx <= 0 || fy <= 0) {
        LOG(ERROR) << "pm3d: invalid camera intrinsics in config";
        valid_ = false;
        return;
    }

    camera_ = std::make_shared<Camera>(
        fx * scalex_, fy * scaley_,
        cx * scalex_, cy * scaley_
    );

    // Read the other configurations
    num_neighbour_frames_ = 5;
    realign_frame_interval_ = 10;
    config_data["P3D.NeighbourNumFrames"] >> num_neighbour_frames_;
    config_data["P3D.RealignFrameInterval"] >> realign_frame_interval_;
    if (num_neighbour_frames_ <= 0) num_neighbour_frames_ = 5;
    if (realign_frame_interval_ <= 0) realign_frame_interval_ = 10;
    // [bugfix] 帧缓存上限, 原实现 frames_ 无界增长且每帧持有图像拷贝,
    // 长时间建图必然内存耗尽。
    max_frames_ = 300;
    config_data["P3D.MaxFrames"] >> max_frames_;
    if (max_frames_ < 20) max_frames_ = 20;

    // [bugfix] UTM zone 缓冲区原未初始化, 首帧前若被读取是垃圾值。
    memset(zone_, 0, sizeof(zone_));

    valid_ = true;
    LOG(INFO) << "\n\t"
              << "num_neighbour_frames = " << num_neighbour_frames_ << "\n\t"
              << "realign_frame_interval = " << realign_frame_interval_;
}

void Tracking::AddNewFrame(cv::Mat image,
                           const std::vector<cv::Point2f>& points,
                           const GPSData& gps,
                           const GimbalData& gimbal,
                           const double timestamp) {
    // [bugfix] 构造失败(配置错)时直接拒收, 避免带垃圾参数运行。
    if (!valid_) return;
    // [bugfix] 无效 GPS(室内/未定位时常见 0,0)不入图, 否则 UTM 参考系被污染。
    if (std::abs(gps.lat) < 1e-9 && std::abs(gps.lon) < 1e-9) return;
    if (image.empty() || points.empty()) return;

    cv::Mat resized_image;
    cv::resize(image, resized_image, resized_resolution_);
    // 光流需要灰度图; 统一转灰度, 避免 RGB/BGR 混用降低匹配质量。
    if (resized_image.channels() != 1) {
        cv::cvtColor(resized_image, resized_image, cv::COLOR_BGR2GRAY);
    }

    // Sophus::SE3f Tcw = slam_->TrackMonocular(image, timestamp);;
    // Sophus::SE3f Tcw;
    bool lost = false; // slam_->GetTrackingState() != ORB_SLAM3::Tracking::OK;

    // Sophus::SE3d camera_pos_slam = Sophus::SE3d::exp(
    //     Tcw.inverse().log().cast<double>()
    // );


    Sophus::SE3d camera_pos_gps = GPSGimbalToWorld(
        gps, gimbal, zone_
    );

    Sophus::SE3d camera_pos_slam = camera_pos_gps;

    if (is_first_) {
        reference_ = camera_pos_gps.translation();
        is_first_ = false;
    }

    camera_pos_gps.translation() -= reference_;
    camera_pos_slam.translation() -= reference_;

    std::vector<cv::Point2f> resized_points;
    for (auto& pt : points) {
        resized_points.emplace_back(
            (float) (scalex_ * pt.x),
            (float) (scaley_ * pt.y)
        );
    }

    Frame::Ptr frame = std::make_shared<Frame>(
        resized_image, resized_points, camera_pos_slam, camera_pos_gps 
    ); 

    if (visualizer_) visualizer_->DrawFrame(frame);

    // 如果当前SLAM跟踪丢失，那么此帧对点定位没有任何助益，直接丢弃
    if (lost) {
        state_ = TRACKING_LOST;
        return HandleFunctionOn_LOST(); 
    }

    frames_.push_back(frame);

    // [bugfix] 帧缓存上限: 超限先把最老帧的局部地图合并进全局地图,
    // 再弹出并释放其图像拷贝, 防止长时间建图内存无界增长。
    while (frames_.size() > (size_t) max_frames_) {
        // 老帧离开近邻窗口前, 把已三角化的局部地图点归档进全局地图,
        // 保证 GetAllMapPoints 不丢历史成果。
        for (auto mp : map_local_->GetMapPoints()) {
            if (mp->IsGood()) map_global_->AddMapPoint(mp);
        }
        map_local_->Clear();
        frames_.front()->ClearRawImage();
        frames_.erase(frames_.begin());
    }

    if (frameid_ % realign_frame_interval_ == 0) need_realign_ = true;

    switch (state_) {
        case TRACKING_NO_FRAME_YET: HandleFunctionOn_NO_FRAME_YET(); break;
        case TRACKING_FIRST_FRAME: HandleFunctionOn_FIRST_FRAME(); break;
        case TRACKING_INITIALIZING: HandleFunctionOn_INITIALIZING(); break;
        case TRACKING_NORMAL: HandleFunctionOn_NORMAL(); break;
        default: CHECK(false); // The code should never go into this branch
    }

    frameid_ += 1;

    if (visualizer_) {
        visualizer_->DrawGlobalMap(map_global_);
        visualizer_->DrawLocalMap(map_local_);
    }
}

void Tracking::HandleFunctionOn_NO_FRAME_YET() {
    CHECK(frames_.size() == 1);
    state_ = TRACKING_FIRST_FRAME;
}

void Tracking::HandleFunctionOn_FIRST_FRAME() {
    // 尝试在当前帧和上一帧之间进行特征点匹配
    CHECK(frames_.size() == 2);
    Frame::Ptr frame1 = frames_[0];
    Frame::Ptr frame2 = frames_[1];

    MatchFeaturePointsBetweenNeighbourFrames(frame2, frame1);

    state_ = TRACKING_INITIALIZING;
}

void Tracking::HandleFunctionOn_INITIALIZING() {
    return HandleFunctionOn_NORMAL();
}

void Tracking::HandleFunctionOn_NORMAL() {
    CHECK(frames_.size() > 2);

    Frame::Ptr frame = frames_.back();

    // 如果当前处于TRACKING_NORMAL状态，说明地图中已经有被三角化之后的地图点，尝试进行
    // 地图点匹配
    if ( frame->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) > 0
      && state_ == TRACKING_NORMAL) {
        MatchFeaturePointsToMapPoints();
    }

    // 首先尝试近邻帧匹配
    for (size_t n = 0; n < num_neighbour_frames_; ++n) {
        if (frame->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) == 0) break;
        if (n < frames_.size() - 1) {
            Frame::Ptr frame1 = frames_[frames_.size() - 2 - n];
            MatchFeaturePointsBetweenNeighbourFrames(frame, frame1); 
        }
    }


    // 如果图像中依然有未被匹配的地图点，则尝试利用几何校验进行地图点匹配
    if (frame->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED) > 0) {
        MatchFeaturePointsWithGeometryVerification();
    }

    // 遍历新匹配到的地图点尝试进行三角化
    if (need_realign_) AlignSLAMGPSCoordinate();
    // [diag] 分类计数: 未匹配 / 有匹配但视差不足 / 三角化后有效 / 三角化后被判坏。
    // 这四个数能直接指出"点云出不来"卡在哪一步。
    size_t nFeat = frame->GetTotalNumFeatures();
    size_t nUnmatched = frame->GetNumFeatures(FeaturePoint::FEATURE_POINT_NOT_MATCHED);
    size_t nNoParallax = 0, nTriOk = 0, nTriBad = 0;
    for (auto feature : frame->GetFeaturePoints()) {
        MapPoint* map_point = feature->GetMapPoint();
        if (!map_point) continue;
        if (!map_point->IsReadyForTriangulation(camera_)) { nNoParallax++; continue; }
        map_point->Triangulate(camera_, slam2world_);
        if (map_point->IsGood()) { nTriOk++; state_ = TRACKING_NORMAL; }
        else nTriBad++;
    }
    if (frameid_ <= 10 || frameid_ % 10 == 0) {
        LOG(INFO) << "[tri] frame " << frameid_
                  << " feat=" << nFeat << " matched=" << (nFeat - nUnmatched)
                  << " noParallax=" << nNoParallax
                  << " triOk=" << nTriOk << " triBad=" << nTriBad
                  << " mapLocal=" << map_local_->GetMapPoints().size()
                  << " mapGlobal=" << map_global_->GetMapPoints().size()
                  << " frames=" << frames_.size();
    }
}

void Tracking::HandleFunctionOn_LOST() {
    // 当前SLAM跟踪已经丢失了
    // if (frames_.size() <= 0) return;
    // 首先将当前地图点进行三角化
    if (frames_.size() > 0) {
        AlignSLAMGPSCoordinate();
        for (auto map_point : map_local_->GetMapPoints()) {
            if (map_point->IsReadyForTriangulation(camera_)) map_point->Triangulate(camera_, slam2world_);
        }

        // 将当前地图点合并到全局地图点
        map_global_->MergeWith(*map_local_);
    }

    // 重启算法
    frames_.clear();
    map_local_->Clear();
    need_realign_ = true;
    frameid_ = 0;
    state_ = TRACKING_NO_FRAME_YET;
}

void Tracking::AlignSLAMGPSCoordinate() {
    LOG(INFO) << "Aligning SLAM coordinate to GPS.";
    CHECK(frames_.size() > 0);

    // slam2world_ = Eigen::Affine3d::Identity();
    slam2world_.linear() = Eigen::Matrix3d::Identity();
    slam2world_.translation() = Eigen::Vector3d::Zero();
    need_realign_ = false;
    // const double scale = 1. / frames_.size();

    // // 首先计算SLAM坐标与世界坐标之间的旋转关系
    // Eigen::Matrix3d RslamRgpsT = Eigen::Matrix3d::Zero();

    // for (auto frame : frames_) {
    //     Eigen::Matrix3d Rslam = frame->GetCameraPosSlam().so3().matrix();
    //     Eigen::Matrix3d Rglobal = frame->GetCameraPosGlobal().so3().matrix();
    //     RslamRgpsT += Rslam * Rglobal.transpose();
    // }

    // Eigen::JacobiSVD<Eigen::Matrix3d, Eigen::ComputeFullU | Eigen::ComputeFullV> svd(RslamRgpsT, Eigen::ComputeFullU | Eigen::ComputeFullV);
    // Eigen::Matrix3d RslamTogps = svd.matrixV() * svd.matrixU().transpose();

    // // 然后计算SLAM坐标系与世界坐标系之间的缩放和平移关系
    // Eigen::Vector3d tslam_mean = Eigen::Vector3d::Zero();
    // Eigen::Vector3d tgps_mean = Eigen::Vector3d::Zero();
    // for (auto frame : frames_) {
    //     tslam_mean += RslamTogps * frame->GetCameraPosSlam().translation();
    //     tgps_mean += frame->GetCameraPosGlobal().translation();
    // }
    // tslam_mean *= scale;
    // tgps_mean *= scale;

    // // 计算缩放关系
    // double d1 = 0, d2 = 0;
    // for (auto frame : frames_) {
    //     d1 += (RslamTogps * frame->GetCameraPosSlam().translation() - tslam_mean).dot(
    //         frame->GetCameraPosGlobal().translation() - tgps_mean
    //     );

    //     d2 += (RslamTogps * frame->GetCameraPosSlam().translation() - tslam_mean).squaredNorm();
    // }
    // 
    // const double s = d1 / d2;

    // Eigen::Vector3d translation = tgps_mean - s * tslam_mean;

    // slam2world_ = Eigen::Affine3d::Identity();
    // slam2world_.linear() = s * RslamTogps;
    // slam2world_.translation() = translation;
    // need_realign_ = false;

    // for (auto map_point : map_local_->GetMapPoints()) {
    //     if (map_point->IsGood()) {
    //         map_point->Triangulate(camera_, slam2world_);
    //     }
    // }

    // for (auto map_point : map_global_->GetMapPoints()) {
    //     if (map_point->IsGood()) {
    //         map_point->Triangulate(camera_, slam2world_);
    //     }
    // }
}

void Tracking::MatchFeaturePointsBetweenNeighbourFrames(
    Frame::Ptr dst,
    Frame::Ptr src
) {
    NeighbourFrameMatcher::MatchFeaturePoints(
        camera_,
        dst, src,
        map_local_
    );
}

void Tracking::MatchFeaturePointsToMapPoints() {
    CHECK(frames_.size() > 0);

    Frame::Ptr frame = frames_.back();

    MapPointMatcher::MatchFeaturePoints(camera_, frame, map_local_);
}

void Tracking::MatchFeaturePointsWithGeometryVerification() {
    GeometricMatcher::MatchFeaturePoints(
        camera_, frames_, map_local_
    );
}

void Tracking::GetAllMapPoints(std::vector<GPSData>& data) {
    data.clear();
    for (MapPoint::Ptr map_point : map_local_->GetMapPoints()) {
        if (map_point->IsGood()) {
            data.emplace_back(WorldToGPS(reference_ + map_point->GetP3D(), zone_));
        }
    }

    for (MapPoint::Ptr map_point : map_global_->GetMapPoints()) {
        if (map_point->IsGood()) {
            data.emplace_back(WorldToGPS(reference_ + map_point->GetP3D(), zone_));
        }
    }
}

void Tracking::GetAllMapPointsSLAM(std::vector<Eigen::Vector3d>& data) {
    data.clear();
    // SLAM 局部米制坐标(相对首帧参考系), 供 PCD 点云导出。
    // [bugfix] 导出前再校验有限性与量级: good_flag_ 可能在多次三角化中被覆盖,
    // 这里做最后一道闸, 保证 pcd 里不出现 nan/inf 或天文数字坐标。
    size_t skipped = 0;
    auto push = [&](const MapPoint::Ptr& mp) {
        if (!mp->IsGood()) return;
        const Eigen::Vector3d p = mp->GetP3D();
        if (!p.allFinite() || p.cwiseAbs().maxCoeff() > 10000.0) { skipped++; return; }
        data.push_back(p);
    };
    for (const auto& mp : map_local_->GetMapPoints()) push(mp);
    for (const auto& mp : map_global_->GetMapPoints()) push(mp);
    if (skipped > 0) LOG(INFO) << "[save] skipped " << skipped << " invalid points";
}

void Tracking::GetMapPointsCurrentFrame(std::vector<std::pair<bool, GPSData>>& data) {
    if (frames_.size() <= 0) return;
    data.clear();
    Frame::Ptr frame = frames_.back();

    for (FeaturePoint::Ptr feature : frame->GetFeaturePoints()) {
        MapPoint* map_point = feature->GetMapPoint();
        bool status;
        // [bugfix] 原实现 gps 未初始化: 无效点带垃圾经纬度返回,
        // 调用方一旦误用 first 标志就是随机坐标。
        GPSData gps{0, 0, 0};
        if (map_point && map_point->IsGood()) {
            status = true;
            Eigen::Vector3d pworld = map_point->GetP3D() + reference_;
            gps = WorldToGPS(pworld, zone_);
        }else {
            status = false;
        }
        data.emplace_back(std::make_pair(status, gps));
    }

}

void Tracking::Clear() {
    state_ = TRACKING_NO_FRAME_YET;
    frames_.clear();
    map_global_->Clear();
    map_local_->Clear();
    // [bugfix] 原实现不重置参考系/首帧标志/帧号/对齐变换:
    // 关闭再开启建图后, 新帧仍减旧 reference_, 且 need_realign_ 残留,
    // 导致整张新地图坐标错乱。这里完整复位。
    is_first_ = true;
    reference_ = Eigen::Vector3d::Zero();
    frameid_ = 0;
    need_realign_ = true;
    slam2world_ = Eigen::Affine3d::Identity();
    memset(zone_, 0, sizeof(zone_));
}

}
