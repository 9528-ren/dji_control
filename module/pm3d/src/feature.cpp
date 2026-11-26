#include <glog/logging.h>

#include <pm3d/core/feature.hpp>
#include <pm3d/core/frame.hpp>

namespace pm3d {

void FeaturePoint::SetState(const FeaturePointState state) {
    FeaturePointState old_state = state_;
    // 此关键点的状态并没有发生改变，不做任何事情
    if (old_state == state) return;

    // 此关键点的状态发生了改变，需要将Frame中与对应状态的关键点个数进行
    // 更新，然后进行特征点的状态更新
    CHECK(frame_) << "关键点必须和某一个图像帧关联！";

    frame_ -> ReduceFeatureWithState(old_state);
    frame_ -> IncreaseFeatureWithState(state);
    state_ = state;
}

}
