#pragma once

#include <atomic>
#include <cstdint>

#include <dji_flight_controller.h>

namespace udta {

// Tag asynchronous requests with a generation. A stop invalidates even a
// request whose SDK acknowledgement arrives after the operator takes over.
class TakeoverLatch {
public:
    using Generation = std::uint64_t;

    Generation generation() const noexcept {
        return generation_.load();
    }

    void stop() noexcept {
        generation_.fetch_add(1);
    }

    void observe(T_DjiFlightControllerJoystickCtrlAuthorityEventInfo event) noexcept {
        if (event.curJoystickCtrlAuthority != DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK
            || event.joystickCtrlAuthoritySwitchEvent != DJI_FLIGHT_CONTROLLER_OSDK_GET_JOYSTICK_CTRL_AUTH_EVENT) {
            stop();
        }
    }

    bool cancelled(Generation request) const noexcept {
        return request != generation();
    }

private:
    std::atomic<Generation> generation_{0};
};

}  // namespace udta
