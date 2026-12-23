#include "pilot_command.h"

#include <iostream>
#include <map>
#include <stdexcept>
#include <vector>

namespace {
std::map<E_DjiFcSubscriptionTopic, DjiReceiveDataOfTopicCallback> callbacks;
JoystickCtrlAuthorityEventCbFunc authority_callback;
std::vector<T_DjiFlightControllerJoystickCommand> commands;
constexpr auto GimbalTopic = DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO2;
constexpr T_DjiFlightControllerJoystickCtrlAuthorityEventInfo pilot{
    DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_RC,
    DJI_FLIGHT_CONTROLLER_RC_PAUSE_GET_JOYSTICK_CTRL_AUTH_EVENT};
constexpr T_DjiFlightControllerJoystickCtrlAuthorityEventInfo granted{
    DJI_FLIGHT_CONTROLLER_JOYSTICK_CTRL_AUTHORITY_OSDK,
    DJI_FLIGHT_CONTROLLER_OSDK_GET_JOYSTICK_CTRL_AUTH_EVENT};
bool in_air = true;
int obtains = 0;
int releases = 0;

void check(bool condition, const char* label) {
    if (!condition) {
        throw std::runtime_error(label);
    }
}

template<typename T>
void publish(E_DjiFcSubscriptionTopic topic, const T& data) {
    const auto callback = callbacks.at(topic);
    check(callback(reinterpret_cast<const std::uint8_t*>(&data), sizeof(data), nullptr) == 0,
          "flight sample accepted");
}

void fresh_topics() {
    publish(DJI_FC_SUBSCRIPTION_TOPIC_STATUS_FLIGHT,
            T_DjiFcSubscriptionFlightStatus(in_air ? DJI_FC_SUBSCRIPTION_FLIGHT_STATUS_IN_AIR
                                                    : DJI_FC_SUBSCRIPTION_FLIGHT_STATUS_ON_GROUND));
    publish(DJI_FC_SUBSCRIPTION_TOPIC_POSITION_FUSED,
            T_DjiFcSubscriptionPositionFused{1.1, .5, 30.f, 14});
    publish(DJI_FC_SUBSCRIPTION_TOPIC_HEIGHT_RELATIVE, T_DjiFcSubscriptionHeightRelative(5.));
    publish(DJI_FC_SUBSCRIPTION_TOPIC_HOME_POINT_SET_STATUS,
            T_DjiFcSubscriptionHomePointSetStatus(DJI_FC_SUBSCRIPTION_HOME_POINT_SET_STATUS_SUCCESS));
    T_DjiFcSubscriptionRCWithFlagData sticks{};
    sticks.flag.skyConnected = sticks.flag.groundConnected = sticks.flag.logicConnected = 1;
    publish(DJI_FC_SUBSCRIPTION_TOPIC_RC_WITH_FLAG_DATA, sticks);
    publish(GimbalTopic, T_DjiFcSubscriptionGimbalAngles{-20.f, 0.f, 90.f});
    T_DjiFcSubscriptionControlDevice owner{};
    owner.controlAuthority = DJI_FC_SUBSCRIPTION_CONTROL_AUTHORITY_RC;
    publish(DJI_FC_SUBSCRIPTION_TOPIC_CONTROL_DEVICE, owner);
}

void run() {
    using namespace udta;
    PsdkFlightRuntime runtime;
    check(runtime.start({}, GimbalTopic) == 0, "standalone SDK runtime starts");
    check(callbacks.size() == 7, "all required subscriptions registered");
    check(callbacks.at(GimbalTopic)(nullptr, 0, nullptr) != 0, "invalid sample rejected");

    const auto now = PsdkFlightRuntime::monotonic_ms();
    const auto box = FollowBox::from(now, now * 1000000, TargetKind::Person, false, 20,
                                    {.45, .45, .55, .55}, 1280, 960, {0, 0, 1280, 960});
    FollowObservation input{"pilot-selected-target", &box.value(), now, 0};
    check(runtime.update(input) == FollowStatus::Idle, "observations alone cannot arm");
    fresh_topics();
    auto token = runtime.select(input);
    check(token && runtime.authorize(*token, input) == FollowStatus::InterlockFailed && obtains == 0,
          "missing operator mode and health cannot arm");
    runtime.operator_status({true, true, true, true});
    in_air = false;
    fresh_topics();
    token = runtime.select(input);
    check(token && runtime.authorize(*token, input) == FollowStatus::InterlockFailed && obtains == 0,
          "ground status cannot arm");
    in_air = true;
    fresh_topics();

    const auto settings_token = runtime.select(input);
    auto changed = box.value();
    changed.stop_percent = 21;
    FollowObservation changed_input{input.track_id, &changed, now, 0};
    check(settings_token && runtime.authorize(*settings_token, changed_input) == FollowStatus::TargetChanged &&
              obtains == 0, "profile change invalidates confirmation");

    const auto replaced = runtime.select(input);
    token = runtime.select(input);
    check(token && replaced && runtime.authorize(*replaced, input) == FollowStatus::TargetChanged,
          "replaced UI selection token is invalid");
    const DisplayedTarget target{13, 7, 0, input};
    check(authorize_displayed_target(runtime, {"12", "7", "0", "20"}, target) ==
              FollowStatus::TargetChanged && obtains == 0,
          "previous display stream cannot arm");
    check(authorize_displayed_target(runtime, {"13", "7", "0", "20?"}, target) ==
              FollowStatus::TargetChanged && obtains == 0,
          "malformed operator command cannot arm");
    check(authorize_displayed_target(runtime, {"13", "7", "0", "21"}, target) ==
              FollowStatus::TargetChanged && obtains == 0,
          "old threshold command cannot arm");
    check(authorize_displayed_target(runtime, {"13", "7", "0", "20"}, target) ==
              FollowStatus::WaitingForAuthority && obtains == 1,
          "pilot authorization and all interlocks request DJI control");
    check(runtime.update(input) == FollowStatus::WaitingForAuthority && commands.empty(),
          "wait for real callback contract before any command");
    authority_callback(granted);
    check(runtime.update(input) == FollowStatus::Active && commands.size() == 1,
          "SDK grant permits original controller output");
    check(runtime.close() != 0, "cannot deinitialize before handover");

    authority_callback(pilot);
    check(runtime.update(input) == FollowStatus::AuthorityLost && commands.size() == 1 && releases == 0,
          "flight worker accepts takeover without issuing further commands");
    check(runtime.update(input) == FollowStatus::Idle, "handover finished");
    check(runtime.authorize(*token, input) == FollowStatus::TargetChanged,
          "new movement requires new confirmation");
    check(runtime.close() == 0 && callbacks.empty(), "clean lifecycle");

    // After object shutdown the SDK callback, if already queued, is harmless.
    check(authority_callback(pilot) == 0, "late queued authority event after shutdown");
}
}  // namespace

