#pragma once

#include <opencv2/imgproc.hpp>

#include <pm3d/core/camera.hpp>
#include <pm3d/core/frame.hpp>
#include <pm3d/core/mapping.hpp>

namespace pm3d {

// [diag] 各匹配器/建图的诊断计数器复位。每次新建 Tracking(即重新开启建图)
// 时调用, 保证日志里的计数只反映本轮, 不串上一轮。
void ResetNeighbourDiagnostics();
void ResetMapPointDiagnostics();
void ResetGeometricDiagnostics();
void ResetMappingDiagnostics();
inline void ResetAllDiagnostics() {
    ResetNeighbourDiagnostics();
    ResetMapPointDiagnostics();
    ResetGeometricDiagnostics();
    ResetMappingDiagnostics();
}

class NeighbourFrameMatcher {
public:
    static void LoadParametersFromConfig(cv::FileStorage config);

    // 在两帧之间进行关键点匹配
    static void MatchFeaturePoints(Camera::Ptr camera, 
                                   Frame::Ptr dst, 
                                   Frame::Ptr src,
                                   Mapping::Ptr mapping);

private:
    static double ComputeCost(
        Camera::Ptr camera,
        Frame::Ptr frame1,
        Frame::Ptr frame2,
        size_t index1,
        size_t index2
    );

private:
    // 进行关键点匹配的搜索半径
    static double matching_radius_th_;

    // 保留匹配的光流距离阈值
    static double flow_distance_th_;

    // 光流参数
    static int max_level_;
    static int window_size_;
};

class MapPointMatcher {
public:
    static void LoadParametersFromConfig(cv::FileStorage config);
    static void MatchFeaturePoints(
        Camera::Ptr camera,
        Frame::Ptr frame,
        Mapping::Ptr mapping
    ); 
private:
    static double ComputeCost(
        Camera::Ptr camera,
        Sophus::SE3d camera_pos,
        FeaturePoint::Ptr feature,
        MapPoint::Ptr map_point
    );
private:
    // 进行地图点匹配的搜索半径
    static double matching_radius_th_;
};

class GeometricMatcher {
public:
    static void MatchFeaturePoints(
        Camera::Ptr camera,
        const std::vector<Frame::Ptr>& frames,
        Mapping::Ptr mapping
    );

    static void LoadParametersFromConfig(cv::FileStorage config);
private:
    static void MatchFeaturePoints(
        Camera::Ptr camera,
        Frame::Ptr dst,
        Frame::Ptr src,
        Frame::Ptr ref,
        Mapping::Ptr mapping
    );

    static bool OkForGeometricMatching(
        Frame::Ptr frame1,
        Frame::Ptr frame2
    );

    static double ComputeCost(
        Camera::Ptr camera,
        Frame::Ptr dst,
        Frame::Ptr src,
        Frame::Ptr ref,
        const size_t dstid,
        const size_t srcid
    );

private:
    static double min_baseline_;
    static double max_baseline_;
    static double match_radius_;
    static int max_match_pairs_;
    static double min_parallex_;
};

}
