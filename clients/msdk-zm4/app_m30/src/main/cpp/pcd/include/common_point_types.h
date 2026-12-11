#ifndef COMMON_POINT_TYPES_H
#define COMMON_POINT_TYPES_H

#include <cstdint>

struct PointXYZRGB {
    float x = 0.0f;
    float y = 0.0f;
    float z = 0.0f;
    uint8_t r = 0;
    uint8_t g = 0;
    uint8_t b = 0;

    PointXYZRGB() = default;
    
    PointXYZRGB(float x, float y, float z, 
               uint8_t r = 0, uint8_t g = 0, uint8_t b = 0)
        : x(x), y(y), z(z), r(r), g(g), b(b) {}
};

#endif // COMMON_POINT_TYPES_H