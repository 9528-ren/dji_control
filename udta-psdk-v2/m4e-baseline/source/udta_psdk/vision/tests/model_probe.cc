#include "detector.h"
#include "letrack.h"
#include "appearance.h"
#include "uav_verification.h"
#include "uav_search.h"
#include "identity_recovery.h"
#include "identity_track.h"
#include <algorithm>
#include <stdexcept>
#include <iostream>
#include <iomanip>
int main(int argc,char** argv) {
    if(argc!=8) return 2;
    udta::LeTrack tracker(argv[1],argv[2]);
    udta::Detector coco(argv[3],udta::DetectorSource::Coco);
    udta::Detector uav(argv[4],udta::DetectorSource::UavProposal);
    udta::UavVerification verifier(argv[5]);
    udta::UavSearch r3(argv[6],argv[7]);
    cv::Mat image(240,320,CV_8UC3);
    std::cout<<std::setprecision(14);
    for(int frame=0;frame<10;++frame) {
        for(int y=0;y<image.rows;++y) for(int x=0;x<image.cols;++x)
            image.at<cv::Vec3b>(y,x)={static_cast<unsigned char>((x+frame)*7+y),static_cast<unsigned char>(x+y*11+frame),static_cast<unsigned char>(x*y+frame)};
        if(frame==0 || frame==5) {tracker.initialize(image,frame==0?cv::Rect2d(100,80,47,36):cv::Rect2d(8,6,37,32));continue;}
        auto result=tracker.track(image);
        std::cout<<"T "<<result.x<<" "<<result.y<<" "<<result.width<<" "<<result.height<<"\n";
        if(frame!=1) continue;
        auto features=cv::ORB::create(180,1.2f,8,8,0,2,cv::ORB::HARRIS_SCORE,15,12);
        const cv::Rect2d roi(40,50,120,120);
        const auto texture=udta::target_texture(image,roi,udta::AppearanceKind::Uav,*features);
        if (!udta::compare_texture(texture,texture).accepted)
            throw std::runtime_error("Identity self-match failed");
        const auto hist=udta::appearance_histogram(image,roi,udta::AppearanceKind::Person);
        if (std::abs(cv::sum(hist)[0]-1)>1e-5)
            throw std::runtime_error("Histogram normalization failed");
        udta::IdentityRecovery reacquisition;
        const std::vector<udta::IdentityReference> references{
            {udta::appearance_histogram(image,roi,udta::AppearanceKind::Uav),texture}};
        const udta::IdentityObservation candidate{udta::IdentityKind::Uav,roi,.8};
        using RecoveryState=udta::RecoveryState;
        if (reacquisition.observe(image,candidate.kind,references,{candidate,candidate}).state!=RecoveryState::Ambiguous ||
            reacquisition.observe(image,candidate.kind,references,{candidate}).state!=RecoveryState::WaitingForConfirmation ||
            reacquisition.observe(image,candidate.kind,references,{candidate}).state!=RecoveryState::WaitingForConfirmation ||
            reacquisition.observe(image,candidate.kind,references,{candidate}).state!=RecoveryState::Recovered)
            throw std::runtime_error("Identity reacquisition accepted ambiguity or skipped confirmation");
        std::vector<udta::Detection> proposals;
        for(int i=0;i<5;++i) proposals.push_back({{40.+20*i,50,24,24},.9f-i*.1f,0});
        const auto checked=verifier.verify(image,{0,0,image.cols,image.rows},proposals);
        if (checked.size()!=5 || !checked[0].checked || !checked[3].checked ||
            checked[4].checked || checked[4].verified)
            throw std::runtime_error("UAV verification budget regression");
        const cv::Rect content(0,0,image.cols,image.rows);
        for(const auto& candidates:{r3.scan(image,content),r3.scan_selected(image,content,{90,50,45,38})}) {
            std::cout<<"R "<<candidates.size()<<"\n";
            for(const auto& item:candidates)
                std::cout<<item.box.x<<" "<<item.box.y<<" "<<item.box.br().x<<" "<<item.box.br().y<<" "<<item.confidence<<"\n";
        }
        for(auto* detector:{&coco,&uav}) {
            const auto boxes=detector->detect(image);
            std::cout<<"D "<<boxes.size()<<"\n";
            for(const auto& box:boxes) std::cout<<box.class_id<<" "<<box.confidence<<" "<<box.box.x<<" "<<box.box.y<<" "<<box.box.width<<" "<<box.box.height<<"\n";
        }
    }
    udta::IdentityTrack association(tracker);
    const udta::IdentityObservation selected{udta::IdentityKind::Person,{40,50,120,120},.9};
    association.select(image,selected,1.);
    if (!association.update(image,{selected},1.1))
        throw std::runtime_error("The selected observation failed continuous association");
    if (association.update(image,{},1.2))
        throw std::runtime_error("An unconfirmed prediction was published");
    if (association.update(image,{selected,selected},2.7))
        throw std::runtime_error("An ambiguous reacquisition was published");
    if (association.update(image,{selected},2.8) ||
        association.update(image,{selected},2.9) ||
        !association.update(image,{selected},3.0))
        throw std::runtime_error("Reacquisition did not require three distinct confirmations");

}
