#include "follow_task.h"

#include <iostream>
#include <limits>
#include <stdexcept>
#include <vector>

namespace {
using Control = udta::PsdkHorizontalControl;
using Result = Control::Result;
const T_DjiFlightControllerJoystickCtrlAuthorityEventInfo rc{
    DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
    DJI_FLIGHT_CONTROLLER_RC_PAUSE_GET_JOYSTICK_CTRL_AUTH_EVENT};
const T_DjiFlightControllerJoystickCtrlAuthorityEventInfo granted{
    DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK,
    DJI_FLIGHT_CONTROLLER_OSDK_GET_JOYSTICK_CTRL_AUTH_EVENT};

Control* active = nullptr;
std::vector<T_DjiFlightControllerJoystickCommand> commands;
bool take_over_during_obtain = false;
int obtains = 0;
int releases = 0;

void require(bool condition, const char* label) {
    if (!condition) {
        throw std::runtime_error(label);
    }
}

void set_mode(T_DjiFlightControllerJoystickMode mode) {
    require(mode.horizontalControlMode == DJI_FLIGHT_CONTROLLER_HORIZONTAL_VELOCITY_CONTROL_MODE &&
                mode.horizontalCoordinate == DJI_FLIGHT_CONTROLLER_HORIZONTAL_GROUND_COORDINATE &&
                mode.verticalControlMode == DJI_FLIGHT_CONTROLLER_VERTICAL_VELOCITY_CONTROL_MODE &&
                mode.yawControlMode == DJI_FLIGHT_CONTROLLER_YAW_ANGLE_RATE_CONTROL_MODE,
            "coordinate mode");
}

T_DjiReturnCode obtain() {
    ++obtains;
    if (take_over_during_obtain) {
        active->observe(rc);
    }
    return 0;
}

T_DjiReturnCode release() {
    ++releases;
    active->observe(rc);
    return 0;
}

T_DjiReturnCode execute(T_DjiFlightControllerJoystickCommand command) {
    commands.push_back(command);
    return 0;
}

void run_tests() {
    Control flight({set_mode, obtain, release, execute});
    active = &flight;
    require(flight.request(flight.selection_generation()) == Result::Rejected, "unknown initial owner");
    flight.observe(rc);
    const auto selection = flight.selection_generation();
    require(flight.send(0.5, 0.2) == Result::Rejected && commands.empty(), "no command before authorization");
    require(flight.request(selection) == Result::Accepted && obtains == 1, "request sent");
    require(flight.send(0.5, 0.2) == Result::Rejected, "SDK result alone does not authorize");
    flight.observe(granted);
    require(flight.send(std::numeric_limits<double>::infinity(), 0) == Result::Rejected, "invalid velocity");
    require(flight.send(0.5, -0.25) == Result::Accepted, "granted translation");
    require(commands.size() == 1 && commands[0].x == 0.5f && commands[0].y == -0.25f &&
                commands[0].z == 0 && commands[0].yaw == 0, "north, east, fixed vertical and yaw");

    require(flight.stop() == Result::Accepted && releases == 1, "stop and return authority");
    require(commands.size() == 2 && commands.back().x == 0 && commands.back().y == 0, "zero before release");
    require(flight.close_after_handover(), "handover observed");
    require(flight.request(selection) == Result::Rejected, "old selection invalidated");

    take_over_during_obtain = true;
    require(flight.request(flight.selection_generation()) == Result::Rejected, "takeover during obtain");
    require(!flight.close_after_handover(), "keep watching for a late grant");
    flight.observe(granted);
    require(flight.send(0.5, 0.2) == Result::Rejected, "late grant cannot start movement");
    require(flight.service_cancelled_request() == Result::Accepted, "return late grant");
    require(flight.close_after_handover(), "late handover observed");

    take_over_during_obtain = false;
    require(flight.request(flight.selection_generation()) == Result::Accepted, "new pilot authorization");
    flight.observe(granted);
    flight.observe(rc);
    const auto count = commands.size();
    const auto handed_back = releases;
    require(flight.send(0.5, 0.2) == Result::Rejected && commands.size() == count, "no command after RC takeover");
    require(flight.service_cancelled_request() == Result::Rejected && releases == handed_back,
            "no SDK actions while RC is in control");
    require(flight.close_after_handover(), "RC callback permits closing");
}
void run_task_test() {
    using namespace udta;
    Control flight({set_mode, obtain, release, execute});
    active = &flight;
    flight.observe(rc);
    FollowTask task(flight);
    auto box = FollowBox::from(1000, 1000000000, TargetKind::Person, false, 20,
                               {.45, .45, .55, .55}, 1280, 960, {0, 0, 1280, 960});
    FollowObservation input{"pilot-selection", &box.value(), 1000, 0};
    FollowInterlocks interlocks{true, true, true, true, 0, -20};
    const auto command_count = commands.size();
    require(task.update(1000, input, interlocks) == FollowStatus::Idle, "selection alone is idle");
    require(task.authorize(1000, flight.selection_generation(), "wrong-id", input, interlocks) ==
                FollowStatus::TargetChanged, "authorization binds to selection");
    require(task.authorize(1000, flight.selection_generation(), input.track_id, input, interlocks) ==
                FollowStatus::WaitingForAuthority, "authorization requests DJI control");
    require(task.update(1050, input, interlocks) == FollowStatus::WaitingForAuthority &&
                commands.size() == command_count, "no movement during pending authorization");
    flight.observe(granted);
    require(task.update(1100, input, interlocks) == FollowStatus::Active &&
                commands.size() == command_count + 1 && commands.back().x > 0,
            "confirmed authority admits original horizontal controller");
    input.track_id = "new-track";
    require(task.update(1200, input, interlocks) == FollowStatus::TargetChanged &&
                commands.size() == command_count + 2 && commands.back().x == 0,
            "identity change cancels follow");
    require(task.update(1300, input, interlocks) == FollowStatus::Idle, "handover confirmed");
    require(task.update(1400, input, interlocks) == FollowStatus::Idle, "new target needs its own authorization");
}
}  // namespace

int main() {
    try {
        run_tests();
        run_task_test();
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
}
