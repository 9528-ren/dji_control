#include "detector.h"
#include "session_options.h"

#include <opencv2/imgproc.hpp>

#include <algorithm>
#include <cmath>
#include <map>
#include <stdexcept>

namespace udta {
namespace {
constexpr int kModelSide = 640;

struct RawBox {
    double left, top, right, bottom;
    float score;
    int klass;
};

std::vector<RawBox> coco_boxes(const float* data, std::size_t count) {
    std::map<int,std::vector<RawBox>> by_class;
    for(std::size_t i=0;i<count;++i) {
        const auto* row=data+i*85;
        if(row[4]<.30f || !(row[2]>0 && row[3]>0) ||
            !std::all_of(row,row+85,[](float v){return std::isfinite(v);})) continue;
        const auto klass=static_cast<int>(std::max_element(row+5,row+85)-(row+5));
        const float score=row[4]*row[5+klass];
        if(score<.30f) continue;
        const float left=row[0]-row[2]/2,top=row[1]-row[3]/2;
        by_class[klass].push_back({left,top,left+row[2],top+row[3],score,klass});
    }
    std::vector<RawBox> result;
    for(auto& entry:by_class) {
        auto& candidates=entry.second;
        std::stable_sort(candidates.begin(),candidates.end(),
                         [](const RawBox& a,const RawBox& b){return a.score>b.score;});
        std::vector<cv::Rect2d> kept;
        for(const auto& candidate:candidates) {
            const cv::Rect2d box{candidate.left,candidate.top,candidate.right-candidate.left,
                                  candidate.bottom-candidate.top};
            const bool suppressed=std::any_of(kept.begin(),kept.end(),[&](const auto& previous){
                const double common=(box&previous).area();
                return common/(box.area()+previous.area()-common)>.45f;
            });
            if(!suppressed) {
                kept.push_back(box);
                result.push_back(candidate);
            }
        }
    }
    std::stable_sort(result.begin(),result.end(),[](const RawBox& a,const RawBox& b){return a.score>b.score;});
    return result;
}
}  // namespace

Detector::Detector(const char* model, DetectorSource source)
    : source_(source), uses_cpu_(use_cpu_vision()) {
    auto options=vision_session_options();
    session_=Ort::Session(environment_,model,options);
}

std::vector<Detection> Detector::detect(const cv::Mat& bgr) {
    if(bgr.empty() || bgr.type()!=CV_8UC3) throw std::invalid_argument("Invalid detector input image");
    const auto gain=std::min(double(kModelSide)/bgr.cols,double(kModelSide)/bgr.rows);
    const int w=static_cast<int>(std::nearbyint(bgr.cols*gain));
    const int h=static_cast<int>(std::nearbyint(bgr.rows*gain));
    if(w<1 || h<1) throw std::invalid_argument("Unsupported detector image aspect ratio");
    const int left=(kModelSide-w)/2,top=(kModelSide-h)/2;
    cv::Mat resized,canvas;
    cv::resize(bgr,resized,{w,h});
    cv::copyMakeBorder(resized,canvas,top,kModelSide-h-top,left,kModelSide-w-left,
                       cv::BORDER_CONSTANT,{114,114,114});
    cv::Mat normalized;
    canvas.convertTo(normalized,CV_32F,1./255.);
    const std::size_t channel_size=canvas.total();
    std::vector<float> blob(3*channel_size);
    for(int channel=0;channel<3;++channel) {
        cv::Mat plane(kModelSide,kModelSide,CV_32F,blob.data()+channel*channel_size);
        cv::extractChannel(normalized,plane,2-channel);
    }
    const auto cpu=Ort::MemoryInfo::CreateCpu(OrtArenaAllocator,OrtMemTypeDefault);
    const std::int64_t dims[]{1,3,kModelSide,kModelSide};
    auto input=Ort::Value::CreateTensor<float>(cpu,blob.data(),blob.size(),dims,4);
    const char* input_name="images";
    const char* output_name="output0";
    auto output=session_.Run(Ort::RunOptions{nullptr},&input_name,&input,1,&output_name,1);
    const auto type=output.front().GetTensorTypeAndShapeInfo();
    const auto shape=type.GetShape();
    const bool coco=source_==DetectorSource::Coco;
    if(type.GetElementType()!=ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT || shape.size()!=3 ||
       shape[0]!=1 || shape[1]<0 || shape[2]!=(coco?85:6))
        throw std::runtime_error("Unexpected UDTA detector output layout");
    const auto* data=output.front().GetTensorData<float>();
    std::vector<RawBox> raw;
    if(coco) {
        raw=coco_boxes(data,shape[1]);
    } else {
        for(std::int64_t i=0;i<shape[1];++i) {
            const auto* row=data+i*6;
            if(row[4]>=(source_==DetectorSource::UavR3Head?.005f:.18f) && row[5]==0 &&
               std::all_of(row,row+6,[](float v){return std::isfinite(v);}))
                raw.push_back({row[0],row[1],row[2],row[3],row[4],0});
        }
    }

    std::vector<Detection> result;
    for(const auto& box:raw) {
        const double l=std::clamp((box.left-left)/gain,0.,double(bgr.cols));
        const double t=std::clamp((box.top-top)/gain,0.,double(bgr.rows));
        const double r=std::clamp((box.right-left)/gain,0.,double(bgr.cols));
        const double b=std::clamp((box.bottom-top)/gain,0.,double(bgr.rows));
        if(r-l>=2 && b-t>=2) result.push_back({{l,t,r-l,b-t},box.score,box.klass});
    }
    return result;
}
}  // namespace udta
