#include "identity_track.h"
#include <opencv2/imgproc.hpp>
#include <algorithm>
#include <cmath>
#include <set>

namespace udta {
namespace {
bool vehicle(IdentityKind k) {
    return k==IdentityKind::Car||k==IdentityKind::Truck||k==IdentityKind::Bus;
}
AppearanceKind appearance(IdentityKind k) {
    return k==IdentityKind::Person?AppearanceKind::Person:k==IdentityKind::Uav?AppearanceKind::Uav:AppearanceKind::Vehicle;
}
double overlap(cv::Rect2d a,cv::Rect2d b) {
    const auto intersection=(a&b).area();
    return intersection/std::max(1e-9,a.area()+b.area()-intersection);
}
double overlap(cv::Rect2d a,const std::optional<cv::Rect2d>& b) { return b?overlap(a,*b):0; }
cv::Point2d center(cv::Rect2d b) {return {b.x+b.width/2,b.y+b.height/2};}
cv::Mat rgb_image(const cv::Mat& bgr) {
    cv::Mat rgb;
    cv::cvtColor(bgr,rgb,cv::COLOR_BGR2RGB);
    return rgb;
}
std::optional<cv::Rect2d> clip_box(cv::Rect2d box,const cv::Mat& image) {
    const auto clipped=box&cv::Rect2d(0,0,image.cols,image.rows);
    return clipped.width>=2&&clipped.height>=2?std::optional<cv::Rect2d>(clipped):std::nullopt;
}
void deduplicate_vehicles(std::vector<IdentityObservation>& observations,IdentityKind selected) {
    std::vector<IdentityObservation> vehicles;
    for(const auto& observation:observations) if(vehicle(observation.kind)) vehicles.push_back(observation);
    observations.erase(std::remove_if(observations.begin(),observations.end(),
          [](const auto& observation){return vehicle(observation.kind);}),observations.end());
    std::stable_sort(vehicles.begin(),vehicles.end(),[&](const auto& a,const auto& b){
        if((a.kind==selected)!=(b.kind==selected)) return a.kind==selected;
        return a.score>b.score;
    });
    const std::size_t first_vehicle=observations.size();
    for(const auto& candidate:vehicles) {
        if(std::none_of(observations.begin()+first_vehicle,observations.end(),[&](const auto& old){
            return old.kind!=candidate.kind&&overlap(old.box,candidate.box)>=.90;
        })) observations.push_back(candidate);
    }
}
}  // namespace

void IdentityTrack::clear() {
    confirmed_.reset();
    reference_.clear();
    recent_.release();
    vehicle_chroma_.release();
    recovery_.reset();
    vehicle_prediction_.reset();
    vehicle_recovery_.reset();
    velocity_={};
    verified_count_=vehicle_hits_=0;
    searching_=false;
    crowd_at_=-1e9;
    verified_at_=0;
}

void IdentityTrack::select(const cv::Mat& bgr,IdentityObservation seed,double now) {
    clear();
    const auto kind=appearance(seed.kind);
    auto signature=appearance_histogram(bgr,seed.box,kind);
    reference_.push_back({signature,target_texture(bgr,seed.box,kind,*orb_)});
    recent_=signature.clone();
    if(vehicle(seed.kind)) {
        vehicle_chroma_=vehicle_chroma(bgr,seed.box);
        vehicle_prediction_=seed.box;
        vehicle_at_=now;
    }
    predictor_.initialize(rgb_image(bgr),seed.box);
    confirmed_=seed;
    last_view_=confirmed_at_=last_sample_=now;
}

std::optional<IdentityObservation> IdentityTrack::confirm(const cv::Mat& bgr,
    IdentityObservation chosen,double now,bool reinitialize) {
    if(reinitialize) {
        predictor_.initialize(rgb_image(bgr),chosen.box);
        velocity_={};
    }
    chosen.kind=confirmed_->kind;
    confirmed_=chosen;
    confirmed_at_=now;
    searching_=false;
    recovery_.reset();
    vehicle_recovery_.reset();
    vehicle_hits_=0;
    if(vehicle(chosen.kind)) vehicle_prediction_=chosen.box;
    return confirmed_;
}

std::optional<cv::Rect2d> IdentityTrack::advance_vehicle(const cv::Mat& rgb,double now) {
    std::optional<cv::Rect2d> predicted;
    if(vehicle_prediction_&&now-vehicle_at_<=.32) {
        const auto box=clip_box(predictor_.track(rgb),rgb);
        if(box&&overlap(*vehicle_prediction_,*box)>=.32) predicted=box;
    }
    vehicle_at_=now;
    return vehicle_prediction_=predicted;
}

std::optional<IdentityObservation> IdentityTrack::bridge_vehicle(const cv::Mat& bgr,const cv::Mat& rgb,
    const std::vector<IdentityObservation>& detections,double now) {
    const auto predicted=advance_vehicle(rgb,now);
    const IdentityObservation* chosen=nullptr;
    if(predicted) for(const auto& d:detections) {
        if(!vehicle(d.kind)||d.score<.55||overlap(d.box,*predicted)<.58) continue;
        if(std::any_of(detections.begin(),detections.end(),[&](const auto& person){
            return person.kind==IdentityKind::Person&&person.score>=.40&&
                (d.box&person.box).area()/std::max(1.,d.box.area())>=.28;
        })) continue;
        const auto signature=appearance_histogram(bgr,d.box,AppearanceKind::Vehicle);
        if(cv::compareHist(vehicle_chroma_,vehicle_chroma(bgr,d.box),cv::HISTCMP_BHATTACHARYYA)>.35||
           cv::compareHist(reference_.front().signature,signature,cv::HISTCMP_BHATTACHARYYA)>.57) continue;
        if(chosen) {chosen=nullptr;break;}
        chosen=&d;
    }
    if(chosen&&std::any_of(detections.begin(),detections.end(),[&](const auto& other){
        return &other!=chosen&&vehicle(other.kind)&&other.score>=.40&&overlap(other.box,chosen->box)>=.25;
    })) chosen=nullptr;
    if(!chosen) {vehicle_recovery_.reset();vehicle_hits_=0;return std::nullopt;}
    vehicle_hits_=overlap(chosen->box,vehicle_recovery_)>=.55?vehicle_hits_+1:1;
    vehicle_recovery_=chosen->box;
    return vehicle_hits_>=3?confirm(bgr,*chosen,now,true):std::nullopt;
}

std::optional<IdentityObservation> IdentityTrack::update(const cv::Mat& bgr,
    std::vector<IdentityObservation> detections,double now) {
    if(!confirmed_||!std::isfinite(now)||now<=last_sample_) return std::nullopt;
    last_sample_=now;
    const auto selected=*confirmed_;
    const bool is_vehicle=vehicle(selected.kind);
    const auto expiry=now-confirmed_at_;
    if(is_vehicle) deduplicate_vehicles(detections,selected.kind);
    if(expiry>(selected.kind==IdentityKind::Person?1.4:.75)) {
        if(is_vehicle&&searching_&&vehicle_prediction_&&expiry<=2.2)
            return bridge_vehicle(bgr,rgb_image(bgr),detections,now);
        if(is_vehicle) vehicle_prediction_.reset();
        searching_=true;
        auto recovered=recovery_.observe(bgr,selected.kind,reference_,detections);
        return recovered.observation?confirm(bgr,*recovered.observation,now,true):std::nullopt;
    }

    const auto rgb=rgb_image(bgr);
    const auto prediction=searching_?std::nullopt:clip_box(predictor_.track(rgb),rgb);
    if(is_vehicle) {
        if(searching_&&vehicle_prediction_) advance_vehicle(rgb,now);
        else if(!searching_) {vehicle_prediction_=prediction;vehicle_at_=now;}
    }
    auto prior=selected.box;
    const double horizon=std::min(.45,expiry);
    prior.x+=velocity_.x*horizon;
    prior.y+=velocity_.y*horizon;
    const auto people=std::count_if(detections.begin(),detections.end(),[](const auto& d){
        return d.kind==IdentityKind::Person;
    });
    struct Match {
        const IdentityObservation* target;
        cv::Mat signature;
        double visual,distance,agreement,anchor,cost;
    };
    std::vector<Match> ranked,fast;
    std::vector<cv::Rect2d> crowd;
    std::set<const IdentityObservation*> uav_continuity;
    int matching_class=0;
    for(const auto& d:detections) {
        if(d.kind!=selected.kind&&!(is_vehicle&&vehicle(d.kind))) continue;
        ++matching_class;
        const auto offset=center(d.box)-center(prior);
        const double distance=std::hypot(offset.x/std::max(26.,selected.box.width*.85),
                                         offset.y/std::max(26.,selected.box.height*.55));
        if(d.kind==IdentityKind::Person&&distance<=1.35) crowd.push_back(d.box);
        const bool outside=distance>1.35;
        const double agreement=overlap(d.box,prediction);
        const auto extent=std::max({selected.box.width,selected.box.height,d.box.width,d.box.height});
        if(outside&&!(d.kind==IdentityKind::Uav&&extent<=64&&expiry<=.45&&distance<=2&&agreement>=.50&&d.score>=.45))
            continue;
        const double w=std::log(d.box.width/selected.box.width),h=std::log(d.box.height/selected.box.height);
        const double aspect=std::abs(w-h);
        if(aspect>.54||std::abs(w+h)>1.2) continue;
        if(is_vehicle&&d.kind!=selected.kind&&(d.score<.35||
            overlap(d.box,searching_?vehicle_prediction_:prediction)<(searching_?.78:.60))) continue;
        auto signature=appearance_histogram(bgr,d.box,appearance(d.kind));
        const double anchor=cv::compareHist(reference_.front().signature,signature,cv::HISTCMP_BHATTACHARYYA);
        const double recent=cv::compareHist(recent_,signature,cv::HISTCMP_BHATTACHARYYA);
        const double visual=std::min(anchor,recent);
        if(anchor>.70||visual>(searching_?.49:.56)) {
            const bool person=d.kind==IdentityKind::Person&&people==1&&!searching_&&verified_count_>=3&&
                now-verified_at_<=.36&&visual<=.79&&agreement>=.65&&d.score>=.65&&overlap(d.box,selected.box)>=.75;
            const bool uav=d.kind==IdentityKind::Uav&&!searching_&&expiry<=.45&&
                anchor<=.70&&visual<=.70&&extent<=80&&
                std::min({selected.box.width,selected.box.height,d.box.width,d.box.height})>=4&&
                distance<=2&&prediction&&agreement>=.30&&
                cv::norm(center(d.box)-center(*prediction))<=.25*std::max(d.box.width,d.box.height)&&
                (overlap(d.box,selected.box)>=.40||d.score>=.45)&&d.score>=.06&&aspect<=.32&&
                std::abs(w+h)<=.70&&std::count_if(detections.begin(),detections.end(),[&](const auto& other){
                    return other.kind==IdentityKind::Uav&&overlap(other.box,prediction)>=.30;
                })==1;
            if(uav) uav_continuity.insert(&d);
            if(!person&&!uav) continue;
        }
        if(outside) {
            if(((anchor<=.38&&recent<=.38)||uav_continuity.count(&d))&&aspect<=.32)
                fast.push_back({&d,signature,visual,distance,agreement,0,0});
            continue;
        }
        const double cost=.44*distance+.43*visual+.18*(1-overlap(d.box,prior))+
                          .08*aspect-.044*agreement-.015*d.score;
        ranked.push_back({&d,signature,visual,distance,agreement,anchor,cost});
    }

    for(std::size_t i=0;i<crowd.size();++i)
        for(std::size_t j=i+1;j<crowd.size();++j)
            if(overlap(crowd[i],crowd[j])>=.12) crowd_at_=now;
    const bool crowded=now-crowd_at_<=.42;
    std::stable_sort(ranked.begin(),ranked.end(),[](const Match& a,const Match& b){return a.cost<b.cost;});
    const bool conflict=!ranked.empty()&&!fast.empty();
    const bool fast_verified=ranked.empty()&&fast.size()==1;
    if(fast_verified) ranked.push_back(fast.front());
    if(!ranked.empty()) {
        const auto& m=ranked.front();
        const auto& verified=*m.target;
        const bool ambiguous=crowded&&(m.anchor>.48||(searching_&&overlap(verified.box,prior)<.35)||
            std::any_of(ranked.begin()+1,ranked.end(),[&](const auto& other){return other.anchor-m.anchor<.13;}));
        if(!conflict&&!ambiguous&&(ranked.size()==1||ranked[1].cost-m.cost>=.105)) {
            if(!prediction||m.agreement<.30) predictor_.initialize(rgb,verified.box);
            if(expiry>=.04) velocity_=.55*velocity_+.45*(center(verified.box)-center(selected.box))/expiry;
            if(m.anchor<=.70&&m.visual<=.56){verified_at_=now;++verified_count_;}
            if(!searching_&&!crowded&&m.anchor<=.70&&m.visual<.35&&m.distance<.70)
                recent_=.88*recent_+.12*m.signature;
            const bool save_person=selected.kind==IdentityKind::Person&&people==1&&!searching_&&!crowded&&
                verified_count_>=3&&expiry<=.35&&m.anchor<=.45&&m.visual<.30&&m.agreement>=.65&&
                m.distance<.70&&overlap(verified.box,selected.box)>=.65&&verified.score>=.65&&now-last_view_>=.6;
            const bool save_uav=selected.kind==IdentityKind::Uav&&!searching_&&!fast_verified&&uav_continuity.empty()&&
                matching_class==1&&expiry<=.35&&verified_count_>=3&&m.agreement>=.55&&m.distance<.75&&
                verified.score>=.60&&now-last_view_>=.8;
            if(save_person||save_uav) {
                auto texture=target_texture(bgr,verified.box,appearance(selected.kind),*orb_);
                if(compare_texture(reference_.front().texture,texture).accepted) {
                    if(reference_.size()==5) reference_.erase(reference_.begin()+1);
                    reference_.push_back({m.signature.clone(),std::move(texture)});
                }
                last_view_=now;
            }
            return confirm(bgr,verified,now,false);
        }
    }
    searching_=true;
    if(matching_class==0&&selected.kind==IdentityKind::Uav&&expiry<=.45&&prediction)
        searching_=false; // keep predictor private until a detector confirms it
    return std::nullopt;
}
}  // namespace udta
