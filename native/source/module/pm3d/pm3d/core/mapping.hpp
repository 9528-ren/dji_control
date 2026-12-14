#pragma once

#include <memory>

#include <Eigen/Core>
#include <Eigen/Geometry>

#include <pm3d/core/feature.hpp>
#include <pm3d/core/camera.hpp>

namespace pm3d {

class MapPoint {
public:
    typedef std::shared_ptr<MapPoint> Ptr;

    MapPoint() = default;

    /**
     * @brief 对此地图点进行三角化
     * @param transformation: SLAM坐标与直接坐标之间的变换关系。
     */
    void Triangulate(Camera::Ptr camera,
                     Eigen::Affine3d transformation);
    
    // 为此地图点添加一个特征观测点
    void AddObservation(FeaturePoint::Ptr obs);

    // 为此地图点删除一个特征观测点
    void RemoveObservation(FeaturePoint::Ptr obs);

    // 按照索引删除特征观测点
    void RemoveObservation(const size_t index);

    // 此地图点是否已经准备好做三角化
    bool IsReadyForTriangulation(Camera::Ptr camera) const;

    inline void ClearObservations(FeaturePoint::Ptr obs) {observations_.clear();}

    inline bool IsGood() const {return good_flag_;}

    inline Eigen::Vector3d GetP3D() const {return p3d_;}

    inline Eigen::Vector3d GetP3DSLAM() const {return p3d_slam_;}

private:
    // 按照迭代器删除一个特征观测点
    void RemoveObservation(std::vector<FeaturePoint::Ptr>::iterator it);

    // 对此地图点进行三角化，不进行外点去除
    void Triangulate(Camera::Ptr camera);

    // 对此地图点进行外点去除，通过重投影误差
    void OutlierCulling(Camera::Ptr camera); 
private:
    // 此地图点对应的所有的特征观测点
    std::vector<FeaturePoint::Ptr> observations_;

    // 此地图点的坐标，此坐标永远在世界坐标系下表示
    Eigen::Vector3d p3d_;

    // 此地图点的坐标，在SLAM坐标系下表示
    Eigen::Vector3d p3d_slam_;

    // 下面的变量指示了此点是否为一个好的地图点
    bool good_flag_{false};
};

class Mapping {
public:
    typedef std::shared_ptr<Mapping> Ptr;

    inline void AddMapPoint(MapPoint::Ptr map_point) {
        map_points_.push_back(map_point);
    }

    inline void MergeWith(const Mapping& other) {
        for (auto map_point : other.map_points_) {
            if (map_point->IsGood()) AddMapPoint(map_point);
        }
    }

    inline void Clear() {
        map_points_.clear();
    }
    
    const std::vector<MapPoint::Ptr>& GetMapPoints() const {return map_points_;}
private:
    // 此地图中的所有地图点
    std::vector<MapPoint::Ptr> map_points_;
};

}
