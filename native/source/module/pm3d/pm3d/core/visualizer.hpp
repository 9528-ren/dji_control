#pragma once

#include <pm3d/core/mapping.hpp>
#include <pm3d/core/frame.hpp>

namespace pm3d {

class VisualizerBase {
public:
    virtual void DrawFrame(Frame::Ptr frame) = 0;

    virtual void DrawGlobalMap(Mapping::Ptr map) = 0;

    virtual void DrawLocalMap(Mapping::Ptr map) = 0;
protected:
    bool is_first_;

    Eigen::Vector3d reference_point_;
};

}
