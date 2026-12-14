
#define MINIMUM_TRIANGULATION_DEG 3 // 三角化时至少保证有1度的视差
#define MAXIMUM_REPROJECTION_ERROR 20 // 三角化最大容许的像素误差

#include <glog/logging.h>
#include <Eigen/Core>
#include <Eigen/Dense>

#include <pm3d/core/mapping.hpp>
#include <pm3d/core/frame.hpp>


namespace pm3d {

// [diag] 诊断计数器放文件级而非函数内 static: 每次重新开启建图需归零,
// 否则第二轮的 noParallax/剔除统计会接着上一轮累加, 看不出本轮真实情况。
static size_t s_noParallax = 0;
static double s_lastCos = 1.0;
static size_t s_pts = 0, s_removed = 0;
static double s_errSum = 0, s_errMax = 0;
static size_t s_errCnt = 0;

void ResetMappingDiagnostics() {
    s_noParallax = 0; s_lastCos = 1.0;
    s_pts = 0; s_removed = 0;
    s_errSum = 0; s_errMax = 0; s_errCnt = 0;
}

void MapPoint::AddObservation(FeaturePoint::Ptr obs) {
    // 如果此关键点目前还作为其他地图的观测点，则需要进行相应的删除
    if (obs->GetMapPoint() != nullptr) {
        obs->GetMapPoint()->RemoveObservation(obs);
    }

    // 有一个关键点观测进来的时候，此关键点一定是和另外一个
    // 关键点匹配上了，此时加进来的这个关键点的状态要进行记录
    obs->SetState(FeaturePoint::FEATURE_POINT_MATCHED);

    // 将此观测点的地图点设置到当前地图点
    obs->SetMapPoint(this);

    // 将观测点插入当前地图点的观测集中
    observations_.push_back(obs);
}

void MapPoint::RemoveObservation(FeaturePoint::Ptr obs) {
    // 如果此观测点对应的地图点不是当前地图，直接跳过
    // 【这种情况事实上不应该发生】
    if (obs->GetMapPoint() != this) {
        
        LOG(WARNING) << "THE CODE SHOULD NEVER GO INTO THIS BRANCH, PLEASE CHECK YOUR CODE!";
        LOG(WARNING) << "The map point of the observation is: " << obs->GetMapPoint()
                     << " and the current map point is: " << this;
        return;
    }
    
    // 如果此观测点对应的地图点是当前地图，但是在当前地图的所有观测点中找不到该观测点
    // 【这种情况也不应该发生】
    auto it = std::find(observations_.begin(), observations_.end(), obs);

    if (it == observations_.end()) {
        LOG(WARNING) << "THE CODE SHOULD NEVER GO INTO THIS BRANCH, PLEASE CHECK YOUR CODE!";
        return;
    }

    RemoveObservation(it);
}

void MapPoint::RemoveObservation(const size_t index) {
    if (index >= observations_.size()) {
        LOG(WARNING) << "Index out of range! [" << index << "] vs [ " << observations_.size() << "].";
        return;
    }

    RemoveObservation(observations_.begin() + index);
}

void MapPoint::RemoveObservation(std::vector<FeaturePoint::Ptr>::iterator it) {
    FeaturePoint::Ptr obs = *it;

    // 将观测点与地图点之间的关系断开
    obs->SetMapPoint(nullptr);
    obs->SetState(FeaturePoint::FEATURE_POINT_NOT_MATCHED);
    observations_.erase(it);

    if (observations_.size() < 2) good_flag_ = false;
}

bool MapPoint::IsReadyForTriangulation(Camera::Ptr camera) const {
    if (observations_.size() < 2) return false;

    FeaturePoint::Ptr feature1 = observations_.front();
    FeaturePoint::Ptr feature2 = observations_.back();

    cv::Point2f cvpoint1 = feature1->GetPoint();
    cv::Point2f cvpoint2 = feature2->GetPoint();

    Eigen::Vector2d point1((double) cvpoint1.x, (double) cvpoint1.y);
    Eigen::Vector2d point2((double) cvpoint2.x, (double) cvpoint2.y);

    Eigen::Vector3d camera_ray1 = camera->PixelToNormPlane(point1);
    Eigen::Vector3d camera_ray2 = camera->PixelToNormPlane(point2);

    // 计算相机1到相机2之间的旋转矩阵
    Sophus::SE3d camera_pos1 = feature1->GetFrame()->GetCameraPosSlam();
    Sophus::SE3d camera_pos2 = feature2->GetFrame()->GetCameraPosSlam();

    // [bugfix] 基线校验: 两光心几乎重合时三角化是病态问题, LDLT 会解出
    // 无穷远的点。实测日志 [cull] maxErr=3.29e6 px(画面才1440x1080),
    // 就是这类发散解污染地图。这里直接拒绝, 从源头避免。
    const double baseline =
        (camera_pos1.translation() - camera_pos2.translation()).norm();
    if (baseline < 0.05) return false;  // 5cm 以下不做三角化

    Sophus::SO3d Rc2c1 = camera_pos2.so3().inverse() * camera_pos1.so3();

    camera_ray1 = Rc2c1 * camera_ray1;

    camera_ray1.normalize();
    camera_ray2.normalize();

    

    bool ready = camera_ray1.dot(camera_ray2) < std::cos(MINIMUM_TRIANGULATION_DEG / 180. * M_PI);

    // [diag] 原来每个点都打一条, 400 角点时每帧数百行会刷爆日志并把有用信息挤走。
    // 改为累计计数 + 每 500 次打一条(含实际视差角度, 便于判断门槛是否合适)。
    if (!ready) {
        s_noParallax++;
        s_lastCos = camera_ray1.dot(camera_ray2);
        if (s_noParallax % 500 == 1) {
            const double deg = std::acos(std::min(1.0, std::max(-1.0, s_lastCos))) * 180.0 / M_PI;
            LOG(INFO) << "[tri] noParallax total=" << s_noParallax
                      << " lastParallax=" << deg << "deg (need>="
                      << MINIMUM_TRIANGULATION_DEG << "deg)";
        }
    }

    return ready;
}

void MapPoint::Triangulate(Camera::Ptr camera) {
    Eigen::Matrix3d H = Eigen::Matrix3d::Zero();
    Eigen::Vector3d b = Eigen::Vector3d::Zero();

    for (auto feature : observations_) {
        feature->SetState(FeaturePoint::FEATURE_POINT_TRIANGULATED);
        cv::Point2f cvpoint = feature->GetPoint();
        Eigen::Vector2d point((double) cvpoint.x, (double) cvpoint.y);
        Sophus::SE3d camera_pos = feature->GetFrame()->GetCameraPosSlam();

        Eigen::Vector3d o = camera_pos.translation();
        Eigen::Vector3d d = camera_pos.so3() * camera->PixelToNormPlane(point);
        d.normalize();

        H += (d * d.transpose() - Eigen::Matrix3d::Identity());
        b += (d * d.dot(o) - o);
    }

    // 容易知道H是负半正定的，使用LDLT求解
    const Eigen::Vector3d sol = H.ldlt().solve(b);

    // [bugfix] 解的合理性校验: 基线小时 H 接近奇异, LDLT 会给出无穷远/NaN 解。
    // 实测 [cull] maxErr=3.29e6 px 就是这类解。此处直接判坏, 不让它进地图。
    if (!sol.allFinite()) {
        static size_t s_bad = 0;
        if (++s_bad % 500 == 1) LOG(INFO) << "[tri] non-finite solution, bad=" << s_bad;
        good_flag_ = false;
        return;
    }
    // 距离任一观测相机过远(>2km)视为发散; 过近(<5cm)无意义。
    double minDist = 1e18;
    for (auto feature : observations_) {
        const double d =
            (sol - feature->GetFrame()->GetCameraPosSlam().translation()).norm();
        if (d < minDist) minDist = d;
    }
    if (minDist > 2000.0 || minDist < 0.05) {
        static size_t s_far = 0;
        if (++s_far % 500 == 1)
            LOG(INFO) << "[tri] implausible depth=" << minDist << "m, bad=" << s_far;
        good_flag_ = false;
        return;
    }
    p3d_slam_ = sol;
    good_flag_ = true;
}

void MapPoint::OutlierCulling(Camera::Ptr camera) {
    // [diag] 原来每点打两条, 改为累计汇总(每 200 点一条), 含平均/最大重投影误差。
    const size_t before = observations_.size();
    size_t index = 0;
    double errSum = 0, errMax = 0;
    size_t errCnt = 0;
    while (index < observations_.size()) {
        auto feature = observations_[index];
        cv::Point2f cvpoint = feature->GetPoint();
        Eigen::Vector2d point((double) cvpoint.x, (double) cvpoint.y);
        Sophus::SE3d camera_pos = feature->GetFrame()->GetCameraPosSlam();

        Eigen::Vector2d point_reprojected = camera->WorldToPixel(camera_pos, p3d_slam_);

        double error = (point_reprojected - point).norm();
        errSum += error;
        if (error > errMax) errMax = error;
        errCnt++;

        if (error > MAXIMUM_REPROJECTION_ERROR) RemoveObservation(index);
        else index ++;
    }
    s_pts++;
    s_removed += (before - observations_.size());
    s_errSum += errSum; s_errCnt += errCnt;
    if (errMax > s_errMax) s_errMax = errMax;
    if (s_pts % 200 == 1) {
        LOG(INFO) << "[cull] points=" << s_pts << " obsRemoved=" << s_removed
                  << " avgErr=" << (s_errCnt ? s_errSum / s_errCnt : 0)
                  << "px maxErr=" << s_errMax
                  << "px (limit=" << MAXIMUM_REPROJECTION_ERROR << "px)";
    }
}

void MapPoint::Triangulate(Camera::Ptr camera,
                           Eigen::Affine3d transformation) {
    Triangulate(camera);
    // [bugfix] 第一次解算已被合理性校验判坏(非有限/深度不合理)时必须立即返回。
    // 原实现继续往下: OutlierCulling 拿着未更新的 p3d_slam_(旧值/垃圾)算重投影,
    // 实测 avgErr=115267px maxErr=5.11e9px; 且第二次 Triangulate 会把 good_flag_
    // 重新置 true, 覆盖掉校验结论 —— 发散点因此照样进地图(内存1766点存盘仅79点)。
    if (!good_flag_) return;

    OutlierCulling(camera);
    if (!IsReadyForTriangulation(camera)) {
        good_flag_ = false;
        return;
    }
    Triangulate(camera);
    // 第二次解算同样要过校验, 否则前面的判定又被覆盖。
    if (!good_flag_) return;
    p3d_ = transformation * p3d_slam_;
    if (!p3d_.allFinite()) good_flag_ = false;
}

}
