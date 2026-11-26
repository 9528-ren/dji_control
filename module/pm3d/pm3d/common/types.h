#pragma once

#include <sophus/se3.hpp>

#include <pm3d/common/UTM.h>

namespace pm3d {

struct GPSData {
    double lon;
    double lat;
    double alt;
};

struct GimbalData { 
    double yaw;
    double roll;
    double pitch;
};

/**
 * @brief 根据万向锁数据获取云台在世界坐标中的旋转
 * @param gimbal: 万向锁旋转情况
 * @note 世界坐标系的定义为 前-左-上(或者 北-西-天)
 *   云台坐标系的定义为 右-下-前
 */
inline Sophus::SO3d GimbalToRotation(const GimbalData& gimbal) {
    return Sophus::SO3d::exp(- M_PI * 0.5 * Eigen::Vector3d::UnitZ()) *
           Sophus::SO3d::exp(- M_PI * 0.5 * Eigen::Vector3d::UnitX()) *
           Sophus::SO3d::exp(gimbal.yaw / 180. * M_PI * Eigen::Vector3d::UnitY()) *
           Sophus::SO3d::exp(gimbal.pitch / 180. * M_PI * Eigen::Vector3d::UnitX()) *
           Sophus::SO3d::exp(gimbal.roll / 180. * M_PI * Eigen::Vector3d::UnitZ());
}

inline Eigen::Vector3d GPSToTranslation(const GPSData& gps, char* zone) {
    double north, east;
    // char zone[8];

    UTM::LLtoUTM(gps.lat, gps.lon, north, east, zone);

    return Eigen::Vector3d(north, -east, gps.alt);
}

inline Sophus::SE3d GPSGimbalToWorld(const GPSData& gps,
                                     const GimbalData& gimbal,
                                     char* zone) {
    return Sophus::SE3d(
        GimbalToRotation(gimbal),
        GPSToTranslation(gps, zone)
    );
}

inline GPSData WorldToGPS(const Eigen::Vector3d& position,
                          const char* zone) {
    GPSData gps;
    gps.alt = position.z();

    const double north = position.x();
    const double east = - position.y();

    UTM::UTMtoLL(north, east, zone, gps.lat, gps.lon);

    return gps;
}

}
