#ifndef COMPRESS_DATA_H
#define COMPRESS_DATA_H

#include <vector>
#include <string>
#include <cstdint>
#include <iostream>
#include <functional>
#include "common_point_types.h"

using DecompressedDataCallback = std::function<void(double x, double y, double z, uint8_t r, uint8_t g, uint8_t b)>;

class PCDCompressor {
public:
    PCDCompressor() = default;
    ~PCDCompressor() = default;

    void compressData(const std::vector<PointXYZRGB>& dataRaw, std::ostream& outStream);

    void decompressData(std::istream& inStream, DecompressedDataCallback callback);

private:

    // Enum for data types
    enum class DataType : uint8_t {
        INT8 = 0,
        INT16,
        INT32,
        INT64
    };

    // Stream output operator for DataType
    friend std::ostream& operator<<(std::ostream& os, DataType type) {
        switch (type) {
            case DataType::INT8: return os << "INT8";
            case DataType::INT16: return os << "INT16";
            case DataType::INT32: return os << "INT32";
            case DataType::INT64: return os << "INT64";
            default: return os << "UNKNOWN";
        }
    }

    // 取消结构体对齐
    #pragma pack(push, 1)

    // Structure to hold the compressed data header
    struct CompressedHeader {
        int64_t x_median;  // Stored as fixed-point integer
        int64_t y_median;  // Stored as fixed-point integer
        int64_t z_median;  // Stored as fixed-point integer
        DataType x_type;
        DataType y_type;
        DataType z_type;
        uint32_t count;
    };

    #pragma pack(pop)

};

#endif // COMPRESS_DATA_H