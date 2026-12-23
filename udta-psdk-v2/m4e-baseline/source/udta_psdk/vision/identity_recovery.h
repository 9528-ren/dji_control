#pragma once

#include "appearance.h"

#include <optional>

namespace udta {

enum class IdentityKind { Person, Car, Truck, Bus, Uav };

struct IdentityObservation {
    IdentityKind kind;
    cv::Rect2d box;
    double score;
};

struct IdentityReference {
    cv::Mat signature;
    Texture texture;
};

enum class RecoveryState { Searching, Ambiguous, WaitingForConfirmation, Recovered };

struct Recovery {
    RecoveryState state;
    std::optional<IdentityObservation> observation;
};

// Mirrors the original reacquisition rule for an already selected identity.
// The original reference and approved appearance views are immutable here.
class IdentityRecovery {
public:
    Recovery observe(const cv::Mat& bgr, IdentityKind selected_kind,
                     const std::vector<IdentityReference>& references,
                     const std::vector<IdentityObservation>& observations);
    void reset() noexcept;

private:
    cv::Ptr<cv::ORB> orb_ = cv::ORB::create(180, 1.2f, 8, 8, 0, 2, cv::ORB::HARRIS_SCORE, 15, 12);
    std::optional<cv::Rect2d> previous_;
    int hits_ = 0;
};

}  // namespace udta
