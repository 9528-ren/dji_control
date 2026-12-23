#pragma once

#include "takeover_latch.h"

#include <cmath>
#include <limits>
#include <mutex>

namespace udta {

struct JoystickApi {
    decltype(&DjiFlightController_SetJoystickMode) set_mode;
    decltype(&DjiFlightController_ObtainJoystickCtrlAuthority) obtain;
    decltype(&DjiFlightController_ReleaseJoystickCtrlAuthority) release;
    decltype(&DjiFlightController_ExecuteJoystickAction) execute;
};

inline JoystickApi dji_joystick_api() {
    return {DjiFlightController_SetJoystickMode,
            DjiFlightController_ObtainJoystickCtrlAuthority,
            DjiFlightController_ReleaseJoystickCtrlAuthority,
            DjiFlightController_ExecuteJoystickAction};
}

// Run all operations except observe() on the flight task's worker. The host
// owns the DJI callback and forwards each event, including the initial owner
// snapshot once verified. The host also owns takeoff and telemetry checks.
class PsdkHorizontalControl {
public:
    enum class Result { Accepted, Rejected, SdkError };
    using Generation = TakeoverLatch::Generation;

    explicit PsdkHorizontalControl(JoystickApi api) : api_(api) {}

    void observe(T_DjiFlightControllerJoystickCtrlAuthorityEventInfo event) {
        const std::lock_guard<std::mutex> lock(mutex_);
        owner_ = event.curJoystickCtrlAuthority;
        ownership_observed_ = true;
        latch_.observe(event);
        if (owner_ == DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK &&
            event.joystickCtrlAuthoritySwitchEvent ==
                DJI_FLIGHT_CONTROLLER_OSDK_GET_JOYSTICK_CTRL_AUTH_EVENT) {
            sdk_grant_ = true;
            reached_psdk_ = pending_;
        } else {
            sdk_grant_ = false;
        }
    }

    void seed_rc_owner() {
        const std::lock_guard<std::mutex> lock(mutex_);
        if (!ownership_observed_) {
            owner_ = DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC;
            ownership_observed_ = true;
        }
    }

    Generation selection_generation() {
        const std::lock_guard<std::mutex> lock(mutex_);
        return latch_.generation();
    }

    // Call only from the worker after the pilot explicitly authorizes the
    // current target and the original preflight checks pass.
    Result request(Generation selection) {
        {
            const std::lock_guard<std::mutex> lock(mutex_);
            if (!ownership_observed_ || owner_ != DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC ||
                pending_ || latch_.cancelled(selection)) {
                return Result::Rejected;
            }
            sdk_grant_ = false;
            sdk_accepted_ = false;
            pending_ = true;
            requested_generation_ = selection;
        }

        api_.set_mode({DJI_FLIGHT_CONTROLLER_HORIZONTAL_VELOCITY_CONTROL_MODE,
                       DJI_FLIGHT_CONTROLLER_VERTICAL_VELOCITY_CONTROL_MODE,
                       DJI_FLIGHT_CONTROLLER_YAW_ANGLE_RATE_CONTROL_MODE,
                       DJI_FLIGHT_CONTROLLER_HORIZONTAL_GROUND_COORDINATE,
                       DJI_FLIGHT_CONTROLLER_STABLE_CONTROL_MODE_ENABLE});

        {
            const std::lock_guard<std::mutex> lock(mutex_);
            if (latch_.cancelled(requested_generation_)) {
                pending_ = false;
                return Result::Rejected;
            }
        }
        const bool accepted = api_.obtain() == 0;
        const std::lock_guard<std::mutex> lock(mutex_);
        sdk_accepted_ = accepted;
        if (!accepted) {
            latch_.stop();
            return Result::SdkError;
        }
        return latch_.cancelled(selection) ? Result::Rejected : Result::Accepted;
    }

    bool pending() {
        const std::lock_guard<std::mutex> lock(mutex_);
        return pending_;
    }

    bool cancelled() {
        const std::lock_guard<std::mutex> lock(mutex_);
        return pending_ && latch_.cancelled(requested_generation_);
    }

    bool ready() {
        const std::lock_guard<std::mutex> lock(mutex_);
        return pending_ && sdk_accepted_ && sdk_grant_ &&
               owner_ == DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK &&
               !latch_.cancelled(requested_generation_);
    }

    Result send(double north_mps, double east_mps) {
        const double float_limit = std::numeric_limits<float>::max();
        if (!std::isfinite(north_mps) || !std::isfinite(east_mps) ||
            std::abs(north_mps) > float_limit || std::abs(east_mps) > float_limit) {
            return Result::Rejected;
        }
        if (!ready()) {
            return Result::Rejected;
        }
        return api_.execute({static_cast<float>(north_mps), static_cast<float>(east_mps), 0, 0}) == 0
                   ? Result::Accepted : Result::SdkError;
    }

    Result stop() {
        {
            const std::lock_guard<std::mutex> lock(mutex_);
            latch_.stop();
        }
        return service_cancelled_request();
    }

    // The host continues servicing a cancelled request until it sees a
    // handover after release, or resets it with the aircraft connection.
    // This handles a DJI grant arriving after the pilot has already stopped.
    Result service_cancelled_request() {
        bool should_send_zero = false;
        {
            const std::lock_guard<std::mutex> lock(mutex_);
            if (!pending_ || release_accepted_ || !latch_.cancelled(requested_generation_) ||
                owner_ != DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK) {
                return Result::Rejected;
            }
            should_send_zero = sdk_grant_;
        }
        const bool zero_sent = !should_send_zero || api_.execute({0, 0, 0, 0}) == 0;
        const bool released = api_.release() == 0;
        {
            const std::lock_guard<std::mutex> lock(mutex_);
            release_accepted_ = release_accepted_ || released;
        }
        return zero_sent && released ? Result::Accepted : Result::SdkError;
    }

    // The callback must have observed the SDK hand control to another owner.
    bool close_after_handover() {
        const std::lock_guard<std::mutex> lock(mutex_);
        if (!pending_ || !latch_.cancelled(requested_generation_) ||
            owner_ == DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK ||
            !(release_accepted_ || reached_psdk_)) {
            return false;
        }
        pending_ = sdk_accepted_ = sdk_grant_ = release_accepted_ = reached_psdk_ = false;
        return true;
    }

private:
    JoystickApi api_;
    std::mutex mutex_;
    TakeoverLatch latch_;
    Generation requested_generation_ = 0;
    E_DjiFlightControllerJoystickCtrlAuthority owner_ = DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC;
    bool ownership_observed_ = false;
    bool pending_ = false;
    bool sdk_accepted_ = false;
    bool sdk_grant_ = false;
    bool release_accepted_ = false;
    bool reached_psdk_ = false;
};

}  // namespace udta