extern "C" {
T_DjiReturnCode DjiFcSubscription_Init() { return 0; }
T_DjiReturnCode DjiFcSubscription_DeInit() { callbacks.clear(); return 0; }
T_DjiReturnCode DjiFcSubscription_SubscribeTopic(E_DjiFcSubscriptionTopic topic,
                                                 E_DjiDataSubscriptionTopicFreq,
                                                 DjiReceiveDataOfTopicCallback callback) {
    callbacks.emplace(topic, callback);
    return 0;
}
T_DjiReturnCode DjiFlightController_Init(T_DjiFlightControllerRidInfo) { return 0; }
T_DjiReturnCode DjiFlightController_DeInit() { return 0; }
T_DjiReturnCode DjiFlightController_RegJoystickCtrlAuthorityEventCallback(JoystickCtrlAuthorityEventCbFunc callback) {
    authority_callback = callback;
    return 0;
}
void DjiFlightController_SetJoystickMode(T_DjiFlightControllerJoystickMode) {}
T_DjiReturnCode DjiFlightController_ObtainJoystickCtrlAuthority() { ++obtains; return 0; }
T_DjiReturnCode DjiFlightController_ReleaseJoystickCtrlAuthority() { ++releases; return 0; }
T_DjiReturnCode DjiFlightController_ExecuteJoystickAction(T_DjiFlightControllerJoystickCommand command) {
    commands.push_back(command);
    return 0;
}
}

int main() {
    try {
        run();
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
}
