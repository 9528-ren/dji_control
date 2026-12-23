#include "letrack.h"
#include "session_options.h"

#include <opencv2/imgproc.hpp>

#include <algorithm>
#include <array>
#include <cmath>
#include <limits>
#include <numeric>
#include <stdexcept>
#include <utility>

namespace udta {
namespace {
constexpr int kGrid = 16;
constexpr int kGridCells = kGrid * kGrid;
constexpr int kTokens = 16;
constexpr int kFeatures = 192;
constexpr double kPi = 3.14159265358979323846;

struct Crop {
    std::vector<float> pixels;
    double scale;
};

Crop crop_rgb(const cv::Mat& rgb, const cv::Rect2d& box, double factor, int length) {
    if (rgb.type() != CV_8UC3 || rgb.cols < 10 || rgb.rows < 10 ||
        !std::isfinite(box.x) || !std::isfinite(box.y) ||
        !(box.width > 0 && box.width <= rgb.cols && box.height > 0 && box.height <= rgb.rows) ||
        box.x < 0 || box.y < 0 || box.x >= rgb.cols || box.y >= rgb.rows) {
        throw std::invalid_argument("Invalid LETrack image or rectangle");
    }

    const int side = static_cast<int>(std::ceil(std::sqrt(box.width * box.height) * factor));
    const int left = static_cast<int>(std::nearbyint(box.x + box.width / 2 - side / 2.0));
    const int top = static_cast<int>(std::nearbyint(box.y + box.height / 2 - side / 2.0));
    const int begin_x = std::max(left, 0);
    const int begin_y = std::max(top, 0);
    // Original LETrack clips the exclusive right/bottom to size minus one.
    const int end_x = std::min(left + side, rgb.cols - 1);
    const int end_y = std::min(top + side, rgb.rows - 1);
    if (end_x <= begin_x || end_y <= begin_y) {
        throw std::invalid_argument("LETrack crop falls outside the image");
    }

    cv::Mat padded;
    cv::copyMakeBorder(rgb(cv::Rect(begin_x, begin_y, end_x-begin_x, end_y-begin_y)),
        padded, begin_y-top, top+side-end_y, begin_x-left, left+side-end_x,
        cv::BORDER_CONSTANT | cv::BORDER_ISOLATED);
    cv::Mat resized;
    cv::resize(padded, resized, cv::Size(length,length));
    const float means[]{.485f,.456f,.406f};
    const float deviations[]{.229f,.224f,.225f};
    Crop result{std::vector<float>(3*length*length), static_cast<double>(length)/side};
    for (int y=0; y<length; ++y) {
        const auto* row=resized.ptr<cv::Vec3b>(y);
        for (int x=0; x<length; ++x) {
            for (int c=0; c<3; ++c) {
                result.pixels[c*length*length+y*length+x]=(row[x][c]/255.f-means[c])/deviations[c];
            }
        }
    }
    return result;
}

std::vector<float> merge_tokens(const std::vector<float>& memory, const float* candidates) {
    std::array<float,kTokens*kTokens> scores{};
    auto normalized=[](const float* tokens) {
        std::array<float,kTokens*kFeatures> result{};
        for(int i=0;i<kTokens;++i) {
            const auto* begin=tokens+i*kFeatures;
            const float magnitude=std::sqrt(std::inner_product(begin,begin+kFeatures,begin,0.f));
            for(int k=0;k<kFeatures;++k) result[i*kFeatures+k]=begin[k]/std::max(1e-12f,magnitude);
        }
        return result;
    };
    const auto left=normalized(memory.data());
    const auto right=normalized(candidates);
    for(int i=0;i<kTokens;++i) {
        const auto it=left.begin()+i*kFeatures;
        for(int j=0;j<kTokens;++j)
            scores[i*kTokens+j]=std::inner_product(it,it+kFeatures,right.begin()+j*kFeatures,0.f);
    }
    std::array<int,kTokens*kTokens> edges{};
    std::iota(edges.begin(),edges.end(),0);
    std::stable_sort(edges.begin(),edges.end(),[&](int a,int b){return scores[a]>scores[b];});
    std::array<bool,kTokens> used_left{},used_right{};
    int matched=0;
    for(const int edge:edges) {
        const int src=edge/kTokens,dst=edge%kTokens;
        if(used_left[src] || used_right[dst]) continue;
        used_left[src]=used_right[dst]=true;
        if(++matched==6) break;
    }
    std::vector<float> result;
    result.reserve(kTokens*kFeatures);
    for(int i=0;i<kTokens;++i) {
        const auto* token=memory.data()+i*kFeatures;
        if(!used_left[i]) result.insert(result.end(),token,token+kFeatures);
    }
    for(int i=0;i<kTokens;++i) {
        const auto* token=candidates+i*kFeatures;
        if(used_right[i]) result.insert(result.end(),token,token+kFeatures);
    }
    return result;
}
}  // namespace

LeTrack::LeTrack(const char* cold_model, const char* warm_model) {
    auto options=vision_session_options();
    cold_=Ort::Session(environment_,cold_model,options);
    warm_=Ort::Session(environment_,warm_model,options);
}

void LeTrack::initialize(const cv::Mat& rgb, cv::Rect2d box) {
    template_=crop_rgb(rgb,box,2,128).pixels;
    box_=box;
    memory_.clear();
}

cv::Rect2d LeTrack::track(const cv::Mat& rgb) {
    if(template_.empty()) throw std::logic_error("LETrack needs a selected target");
    auto search=crop_rgb(rgb,box_,4,256);
    const auto cpu=Ort::MemoryInfo::CreateCpu(OrtArenaAllocator,OrtMemTypeDefault);
    const std::int64_t template_dims[]{1,3,128,128},search_dims[]{1,3,256,256};
    const std::int64_t memory_dims[]{1,kTokens,kFeatures};
    std::vector<Ort::Value> input;
    input.emplace_back(Ort::Value::CreateTensor<float>(cpu,template_.data(),template_.size(),template_dims,4));
    input.emplace_back(Ort::Value::CreateTensor<float>(cpu,search.pixels.data(),search.pixels.size(),search_dims,4));
    const bool cold=memory_.empty();
    if(!cold) input.emplace_back(Ort::Value::CreateTensor<float>(cpu,memory_.data(),memory_.size(),memory_dims,3));
    const char* names[]{"template","search","memory"};
    const char* outputs[]{"score_map","size_map","offset_map","candidates"};
    auto maps=(cold?cold_:warm_).Run(Ort::RunOptions{nullptr},names,input.data(),input.size(),outputs,4);
    const std::size_t lengths[]{kGridCells,2*kGridCells,2*kGridCells,kTokens*kFeatures};
    for (std::size_t i=0; i<maps.size(); ++i) {
        const auto shape=maps[i].GetTensorTypeAndShapeInfo();
        if (shape.GetElementType()!=ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT || shape.GetElementCount()!=lengths[i])
            throw std::runtime_error("Unexpected LETrack output");
        const auto* begin=maps[i].GetTensorData<float>();
        if(!std::all_of(begin,begin+lengths[i],[](float value){return std::isfinite(value);}))
            throw std::runtime_error("Non-finite LETrack output");
    }
    const auto* scores=maps[0].GetTensorData<float>();
    const auto* sizes=maps[1].GetTensorData<float>();
    const auto* offsets=maps[2].GetTensorData<float>();
    const auto* tokens=maps[3].GetTensorData<float>();
    const auto window=[](int i){return .5-.5*std::cos(2*kPi*(i+1)/17.);};
    double best=-std::numeric_limits<double>::infinity();
    int index=0;
    for(int cell=0;cell<kGridCells;++cell) {
        const double score=scores[cell]*window(cell/kGrid)*window(cell%kGrid);
        if(score>best) {index=cell;best=score;}
    }
    const double scale=search.scale;
    const double w=sizes[index]*(256/scale),h=sizes[kGridCells+index]*(256/scale);
    const double cx=(index%kGrid+offsets[index])*16/scale+box_.x+.5*box_.width-128/scale;
    const double cy=(index/kGrid+offsets[kGridCells+index])*16/scale+box_.y+.5*box_.height-128/scale;
    const double x=std::clamp(cx-w/2,0.,rgb.cols-10.),y=std::clamp(cy-h/2,0.,rgb.rows-10.);
    const double r=std::clamp(cx+w/2,10.,double(rgb.cols)),b=std::clamp(cy+h/2,10.,double(rgb.rows));
    memory_=cold?std::vector<float>(tokens,tokens+kTokens*kFeatures):merge_tokens(memory_,tokens);
    return box_={x,y,std::max(10.,r-x),std::max(10.,b-y)};
}
}  // namespace udta
