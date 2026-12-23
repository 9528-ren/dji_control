#pragma once

#include "image_follow.h"
#include "psdk_horizontal_control.h"

#include <string>

namespace udta {

struct FollowObservation {
    std::string track_id;
    const FollowBox* box = nullptr;
    std::int64_t link_received_ms = 0;
    std::int64_t non_person_confirmed_ms = 0;
};

struct FollowInterlocks {
    // The host derives these from the same inputs as MannequinFlight:
    // connection, navigation, home, battery/failsafe, height, sticks, and mode.
    bool navigation_ready = false;
    bool airborne = false;
    bool position_mode = false;
    bool gimbal_ready = false;
    double yaw_deg = 0;
    double pitch_deg = 0;
};

enum class FollowStatus {
    Idle, WaitingForAuthority, Active, HandingBack, AuthorityLost,
    InterlockFailed, TargetChanged, TargetExpired, TargetStop, SdkError
};

// The caller runs this on the flight worker. Selection and confirmation stay
// at the operator interface. A single call to authorize() represents explicit
// confirmation for that selected identity and authority event generation.
class FollowTask {
public:
    explicit FollowTask(PsdkHorizontalControl& flight) : flight_(flight) {}

    FollowStatus authorize(std::int64_t now_ms, PsdkHorizontalControl::Generation generation,
                           const std::string& selected_id, const FollowObservation& observation,
                           const FollowInterlocks& interlocks);
    FollowStatus update(std::int64_t now_ms, const FollowObservation& observation,
                        const FollowInterlocks& interlocks);
    FollowStatus stop();

private:
    FollowStatus exit(FollowStatus reason);

    PsdkHorizontalControl& flight_;
    std::optional<ImageFollow> mission_;
    std::string track_id_;
    std::int64_t authorization_started_ms_ = 0;
    bool active_ = false;
    bool handing_back_ = false;
    bool follows_person_ = false;
};
}  // namespace udta
