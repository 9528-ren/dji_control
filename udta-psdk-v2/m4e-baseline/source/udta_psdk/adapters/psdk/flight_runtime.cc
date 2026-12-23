#include "flight_runtime.h"

#include <dji_error.h>

#include <cmath>
#include <cstring>
#include <utility>

namespace udta {
namespace {

constexpr auto kTopicHz = DJI_DATA_SUBSCRIPTION_TOPIC_10_HZ;
constexpr double kHalfPi = 1.5707963267948966;
constexpr double kPi = 3.1415926535897932;
constexpr double kStickThreshold = 35.0 / 660;

bool neutral(const T_DjiFcSubscriptionRCWithFlagData& rc) {
    return rc.flag.logicConnected && rc.flag.skyConnected && rc.flag.groundConnected &&
           std::abs(rc.pitch) <= kStickThreshold && std::abs(rc.roll) <= kStickThreshold &&
           std::abs(rc.yaw) <= kStickThreshold && std::abs(rc.throttle) <= kStickThreshold;
}

bool valid_position(const T_DjiFcSubscriptionPositionFused& position) {
    return std::abs(position.latitude) <= kHalfPi && std::abs(position.longitude) <= kPi &&
           (position.latitude != 0 || position.longitude != 0);
}

}  // namespace

std::mutex PsdkFlightRuntime::callbacks_mutex_;
PsdkFlightRuntime* PsdkFlightRuntime::callback_target_ = nullptr;

PsdkFlightRuntime::~PsdkFlightRuntime() {
    // A normally stopped process calls close() after the handover. If the
    // owner destroys an active instance, attempt release before detaching all
    // callbacks so no SDK thread can access the destroyed object.
    if (running_) {
        task_.stop();
    }
    if (close() != 0) {
        if (fc_initialized_) {
            DjiFlightController_DeInit();
        }
        if (subscription_initialized_) {
            DjiFcSubscription_DeInit();
        }
        stop_callbacks();
    }
}

std::int64_t PsdkFlightRuntime::monotonic_ms() {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now().time_since_epoch()).count();
}

