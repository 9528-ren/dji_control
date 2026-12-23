#include "follow_task.h"

#include <cmath>

namespace udta {
namespace {
using ApiResult = PsdkHorizontalControl::Result;

bool fresh(std::int64_t now_ms, std::int64_t then_ms, std::int64_t limit_ms) {
    return then_ms > 0 && now_ms >= then_ms && now_ms - then_ms <= limit_ms;
}

bool gimbal_ready(const FollowInterlocks& checks) {
    return checks.gimbal_ready && std::isfinite(checks.yaw_deg) && std::isfinite(checks.pitch_deg);
}
}  // namespace

FollowStatus FollowTask::authorize(std::int64_t now_ms, PsdkHorizontalControl::Generation generation,
                                   const std::string& selected_id, const FollowObservation& observation,
                                   const FollowInterlocks& checks) {
    if (mission_ || handing_back_ || !checks.navigation_ready || !checks.airborne ||
        !checks.position_mode || !gimbal_ready(checks) || checks.pitch_deg <= -87 ||
        !fresh(now_ms, observation.link_received_ms, 1100)) {
        return FollowStatus::InterlockFailed;
    }
    if (selected_id.empty() || selected_id != observation.track_id) {
        return FollowStatus::TargetChanged;
    }
    if (!observation.box || !fresh(now_ms, observation.box->observed_ms, 450)) {
        return FollowStatus::TargetExpired;
    }

    ImageFollow candidate(now_ms, *observation.box);
    if (candidate.termination(observation.box, checks.pitch_deg) != FollowStop::None) {
        return FollowStatus::TargetStop;
    }
    const auto result = flight_.request(generation);
    if (result != ApiResult::Accepted) {
        handing_back_ = flight_.pending();
        return exit(result == ApiResult::SdkError ? FollowStatus::SdkError : FollowStatus::AuthorityLost);
    }
    mission_.emplace(candidate);
    track_id_ = selected_id;
    authorization_started_ms_ = now_ms;
    follows_person_ = observation.box->kind == TargetKind::Person;
    return FollowStatus::WaitingForAuthority;
}

FollowStatus FollowTask::update(std::int64_t now_ms, const FollowObservation& observation,
                                const FollowInterlocks& checks) {
    if (handing_back_) {
        const auto result = flight_.service_cancelled_request();
        handing_back_ = !flight_.close_after_handover();
        if (result == ApiResult::SdkError) {
            return FollowStatus::SdkError;
        }
        return handing_back_ ? FollowStatus::HandingBack : FollowStatus::Idle;
    }
    if (!mission_) {
        return FollowStatus::Idle;
    }
    if (!checks.navigation_ready || !checks.airborne || !checks.position_mode) {
        return exit(FollowStatus::InterlockFailed);
    }
    if (!observation.track_id.empty() && observation.track_id != track_id_) {
        return exit(FollowStatus::TargetChanged);
    }

    const auto* box = observation.track_id == track_id_ ? observation.box : nullptr;
    if (box && fresh(now_ms, box->observed_ms, 450) &&
        mission_->termination(box, checks.pitch_deg) != FollowStop::None) {
        return exit(FollowStatus::TargetStop);
    }
    if (!flight_.ready()) {
        if (active_ || flight_.cancelled() || !fresh(now_ms, authorization_started_ms_, 2799)) {
            return exit(FollowStatus::AuthorityLost);
        }
        return FollowStatus::WaitingForAuthority;
    }
    active_ = true;
    if (!fresh(now_ms, observation.link_received_ms, 1100) ||
        (!follows_person_ && !fresh(now_ms, observation.non_person_confirmed_ms, 1800))) {
        return exit(FollowStatus::TargetExpired);
    }
    if (!gimbal_ready(checks)) {
        return exit(FollowStatus::InterlockFailed);
    }
    if (mission_->termination(box, checks.pitch_deg) != FollowStop::None) {
        return exit(FollowStatus::TargetStop);
    }
    const auto speed = mission_->update(now_ms, box, checks.yaw_deg, checks.pitch_deg);
    switch (flight_.send(speed.north, speed.east)) {
    case ApiResult::Accepted: return FollowStatus::Active;
    case ApiResult::Rejected: return exit(FollowStatus::AuthorityLost);
    case ApiResult::SdkError: return exit(FollowStatus::SdkError);
    }
    return exit(FollowStatus::SdkError);
}

FollowStatus FollowTask::exit(FollowStatus reason) {
    mission_.reset();
    track_id_.clear();
    active_ = false;
    handing_back_ = flight_.pending();
    if (handing_back_ && flight_.stop() == ApiResult::SdkError) {
        return FollowStatus::SdkError;
    }
    return reason;
}

FollowStatus FollowTask::stop() {
    return flight_.pending() ? exit(FollowStatus::HandingBack) : FollowStatus::Idle;
}

}  // namespace udta
