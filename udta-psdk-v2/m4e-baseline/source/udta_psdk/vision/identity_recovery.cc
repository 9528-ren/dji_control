#include "identity_recovery.h"

#include <opencv2/imgproc.hpp>
#include <algorithm>

namespace udta {
namespace {

bool vehicle(IdentityKind kind) {
    return kind == IdentityKind::Car || kind == IdentityKind::Truck || kind == IdentityKind::Bus;
}

bool same_group(IdentityKind a, IdentityKind b) {
    return a == b || (vehicle(a) && vehicle(b));
}

AppearanceKind appearance_kind(IdentityKind kind) {
    if (kind == IdentityKind::Uav) return AppearanceKind::Uav;
    if (kind == IdentityKind::Person) return AppearanceKind::Person;
    return AppearanceKind::Vehicle;
}

double iou(cv::Rect2d a, cv::Rect2d b) {
    const auto overlap = (a & b).area();
    return overlap / std::max(1e-9, a.area() + b.area() - overlap);
}

}  // namespace

void IdentityRecovery::reset() noexcept {
    previous_.reset();
    hits_ = 0;
}

Recovery IdentityRecovery::observe(const cv::Mat& bgr, IdentityKind selected_kind,
                                    const std::vector<IdentityReference>& references,
                                    const std::vector<IdentityObservation>& observations) {
    const IdentityObservation* unique = nullptr;
    for (const auto& candidate : observations) {
        if (!(candidate.score >= .35) || !same_group(selected_kind, candidate.kind)) continue;

        const auto appearance = appearance_kind(candidate.kind);
        const auto signature = appearance_histogram(bgr, candidate.box, appearance);
        std::optional<Texture> texture;
        bool matched = false;
        for (const auto& reference : references) {
            const double distance = cv::compareHist(reference.signature, signature,
                                                     cv::HISTCMP_BHATTACHARYYA);
            if (!(distance <= (candidate.kind == IdentityKind::Uav ? .50 : .30))) continue;
            if (!texture) texture = target_texture(bgr, candidate.box, appearance, *orb_);
            const auto evidence = compare_texture(reference.texture, *texture);
            if (evidence.accepted &&
                (candidate.kind != IdentityKind::Uav || distance <= .30 || evidence.inliers >= 12)) {
                matched = true;
                break;
            }
        }
        if (!matched) continue;
        if (unique) {
            reset();
            return {RecoveryState::Ambiguous, std::nullopt};
        }
        unique = &candidate;
    }

    if (!unique) {
        reset();
        return {RecoveryState::Searching, std::nullopt};
    }
    hits_ = previous_ && iou(*previous_, unique->box) >= .25 ? hits_ + 1 : 1;
    previous_ = unique->box;
    if (hits_ < 3) return {RecoveryState::WaitingForConfirmation, std::nullopt};

    IdentityObservation recovered{selected_kind, unique->box, unique->score};
    for (const auto& observation : observations) {
        if (same_group(selected_kind, observation.kind) && iou(observation.box, recovered.box) >= .99)
            recovered.score = std::max(recovered.score, observation.score);
    }
    reset();
    return {RecoveryState::Recovered, recovered};
}
}  // namespace udta
