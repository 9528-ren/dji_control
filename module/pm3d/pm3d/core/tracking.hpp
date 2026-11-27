#pragma once

#include <memory>

// #include <System.h>

#include <pm3d/core/mapping.hpp>
#include <pm3d/core/frame.hpp>
#include <pm3d/common/types.h>
#include <pm3d/core/camera.hpp>
#include <pm3d/core/visualizer.hpp>

namespace pm3d {

class Tracking {
public:
    typedef std::shared_ptr<Tracking> Ptr;

    enum TrackingState {
        TRACKING_NO_FRAME_YET,
        TRACKING_FIRST_FRAME,
        TRACKING_INITIALIZING,
        TRACKING_NORMAL,
        TRACKING_LOST
    };

    static const char* StateNames[5];

    /**
     * @brief 构造函数
     * @param config: 配置文件
     */
    Tracking(const std::string& config);

    inline void SetVisualizer(std::shared_ptr<VisualizerBase> vis) {
        visualizer_ = vis;
    }

    /**
     * @brief 添加一个新的图像帧进入系统
     * @param image: opencv图像
     * @param points: 此图像中检出的关键点
     * @param gps_data: 与此图像时间戳对齐的GPS信息
     * @param gimbal_data: 与此图像时间戳对齐的万向锁方向信息
     * @param timestamp: 当前时间戳，单位是秒
     */
    void AddNewFrame(cv::Mat image,
                     const std::vector<cv::Point2f>& points,
                     const GPSData& gps_data,
                     const GimbalData& gimbal_data,
                     const double timestamp);

    /**
     * @brief 获取当前所有的地图点，并转换到GPS坐标
     */
    void GetAllMapPoints(std::vector<GPSData>& data);

    /**
     * @brief 获取所有地图点的 SLAM 局部坐标(米, 相对首帧参考系)。
     *   用于导出 PCD 点云: GPS 版本适合 GIS, 局部米制版本适合
     *   CloudCompare/pcl_viewer 等点云工具直接查看。
     */
    void GetAllMapPointsSLAM(std::vector<Eigen::Vector3d>& data);

    /**
     * @brief 获取当前帧所有关键点对应的地图点，并转换到GPS坐标
     *   每一个坐标会附带一个标志位代表此点是否有效
     * 
     */
    void GetMapPointsCurrentFrame(std::vector<std::pair<bool, GPSData>>& data);

    void Clear();

    // [bugfix] 配置加载是否成功; 失败时 AddNewFrame 直接拒收。
    bool IsValid() const { return valid_; }
    TrackingState GetState() const { return state_; }
    size_t GetNumMapPoints() const {
        return (map_local_ ? map_local_->GetMapPoints().size() : 0) +
               (map_global_ ? map_global_->GetMapPoints().size() : 0);
    }
private:
    bool valid_{false};
    // [bugfix] 帧缓存上限, 防内存无界增长
    int max_frames_{300};
    // 当前系统所处的状态
    TrackingState state_{TRACKING_NO_FRAME_YET};
    // 当前系统中所有的帧
    std::vector<Frame::Ptr> frames_;

    // 当前系统中的全局地图点
    Mapping::Ptr map_global_;

    // 当前系统中的局部地图点
    Mapping::Ptr map_local_;

    // 当前处于UTM的那一个区
    char zone_[8];

    // SLAM对象，用于定位
    // std::shared_ptr<ORB_SLAM3::System> slam_;

    // 当前的帧号
    size_t frameid_{0};

    // SLAM坐标系到世界坐标系之间的转换
    Eigen::Affine3d slam2world_;
    // 状态变量，判断当前是否需要进行SLAM坐标系和世界坐标系之间的重新对齐
    bool need_realign_{true};

    // 拍摄使用的相机对象
    Camera::Ptr camera_;

    // 对进来的图像进行resize的分辨率
    cv::Size resized_resolution_;
    // 缩放比例
    double scalex_, scaley_;

    bool is_first_{true};
    Eigen::Vector3d reference_;

    /************下面是各种算法配置参数***************/

    // 进行近邻帧匹配时选择，往前选择的最大近邻帧数
    int num_neighbour_frames_;

    // 每隔多少帧重新进行一次SLAM坐标和GPS坐标之间的对齐
    int realign_frame_interval_;

    // 可视化器
    std::shared_ptr<VisualizerBase> visualizer_{nullptr};

    /*************各不同状态下的处理函数*************/
    void HandleFunctionOn_NO_FRAME_YET();
    void HandleFunctionOn_FIRST_FRAME();
    void HandleFunctionOn_INITIALIZING();
    void HandleFunctionOn_NORMAL();
    void HandleFunctionOn_LOST();

    /**********辅助函数声明*************/
    // 对齐SLAM和GPS坐标系
    void AlignSLAMGPSCoordinate();

    // 在相邻帧之间进行匹配
    void MatchFeaturePointsBetweenNeighbourFrames(Frame::Ptr dst, Frame::Ptr src);

    // 将当前帧特征点和地图点进行匹配
    void MatchFeaturePointsToMapPoints();

    // 将当前帧特征点利用几何校验进行匹配
    void MatchFeaturePointsWithGeometryVerification();
};

}
