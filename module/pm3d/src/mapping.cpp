
#define MINIMUM_TRIANGULATION_DEG 3 // 三角化时至少保证有1度的视差
#define MAXIMUM_REPROJECTION_ERROR 20 // 三角化最大容许的像素误差

#include <glog/logging.h>
#include <Eigen/Core>
#include <Eigen/Dense>

#include <pm3d/core/mapping.hpp>
#include <pm3d/core/frame.hpp>


namespace pm3d {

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

    Sophus::SO3d Rc2c1 = camera_pos2.so3().inverse() * camera_pos1.so3();

    camera_ray1 = Rc2c1 * camera_ray1;

    camera_ray1.normalize();
    camera_ray2.normalize();

    

    bool ready = camera_ray1.dot(camera_ray2) < std::cos(MINIMUM_TRIANGULATION_DEG / 180. * M_PI);

    if (!ready) LOG(INFO) << "Cannot triangulate the map point, parallax is: " << camera_ray1.dot(camera_ray2); 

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
    p3d_slam_ = H.ldlt().solve(b);
    // p3d_ = transformation * p3d_slam_;

    good_flag_ = true;
}

void MapPoint::OutlierCulling(Camera::Ptr camera) {
    LOG(INFO) << "There are originally " << observations_.size() << " observations";
    size_t index = 0;
    while (index < observations_.size()) {
        auto feature = observations_[index];
        cv::Point2f cvpoint = feature->GetPoint();
        Eigen::Vector2d point((double) cvpoint.x, (double) cvpoint.y);
        Sophus::SE3d camera_pos = feature->GetFrame()->GetCameraPosSlam();

        Eigen::Vector2d point_reprojected = camera->WorldToPixel(camera_pos, p3d_slam_); 

        double error = (point_reprojected - point).norm();

        if (error > MAXIMUM_REPROJECTION_ERROR) RemoveObservation(index);
        else index ++;
    }
    LOG(INFO) << "There are " << observations_.size() << " observations retained";
}

void MapPoint::Triangulate(Camera::Ptr camera,
                           Eigen::Affine3d transformation) {
    Triangulate(camera);
    OutlierCulling(camera);
    if (IsReadyForTriangulation(camera)) {
        Triangulate(camera);
        p3d_ = transformation * p3d_slam_;
    }else{
        good_flag_ = false;
    }
}

}
