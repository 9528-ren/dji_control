#include "uav_search.h"

#include <opencv2/imgproc.hpp>

#include <algorithm>
#include <cmath>
#include <future>
#include <set>
#include <stdexcept>

namespace udta {
namespace {

constexpr double kPrimary=.08590713515877724;
constexpr double kWeak=.17181427031755447;
constexpr double kRescue=.06;
constexpr float kProposalFloor=.05f;

double iou(const Detection& a,const Detection& b) {
    const auto area=(a.box & b.box).area();
    return area/std::max(1e-9,a.box.area()+b.box.area()-area);
}

void move_boxes(std::vector<Detection>& boxes,double dx,double dy,double sx=1,double sy=1) {
    for(auto& d:boxes) {
        d.box.x=(d.box.x+dx)/sx;
        d.box.y=(d.box.y+dy)/sy;
        d.box.width/=sx;
        d.box.height/=sy;
    }
}

bool overlap_any(const Detection& box,const std::vector<Detection>& others,float minimum=0) {
    return std::any_of(others.begin(),others.end(),[&](const Detection& other){
        return other.confidence>=minimum && iou(box,other)>=.4;
    });
}

std::vector<Detection> suppress(std::vector<Detection> boxes,double minimum=0) {
    std::stable_sort(boxes.begin(),boxes.end(),[](const Detection& a,const Detection& b){
        return a.confidence>b.confidence;
    });
    std::vector<Detection> result;
    for(const auto& box:boxes) {
        if(box.confidence<minimum) break;
        if(std::none_of(result.begin(),result.end(),[&](const Detection& keep){return iou(keep,box)>=.45;}))
            result.push_back(box);
    }
    return result;
}

struct Views {
    std::vector<Detection> accepted;
    std::vector<Detection> border;
};

template<typename ReadView>
std::vector<Detection> guarded(Detector& first,Detector& second,ReadView read,bool tiled) {
    auto primary=read(first);
    auto accepted=suppress(primary.accepted,tiled?kProposalFloor:kPrimary);
    accepted.erase(std::remove_if(accepted.begin(),accepted.end(),
        [](const Detection& value){return value.confidence<kPrimary;}),accepted.end());
    if(!accepted.empty()&&std::none_of(accepted.begin(),accepted.end(),
        [](const Detection& value){return value.confidence<kWeak;})) return accepted;

    const auto aux=suppress(read(second).accepted);
    if(!accepted.empty()) {
        accepted.erase(std::remove_if(accepted.begin(),accepted.end(),[&](const Detection& value){
            return value.confidence<kWeak&&!overlap_any(value,aux,.07f);
        }),accepted.end());
        return accepted;
    }

    std::vector<Detection> rescue;
    auto evidence=primary.accepted;
    if(tiled) evidence.insert(evidence.end(),primary.border.begin(),primary.border.end());
    for(const auto& box:aux) {
        if(box.confidence>=kRescue&&(box.confidence>=kPrimary||overlap_any(box,evidence)))
            rescue.push_back(box);
        else if(tiled&&box.confidence>=.05&&box.confidence<kRescue&&
                overlap_any(box,primary.border,.05f))
            rescue.push_back(box);
    }
    return tiled?suppress(std::move(rescue)):rescue;
}

std::vector<int> tile_positions(int extent) {
    if(extent<=640) return {0};
    std::vector<int> positions;
    for(int x=0;x<extent-640;x+=512) positions.push_back(x);
    positions.push_back(extent-640);
    return positions;
}

int rounded(double value) {return static_cast<int>(std::nearbyint(value));}

Views cropped(Detector& detector,const cv::Mat& image,cv::Rect roi) {
    Views result;
    for(auto detection:detector.detect(image(roi))) {
        const auto& box=detection.box;
        const bool border=(roi.x>0&&box.x<2)||(roi.y>0&&box.y<2)||
            (roi.br().x<image.cols&&box.br().x>roi.width-2)||
            (roi.br().y<image.rows&&box.br().y>roi.height-2);
        detection.box.x+=roi.x;
        detection.box.y+=roi.y;
        (border?result.border:result.accepted).push_back(detection);
    }
    return result;
}

std::vector<Detection> context_scan(const cv::Mat& image,Detector& primary,Detector& secondary) {
    const cv::Size size{std::max(1,rounded(image.cols/3.)),std::max(1,rounded(image.rows/3.))};
    const cv::Rect roi((image.cols-size.width)/2,(image.rows-size.height)/2,size.width,size.height);
    cv::Mat canvas=cv::Mat::zeros(image.size(),image.type());
    cv::resize(image,canvas(roi),size);
    auto read=[&](Detector& detector){
        Views views;
        auto detections=detector.detect(canvas);
        for(auto box:detections) {
            if(box.box.x<roi.x||box.box.y<roi.y||box.box.br().x>roi.br().x||box.box.br().y>roi.br().y)
                continue;
            views.accepted.push_back(box);
        }
        move_boxes(views.accepted,-roi.x,-roi.y,double(size.width)/image.cols,double(size.height)/image.rows);
        return views;
    };
    return guarded(primary,secondary,read,false);
}

cv::Mat content_image(const cv::Mat& image,cv::Rect content) {
    if(content.width<16||content.height<16||(content&cv::Rect(0,0,image.cols,image.rows))!=content)
        throw std::invalid_argument("Invalid UAV search content rectangle");
    return image(content);
}
}  // namespace

UavSearch::UavSearch(const char* primary,const char* secondary)
    : primary_(primary,DetectorSource::UavR3Head),secondary_(secondary,DetectorSource::UavR3Head) {}

std::vector<Detection> UavSearch::scan(const cv::Mat& bgr,cv::Rect content) {
    auto image=content_image(bgr,content);
    const double scale=std::min(1.,1280./image.cols);
    cv::Mat frame;
    cv::resize(image,frame,{std::max(1,rounded(scale*image.cols)),std::max(1,rounded(scale*image.rows))});
    const double g=std::min(1280./image.cols,960./image.rows);
    const cv::Size size{std::max(1,rounded(g*image.cols)),std::max(1,rounded(g*image.rows))};
    const cv::Rect roi((1280-size.width)/2,(960-size.height)/2,size.width,size.height);
    cv::Mat canvas=cv::Mat::zeros(960,1280,image.type());
    cv::resize(image,canvas(roi),size);
    auto read=[&](Detector& detector){
        Views views{detector.detect(canvas),{}};
        move_boxes(views.accepted,-roi.x,-roi.y,g,g);
        std::vector<cv::Rect> tiles;
        for(int y:tile_positions(frame.rows)) for(int x:tile_positions(frame.cols))
            tiles.emplace_back(x,y,std::min(640,frame.cols),std::min(640,frame.rows));
        std::vector<Views> tile_results(tiles.size());
        auto read_tiles=[&](std::size_t start,std::size_t step){
            for(std::size_t i=start;i<tiles.size();i+=step)
                tile_results[i]=cropped(detector,frame,tiles[i]);
        };
        if(detector.uses_cpu()&&tiles.size()>1){
            // An ORT session can run concurrently. Each tile has its own input
            // buffer and output slot. Merge in the original grid order.
            auto worker=std::async(std::launch::async,read_tiles,1,2);
            read_tiles(0,2);
            worker.get();
        }else{
            read_tiles(0,1);
        }
        for(auto& local:tile_results){
            move_boxes(local.accepted,0,0,scale,scale);
            move_boxes(local.border,0,0,scale,scale);
            views.accepted.insert(views.accepted.end(),local.accepted.begin(),local.accepted.end());
            views.border.insert(views.border.end(),local.border.begin(),local.border.end());
        }
        return views;
    };
    auto boxes=guarded(primary_,secondary_,read,true);
    if(boxes.empty()||std::any_of(boxes.begin(),boxes.end(),[](const Detection& d){
        return std::max(d.box.width,d.box.height)>=160;
    })) {
        const auto contextual=context_scan(image,primary_,secondary_);
        if(boxes.empty()) {
            boxes=contextual;
        }else{
            for(auto& box:boxes) {
                if(box.confidence>=kWeak) continue;
                const Detection original=box;
                for(const auto& candidate:contextual) {
                    if(candidate.confidence>box.confidence &&
                       (original.box&candidate.box).area()/std::max(1.,original.box.area())>=.8)
                        box=candidate;
                }
            }
            boxes=suppress(std::move(boxes));
        }
    }
    move_boxes(boxes,content.x,content.y);
    return boxes;
}

std::vector<Detection> UavSearch::scan_selected(const cv::Mat& bgr,cv::Rect content,cv::Rect2d tracked) {
    auto image=content_image(bgr,content);
    const double max_dimension=std::max(tracked.width,tracked.height);
    if(!(tracked.width>0&&tracked.height>0&&max_dimension<=std::max(bgr.rows,bgr.cols)&&
         std::isfinite(tracked.x)&&std::isfinite(tracked.y))) return {};
    if(max_dimension>=160) {
        auto nearby=context_scan(image,primary_,secondary_);
        move_boxes(nearby,content.x,content.y);
        nearby.erase(std::remove_if(nearby.begin(),nearby.end(),[&](const Detection& candidate){
            const double w=std::log(candidate.box.width/tracked.width),h=std::log(candidate.box.height/tracked.height);
            return iou(candidate,{tracked,0,0})<.1||std::abs(w-h)>.54||std::abs(w+h)>1.2;
        }),nearby.end());
        if(!nearby.empty()) return nearby;
    }

    std::set<int> tested;
    for(int size:{320,480,640}) {
        const int side=std::min({std::max(size,rounded(4*max_dimension)),content.width,content.height});
        if(!tested.insert(side).second) continue;
        const int x=rounded(std::clamp(tracked.x-content.x+(tracked.width-side)/2.,0.,double(content.width-side)));
        const int y=rounded(std::clamp(tracked.y-content.y+(tracked.height-side)/2.,0.,double(content.height-side)));
        auto read=[&](Detector& detector){return cropped(detector,image,{x,y,side,side});};
        auto boxes=guarded(primary_,secondary_,read,false);
        move_boxes(boxes,content.x,content.y);
        if(!boxes.empty()) return boxes;
    }
    return {};
}
}  // namespace udta
