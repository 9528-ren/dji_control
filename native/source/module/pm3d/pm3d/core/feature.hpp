#pragma once

#include <memory>

#include <opencv2/core.hpp>

namespace pm3d {

class Frame;
class MapPoint;

class FeaturePoint {
public:
    typedef std::shared_ptr<FeaturePoint> Ptr;

    enum FeaturePointState {
        FEATURE_POINT_NOT_MATCHED = 0,
        FEATURE_POINT_MATCHED = 1,
        FEATURE_POINT_TRIANGULATED = 2,
        FEATURE_POINT_STATE_NUM
    };

    FeaturePoint(cv::Point2f point,
                 Frame* frame = nullptr,
                 MapPoint* map_point = nullptr):
                 state_(FEATURE_POINT_NOT_MATCHED),
                 point_(point),
                 frame_(frame),
                 map_point_(map_point) {}

    inline FeaturePointState GetState() const {return state_;}

 

    inline const cv::Point2f& GetPoint() const {return point_;}

    inline Frame* GetFrame() const {return frame_;}

    inline MapPoint* GetMapPoint() const {return map_point_;}

private:
    inline void SetMapPoint(MapPoint* map_point) {map_point_ = map_point;}
    
    /**
     * @brief 设置关键点的状态
     * @param state: 将关键点设置为此状态
     * @note 需要注意的是，将关键点设置为某一个状态时，与此关键点相关联的Frame
     *   中关于每一种状态的关键点的个数信息需要有所更新。
     */
    void SetState(const FeaturePointState state);

private:
    // 特征点的当前状态
    FeaturePointState state_{FEATURE_POINT_NOT_MATCHED};

    // 特征点在图像中的像素坐标位置
    cv::Point2f point_;

    // 特征点对应的图像帧
    Frame* frame_{nullptr};

    // 特征点对应的地图点
    MapPoint* map_point_{nullptr};

    friend class MapPoint;
};

}
