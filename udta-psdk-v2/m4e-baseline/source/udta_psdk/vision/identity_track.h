#pragma once
#include "identity_recovery.h"
#include "letrack.h"

namespace udta {

class IdentityTrack {
public:
    explicit IdentityTrack(TrackPredictor& predictor) : predictor_(predictor) {}

    void select(const cv::Mat& bgr, IdentityObservation seed, double seconds);
    void clear();
    std::optional<IdentityObservation> update(const cv::Mat& bgr,
                                               std::vector<IdentityObservation> detections,
                                               double seconds);
    bool selected() const { return confirmed_.has_value(); }
    bool searching() const { return searching_; }
    const std::optional<IdentityObservation>& last_confirmed() const { return confirmed_; }
    double confirmed_at() const { return confirmed_at_; }

private:
    std::optional<IdentityObservation> confirm(const cv::Mat& bgr, IdentityObservation chosen,
                                                double now, bool reinitialize);
    std::optional<cv::Rect2d> advance_vehicle(const cv::Mat& rgb, double now);
    std::optional<IdentityObservation> bridge_vehicle(const cv::Mat& bgr, const cv::Mat& rgb,
        const std::vector<IdentityObservation>& detections, double now);
    TrackPredictor& predictor_;
    cv::Ptr<cv::ORB> orb_ = cv::ORB::create(180,1.2f,8,8,0,2,cv::ORB::HARRIS_SCORE,15,12);
    IdentityRecovery recovery_;
    std::optional<IdentityObservation> confirmed_;
    std::vector<IdentityReference> reference_;
    cv::Mat recent_, vehicle_chroma_;
    std::optional<cv::Rect2d> vehicle_prediction_, vehicle_recovery_;
    cv::Point2d velocity_;
    double confirmed_at_=0,last_sample_=0,verified_at_=0,last_view_=0,vehicle_at_=0;
    double crowd_at_=-1e9;
    int verified_count_=0,vehicle_hits_=0;
    bool searching_=false;
};

}  // namespace udta
