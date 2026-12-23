#include "psdk_horizontal_control.h"

#include <dji_core.h>
#include <dji_version.h>
#include <iostream>

// Resolve actual archive symbols at link time. The local probe only injects
// synthetic events, so it needs neither an aircraft nor application credentials.
namespace {
auto* volatile core_init = &DjiCore_Init;
auto* volatile register_callback = &DjiFlightController_RegJoystickCtrlAuthorityEventCallback;
udta::TakeoverLatch latch;

T_DjiReturnCode observe(T_DjiFlightControllerJoystickCtrlAuthorityEventInfo event) {
    latch.observe(event);
    return 0;
}
}  // namespace

int main() {
    const volatile auto native_api = udta::dji_joystick_api();
    if (!core_init || !register_callback || !native_api.execute ||
        !native_api.obtain || !native_api.release || !native_api.set_mode) {
        return 1;
    }
    JoystickCtrlAuthorityEventCbFunc callback = observe;
    using Event = T_DjiFlightControllerJoystickCtrlAuthorityEventInfo;
    const Event late_ack{
        DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK,
        DJI_FLIGHT_CONTROLLER_OSDK_GET_JOYSTICK_CTRL_AUTH_EVENT
    };
    const Event interruptions[] = {
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
         DJI_FLIGHT_CONTROLLER_RC_PAUSE_GET_JOYSTICK_CTRL_AUTH_EVENT},
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
         DJI_FLIGHT_CONTROLLER_RC_SWITCH_MODE_GET_JOYSTICK_CTRL_AUTH_EVENT},
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
         DJI_FLIGHT_CONTROLLER_RC_LOST_GET_JOYSTICK_CTRL_AUTH_EVENT},
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
         DJI_FLIGHT_CONTROLLER_RC_REQUEST_GO_HOME_GET_JOYSTICK_CTRL_AUTH_EVENT},
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
         DJI_FLIGHT_CONTROLLER_LOW_BATTERY_LANDING_RESET_JOYSTICK_CTRL_AUTH_EVENT},
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_INTERNAL,
         DJI_FLIGHT_CONTROLLER_INTERNAL_GET_JOYSTICK_CTRL_AUTH_EVENT},
        {DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_MSDK,
         DJI_FLIGHT_CONTROLLER_MSDK_GET_JOYSTICK_CTRL_AUTH_EVENT}
    };
    for (const auto event : interruptions) {
        const auto pending = latch.generation();
        callback(late_ack);
        if (latch.cancelled(pending)) {
            return 2;
        }
        callback(event);
        if (!latch.cancelled(pending)) {
            return 3;
        }
        callback(late_ack);
        if (!latch.cancelled(pending)) {
            return 4;
        }
    }
    const auto pending = latch.generation();
    latch.stop();
    callback(late_ack);
    if (!latch.cancelled(pending)) {
        return 5;
    }
    std::cout << "PSDK " << DJI_VERSION_MAJOR << '.' << DJI_VERSION_MINOR << '.'
              << DJI_VERSION_MODIFY << " build " << DJI_VERSION_BUILD
              << ": synthetic takeover and late acknowledgement checks passed\n";
}
