#pragma once

#include "follow_task.h"

#include <dji_fc_subscription.h>

#include <chrono>
#include <mutex>
#include <optional>

namespace udta {

// An operator status snapshot received on the same live connection as the
// pilot commands. The flags come from the original MSDK FlightController keys.
struct OperatorInterlocks {
    bool gps_valid = false;
    bool low_battery_known_clear = false;
    bool failsafe_known_clear = false;
    bool position_mode = false;
};

class PsdkFlightRuntime {
public:
    using Selection = std::uint64_t;

    PsdkFlightRuntime() = default;
    ~PsdkFlightRuntime();
    PsdkFlightRuntime(const PsdkFlightRuntime&) = delete;
    PsdkFlightRuntime& operator=(const PsdkFlightRuntime&) = delete;

    // Call after the payload's DJI Core startup, on the flight worker. This
    // standalone adapter owns the flight-control and subscription modules.
    T_DjiReturnCode start(T_DjiFlightControllerRidInfo rid,
                         E_DjiFcSubscriptionTopic gimbal_topic);
    T_DjiReturnCode close();

    // Call from the serialized flight worker. Observation timestamps and
    // monotonic_ms() use the same companion clock. The frame source owns the
    // lifetime of its observation throughout each call.
    static std::int64_t monotonic_ms();
    void operator_status(OperatorInterlocks status);
    std::optional<Selection> select(const FollowObservation& observation);
    FollowStatus authorize(Selection selection, const FollowObservation& latest);
    FollowStatus update(const FollowObservation& latest);
    FollowStatus stop();

private:
    template<typename T>
    struct Sample {
        T data{};
        std::int64_t received_ms = 0;
        bool fresh(std::int64_t now) const noexcept {
            return received_ms > 0 && now >= received_ms && now - received_ms <= 1400;
        }
    };
    struct Snapshot {
        Sample<T_DjiFcSubscriptionFlightStatus> flight;
        Sample<T_DjiFcSubscriptionPositionFused> position;
        Sample<T_DjiFcSubscriptionHeightRelative> height;
        Sample<T_DjiFcSubscriptionHomePointSetStatus> home;
        Sample<T_DjiFcSubscriptionRCWithFlagData> rc;
        Sample<T_DjiFcSubscriptionGimbalAngles> gimbal;
        Sample<T_DjiFcSubscriptionControlDevice> owner;
    };
    template<typename T, Sample<T> Snapshot::*Member>
    static T_DjiReturnCode receive(const std::uint8_t*, std::uint16_t, const T_DjiDataTimestamp*);
    static T_DjiReturnCode authority_event(T_DjiFlightControllerJoystickCtrlAuthorityEventInfo);
    FollowInterlocks interlocks(std::int64_t now) const;
    bool rc_owns_control(std::int64_t now) const;
    void stop_callbacks();

    static std::mutex callbacks_mutex_;
    static PsdkFlightRuntime* callback_target_;
    Snapshot snapshot_{};
    Sample<OperatorInterlocks> operator_{};
    PsdkHorizontalControl control_{dji_joystick_api()};
    FollowTask task_{control_};
    bool fc_initialized_ = false;
    bool subscription_initialized_ = false;
    bool running_ = false;
    bool retired_ = false;

    struct SelectedProfile {
        TargetKind kind;
        bool zoom;
        int stop_percent;
    };
    std::string selected_id_;
    std::optional<SelectedProfile> selected_profile_;
    Selection selection_ = 0;
    PsdkHorizontalControl::Generation selected_generation_ = 0;
};
}  // namespace udta
