#pragma once
#include <ros/ros.h>
#include <visualization_msgs/MarkerArray.h>
#include <nav_msgs/Path.h>

#include <sophus/se3.hpp>

#include <pm3d/core/visualizer.hpp>

namespace pm3d {

class CameraVisualizer {
public:
    CameraVisualizer();

    void SetCameraPos(Sophus::SE3d camera_pos);
private:
    void UpdatePath(Sophus::SE3d camera_pos);

    void UpdateCameraPos(Sophus::SE3d camera_pos);

    void AppendCameraLine(
        Sophus::SE3d camera_pos,
        Eigen::Vector3d point1,
        Eigen::Vector3d point2,
        const double r,
        const double g,
        const double b,
        visualization_msgs::Marker& marker
    );

    // 相机模型
    ros::Publisher camera_pub_;

    // 轨迹发布器
    ros::Publisher path_pub_; 

    // 是否是第一帧
    bool is_first_{true};

    // 坐标系参考点
    Eigen::Vector3d reference_;

    // 轨迹信息
    nav_msgs::Path path_;
};

class RvizVisualizer : public VisualizerBase {
public:
    RvizVisualizer();

    void DrawFrame(Frame::Ptr frame) override;

    void DrawGlobalMap(Mapping::Ptr map) override;

    void DrawLocalMap(Mapping::Ptr map) override;
private:
    void PublishFrame(Frame::Ptr frame);

    visualization_msgs::Marker CreateMapPointMarker(
        Mapping::Ptr map,
        const double r, const double g, const double b,
        int id
    );

    // 发布图像话题的发布器
    ros::Publisher image_pub_;

    // 相机绘制器
    CameraVisualizer camera_vis_;

    // 全局地图发布器
    ros::Publisher map_global_pub_;

    // 局部地图发布器
    ros::Publisher map_local_pub_;

    bool is_first_{true};
    Eigen::Vector3d reference_;
};

}