template<typename T, PsdkFlightRuntime::Sample<T> PsdkFlightRuntime::Snapshot::*Member>
T_DjiReturnCode PsdkFlightRuntime::receive(const std::uint8_t* data, std::uint16_t size,
                                          const T_DjiDataTimestamp*) {
    if (!data || size != sizeof(T)) {
        return DJI_RETURN_CODE_ERR_PARAM;
    }
    const std::lock_guard<std::mutex> lock(callbacks_mutex_);
    if (callback_target_) {
        auto& sample = callback_target_->snapshot_.*Member;
        std::memcpy(&sample.data, data, sizeof(T));
        sample.received_ms = monotonic_ms();
    }
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

T_DjiReturnCode PsdkFlightRuntime::authority_event(T_DjiFlightControllerJoystickCtrlAuthorityEventInfo event) {
    const std::lock_guard<std::mutex> lock(callbacks_mutex_);
    if (callback_target_) {
        callback_target_->control_.observe(event);
    }
    return DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS;
}

T_DjiReturnCode PsdkFlightRuntime::start(T_DjiFlightControllerRidInfo rid,
                                         E_DjiFcSubscriptionTopic gimbal_topic) {
    switch (gimbal_topic) {
    case DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES:
    case DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO1:
    case DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO2:
    case DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO3:
    case DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES_ON_POS_NO4:
        break;
    default:
        return DJI_RETURN_CODE_ERR_PARAM;
    }

    {
        const std::lock_guard<std::mutex> lock(callbacks_mutex_);
        if (callback_target_ || retired_) {
            return DJI_RETURN_CODE_ERR_SYSTEM;
        }
        callback_target_ = this;
    }

    auto result = DjiFcSubscription_Init();
    if (result == 0) {
        subscription_initialized_ = true;
        result = DjiFlightController_Init(rid);
    }
    if (result == 0) {
        fc_initialized_ = true;
        result = DjiFlightController_RegJoystickCtrlAuthorityEventCallback(authority_event);
    }

    struct Topic {
        E_DjiFcSubscriptionTopic id;
        E_DjiDataSubscriptionTopicFreq frequency;
        DjiReceiveDataOfTopicCallback receive;
    };
    const Topic topics[] = {
        {DJI_FC_SUBSCRIPTION_TOPIC_STATUS_FLIGHT, kTopicHz,
         receive<T_DjiFcSubscriptionFlightStatus, &Snapshot::flight>},
        {DJI_FC_SUBSCRIPTION_TOPIC_POSITION_FUSED, kTopicHz,
         receive<T_DjiFcSubscriptionPositionFused, &Snapshot::position>},
        {DJI_FC_SUBSCRIPTION_TOPIC_HEIGHT_RELATIVE, kTopicHz,
         receive<T_DjiFcSubscriptionHeightRelative, &Snapshot::height>},
        {DJI_FC_SUBSCRIPTION_TOPIC_HOME_POINT_SET_STATUS, DJI_DATA_SUBSCRIPTION_TOPIC_1_HZ,
         receive<T_DjiFcSubscriptionHomePointSetStatus, &Snapshot::home>},
        {DJI_FC_SUBSCRIPTION_TOPIC_RC_WITH_FLAG_DATA, kTopicHz,
         receive<T_DjiFcSubscriptionRCWithFlagData, &Snapshot::rc>},
        {gimbal_topic, kTopicHz, receive<T_DjiFcSubscriptionGimbalAngles, &Snapshot::gimbal>},
        {DJI_FC_SUBSCRIPTION_TOPIC_CONTROL_DEVICE, kTopicHz,
         receive<T_DjiFcSubscriptionControlDevice, &Snapshot::owner>}
    };
    for (const auto& topic : topics) {
        if (result != 0) {
            break;
        }
        result = DjiFcSubscription_SubscribeTopic(topic.id, topic.frequency, topic.receive);
    }
    if (result == 0) {
        running_ = true;
    } else {
        close();
    }
    return result;
}

void PsdkFlightRuntime::stop_callbacks() {
    const std::lock_guard<std::mutex> lock(callbacks_mutex_);
    if (callback_target_ == this) {
        callback_target_ = nullptr;
    }
}

T_DjiReturnCode PsdkFlightRuntime::close() {
    if (!fc_initialized_ && !subscription_initialized_) {
        stop_callbacks();
        return 0;
    }
    if (control_.pending()) {
        return DJI_RETURN_CODE_ERR_SYSTEM;
    }

    retired_ = true;
    running_ = false;
    const auto fc_result = fc_initialized_ ? DjiFlightController_DeInit() : 0;
    if (fc_result == 0) {
        fc_initialized_ = false;
    }
    const auto subscription_result = subscription_initialized_ ? DjiFcSubscription_DeInit() : 0;
    if (subscription_result == 0) {
        subscription_initialized_ = false;
    }
    if (!fc_initialized_ && !subscription_initialized_) {
        stop_callbacks();
    }
    return fc_result != 0 ? fc_result : subscription_result;
}

void PsdkFlightRuntime::operator_status(OperatorInterlocks status) {
    operator_ = {status, monotonic_ms()};
}

FollowInterlocks PsdkFlightRuntime::interlocks(std::int64_t now) const {
    const std::lock_guard<std::mutex> lock(callbacks_mutex_);
    const auto& data = snapshot_;
    const auto& gimbal = data.gimbal.data;
    const auto& flags = operator_.data;
    const bool ready = operator_.fresh(now) && flags.gps_valid &&
                       flags.low_battery_known_clear && flags.failsafe_known_clear &&
                       data.position.fresh(now) && valid_position(data.position.data) &&
                       data.height.fresh(now) && std::isfinite(data.height.data) &&
                       data.home.fresh(now) && data.home.data == DJI_FC_SUBSCRIPTION_HOME_POINT_SET_STATUS_SUCCESS &&
                       data.rc.fresh(now) && neutral(data.rc.data);
    const bool airborne = data.flight.fresh(now) &&
                          data.flight.data == DJI_FC_SUBSCRIPTION_FLIGHT_STATUS_IN_AIR;
    const bool usable_gimbal = data.gimbal.fresh(now) && std::isfinite(gimbal.x) &&
                               std::abs(gimbal.y) <= 4 && std::isfinite(gimbal.z);
    return {ready, airborne, flags.position_mode, usable_gimbal, gimbal.z, gimbal.x};
}

bool PsdkFlightRuntime::rc_owns_control(std::int64_t now) const {
    const std::lock_guard<std::mutex> lock(callbacks_mutex_);
    return snapshot_.owner.fresh(now) &&
           snapshot_.owner.data.controlAuthority == DJI_FC_SUBSCRIPTION_CONTROL_AUTHORITY_RC;
}

std::optional<PsdkFlightRuntime::Selection> PsdkFlightRuntime::select(const FollowObservation& observation) {
    if (!running_ || control_.pending() || !observation.box || observation.track_id.empty()) {
        return std::nullopt;
    }

    if (rc_owns_control(monotonic_ms())) {
        // No grant is inferred from periodic telemetry. This sample only
        // seeds an RC owner before the first authority switch callback.
        control_.seed_rc_owner();
    }
    selected_id_ = observation.track_id;
    selected_profile_ = SelectedProfile{observation.box->kind, observation.box->zoom,
                                        observation.box->stop_percent};
    selected_generation_ = control_.selection_generation();
    return ++selection_;
}

FollowStatus PsdkFlightRuntime::authorize(Selection selection, const FollowObservation& latest) {
    if (!running_ || !selected_profile_ || selected_id_.empty() || selection != selection_) {
        return FollowStatus::TargetChanged;
    }

    const auto now = monotonic_ms();
    auto id = std::move(selected_id_);
    selected_id_.clear();
    const auto profile = *selected_profile_;
    selected_profile_.reset();
    if (!latest.box || latest.box->kind != profile.kind || latest.box->zoom != profile.zoom ||
        latest.box->stop_percent != profile.stop_percent) {
        return FollowStatus::TargetChanged;
    }
    if (!rc_owns_control(now)) {
        return FollowStatus::AuthorityLost;
    }
    return task_.authorize(now, selected_generation_, id, latest, interlocks(now));
}

FollowStatus PsdkFlightRuntime::update(const FollowObservation& latest) {
    const auto now = monotonic_ms();
    return running_ ? task_.update(now, latest, interlocks(now)) : FollowStatus::Idle;
}

FollowStatus PsdkFlightRuntime::stop() {
    selected_id_.clear();
    selected_profile_.reset();
    return running_ ? task_.stop() : FollowStatus::Idle;
}
}  // namespace udta
