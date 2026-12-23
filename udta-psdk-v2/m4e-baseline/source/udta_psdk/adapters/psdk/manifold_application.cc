#include "manifold_application.h"

#include <dji_error.h>

extern "C" T_DjiReturnCode UdtaManifold_RegisterPlatform(void);

namespace udta {

ManifoldApplication::Core::~Core() {
    if (initialized) {
        DjiCore_DeInit();
    }
}

ManifoldApplication::~ManifoldApplication() {
    if (core_.initialized) {
        flight_.stop();
        close();
    }
}

T_DjiReturnCode ManifoldApplication::start(const ManifoldApplicationConfig& config) {
    if (core_.initialized || !config.alias || !config.alias[0] ||
        !config.serial_number || !config.serial_number[0] || !config.credentials.appName[0] ||
        !config.credentials.appId[0] || !config.credentials.appKey[0] ||
        !config.credentials.appLicense[0] || !config.credentials.developerAccount[0]) {
        return DJI_RETURN_CODE_ERR_PARAM;
    }

    auto result = UdtaManifold_RegisterPlatform();
    if (result == 0) result = DjiCore_Init(&config.credentials);
    if (result != 0) {
        return result;
    }
    core_.initialized = true;
    result = DjiCore_SetAlias(config.alias);
    if (result == 0) result = DjiCore_SetFirmwareVersion(config.version);
    if (result == 0) result = DjiCore_SetSerialNumber(config.serial_number);
    if (result == 0) result = DjiCore_ApplicationStart();
    if (result == 0) result = flight_.start(config.rid, config.gimbal_topic);
    if (result != 0) {
        close();
    }
    return result;
}

T_DjiReturnCode ManifoldApplication::close() {
    if (!core_.initialized) {
        return 0;
    }
    const auto result = flight_.close();
    if (result != 0) {
        return result;
    }

    const auto deinit = DjiCore_DeInit();
    if (deinit == 0) {
        core_.initialized = false;
    }
    return deinit;
}

}  // namespace udta
