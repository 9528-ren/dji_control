#pragma once

#include "flight_runtime.h"

#include <dji_core.h>

namespace udta {

struct ManifoldApplicationConfig {
    T_DjiUserInfo credentials{};
    T_DjiFirmwareVersion version{};
    const char* alias = nullptr;
    const char* serial_number = nullptr;
    T_DjiFlightControllerRidInfo rid{};
    E_DjiFcSubscriptionTopic gimbal_topic = DJI_FC_SUBSCRIPTION_TOPIC_GIMBAL_ANGLES;
};

// Standalone Manifold 3 bootstrap. The caller supplies the provisioned DJI
// application information and keeps it off the source tree and stdout.
// A host that already initialized DJI Core should use PsdkFlightRuntime.
class ManifoldApplication {
public:
    ~ManifoldApplication();
    T_DjiReturnCode start(const ManifoldApplicationConfig& config);
    T_DjiReturnCode close();
    PsdkFlightRuntime& flight() noexcept { return flight_; }

private:
    struct Core {
        bool initialized = false;
        ~Core();
    } core_;
    PsdkFlightRuntime flight_;
};

}  // namespace udta
