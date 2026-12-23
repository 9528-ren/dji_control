#include <iostream>
#include <ostream>
#include <fstream>
#include <vector>
#include <algorithm>
#include <cstdint>
#include <iomanip>
#include <sstream>
#include <limits>
#include <type_traits>
#include <cmath>
#include <chrono>
#include <unordered_set>
#include <cstring>
#include <functional>
#include "compress_data.h"

constexpr double pow10(int n) { return n == 0 ? 1.0 : 10.0 * pow10(n - 1); }

// Constants for decimal places
constexpr int X_DECIMALS = 2;  // Number of decimal places for X coordinate
constexpr int Y_DECIMALS = 2;  // Number of decimal places for Y coordinate
constexpr int Z_DECIMALS = 2;  // Number of decimal places for Z coordinate

constexpr double X_SCALE = pow10(X_DECIMALS);
constexpr double Y_SCALE = pow10(Y_DECIMALS);
constexpr double Z_SCALE = pow10(Z_DECIMALS);

// Function to calculate median of a vector
template<typename T>
T calculateMidValue(std::vector<T>& v) {
    if (v.empty()) return 0;

    auto max_it = std::max_element(v.begin(), v.end());
    auto min_it = std::min_element(v.begin(), v.end());
    T median = (*max_it + *min_it) / 2.0;
    
    return median;
}

// Function to read data from file
std::vector<PointXYZRGB> readData(const std::string& filename) {
    std::vector<PointXYZRGB> data;
    std::ifstream inFile(filename);
    
    if (!inFile) {
        std::cerr << "Error opening file: " << filename << std::endl;
        return data;
    }
    
    std::string line;
    while (std::getline(inFile, line)) {
        std::istringstream iss(line);
        double x, y, z;
        uint8_t r, g, b;
        
        int temp_r, temp_g, temp_b;
        if (iss >> x >> y >> z >> temp_r >> temp_g >> temp_b) {
            r = static_cast<uint8_t>(temp_r);
            g = static_cast<uint8_t>(temp_g);
            b = static_cast<uint8_t>(temp_b);
            data.emplace_back(x, y, z, r, g, b);
        }
    }
    
    return data;
}

struct VoxelGridHash {
    double inv_voxel_size;
    
    size_t operator()(const PointXYZRGB& p) const {
        auto x = static_cast<int64_t>(std::floor(p.x * inv_voxel_size));
        auto y = static_cast<int64_t>(std::floor(p.y * inv_voxel_size));
        auto z = static_cast<int64_t>(std::floor(p.z * inv_voxel_size));
        // 更好的哈希组合方式
        auto ux = static_cast<uint64_t>(x);
        auto uy = static_cast<uint64_t>(y);
        auto uz = static_cast<uint64_t>(z);
        return (ux * 73856093u) ^ (uy * 19349663u) ^ (uz * 83492791u);
    }
};

struct VoxelGridEqual {
    double inv_voxel_size;  // 使用倒数避免重复计算
    
    bool operator()(const PointXYZRGB& p1, const PointXYZRGB& p2) const {
        // 使用与 VoxelGridHash 相同的计算方式
        auto x1 = static_cast<int64_t>(std::floor(p1.x * inv_voxel_size));
        auto y1 = static_cast<int64_t>(std::floor(p1.y * inv_voxel_size));
        auto z1 = static_cast<int64_t>(std::floor(p1.z * inv_voxel_size));
        auto x2 = static_cast<int64_t>(std::floor(p2.x * inv_voxel_size));
        auto y2 = static_cast<int64_t>(std::floor(p2.y * inv_voxel_size));
        auto z2 = static_cast<int64_t>(std::floor(p2.z * inv_voxel_size));

        return (x1 == x2) && (y1 == y2) && (z1 == z2);
    }
};

// Then the downsampling function
std::vector<PointXYZRGB> downsample(const std::vector<PointXYZRGB> &dataRaw,
                                 double voxel_size) {
    if (dataRaw.empty() || voxel_size <= 0.0) {
        return dataRaw;
    }

    auto start = std::chrono::high_resolution_clock::now();

    std::unordered_set<PointXYZRGB, VoxelGridHash, VoxelGridEqual> voxelGrid(0, VoxelGridHash{1.0 / voxel_size}, VoxelGridEqual{1.0 / voxel_size});
    voxelGrid.reserve(dataRaw.size());

    std::vector<PointXYZRGB> downsampledPoints;
    // 改为更合理的预分配大小
    downsampledPoints.reserve(std::min(dataRaw.size() / 10, size_t(1000000))); // 假设压缩率约90%

    for (const auto &point : dataRaw) {
        auto result = voxelGrid.insert(point);
        if (result.second) {
            PointXYZRGB centerPoint;
            centerPoint.x = (std::floor(point.x / voxel_size) + 0.5) * voxel_size;
            centerPoint.y = (std::floor(point.y / voxel_size) + 0.5) * voxel_size;
            centerPoint.z = (std::floor(point.z / voxel_size) + 0.5) * voxel_size;
            centerPoint.r = point.r;
            centerPoint.g = point.g;
            centerPoint.b = point.b;
            downsampledPoints.push_back(centerPoint);
        }
    }

    auto end = std::chrono::high_resolution_clock::now();
    auto duration = std::chrono::duration_cast<std::chrono::milliseconds>(end - start);

    std::cout << "Downsampled from " << dataRaw.size() << " to "
              << downsampledPoints.size() << " ("
              << (1.0 - static_cast<double>(downsampledPoints.size()) / dataRaw.size()) * 100.0
              << "%, " << duration.count() << " ms)" << std::endl;

    return downsampledPoints;
}

// Function to compress data
void PCDCompressor::compressData(const std::vector<PointXYZRGB>& dataRaw, std::ostream& outStream) {
    if (dataRaw.empty()) {
        std::cerr << "No data to compress" << std::endl;
        return;
    }

    auto start = std::chrono::high_resolution_clock::now();
    const std::vector<PointXYZRGB>& data = true ? downsample(dataRaw, 0.1) : dataRaw;
    
    // Extract columns for median calculation
    std::vector<double> x_vals, y_vals, z_vals;
    x_vals.reserve(data.size());
    y_vals.reserve(data.size());
    z_vals.reserve(data.size());
    
    for (const auto& point : data) {
        x_vals.push_back(point.x);
        y_vals.push_back(point.y);
        z_vals.push_back(point.z);
    }
    
    // Calculate medians and convert to fixed-point integers
    int64_t x_median = static_cast<int64_t>(calculateMidValue(x_vals) * X_SCALE);
    int64_t y_median = static_cast<int64_t>(calculateMidValue(y_vals) * Y_SCALE);
    int64_t z_median = static_cast<int64_t>(calculateMidValue(z_vals) * Z_SCALE);

    // Calculate min/max differences to determine optimal data type
    int64_t x_min_diff = std::numeric_limits<int64_t>::max();
    int64_t x_max_diff = std::numeric_limits<int64_t>::lowest();
    int64_t y_min_diff = std::numeric_limits<int64_t>::max();
    int64_t y_max_diff = std::numeric_limits<int64_t>::lowest();
    int64_t z_min_diff = std::numeric_limits<int64_t>::max();
    int64_t z_max_diff = std::numeric_limits<int64_t>::lowest();

    // First pass: find min/max differences (in fixed-point)
    for (const auto& point : data) {
        int64_t x_scaled = static_cast<int64_t>(point.x * X_SCALE);
        int64_t y_scaled = static_cast<int64_t>(point.y * Y_SCALE);
        int64_t z_scaled = static_cast<int64_t>(point.z * Z_SCALE);
        
        int64_t x_diff = x_scaled - x_median;
        int64_t y_diff = y_scaled - y_median;
        int64_t z_diff = z_scaled - z_median;

        x_min_diff = std::min(x_min_diff, x_diff);
        x_max_diff = std::max(x_max_diff, x_diff);
        y_min_diff = std::min(y_min_diff, y_diff);
        y_max_diff = std::max(y_max_diff, y_diff);
        z_min_diff = std::min(z_min_diff, z_diff);
        z_max_diff = std::max(z_max_diff, z_diff);
    }
    std::cout << "x diff: " << std::max(std::abs(x_min_diff), std::abs(x_max_diff)) << std::endl;
    std::cout << "y diff: " << std::max(std::abs(y_min_diff), std::abs(y_max_diff)) << std::endl;
    std::cout << "z diff: " << std::max(std::abs(z_min_diff), std::abs(z_max_diff)) << std::endl;

    // Function to determine optimal data type for a range
    auto getOptimalType = [](int64_t min_val, int64_t max_val) {
        if (min_val >= std::numeric_limits<int8_t>::min() && 
            max_val <= std::numeric_limits<int8_t>::max() && 
            min_val == static_cast<int8_t>(min_val) && 
            max_val == static_cast<int8_t>(max_val)) {
            return DataType::INT8;
        } else if (min_val >= std::numeric_limits<int16_t>::min() && 
                  max_val <= std::numeric_limits<int16_t>::max() &&
                  min_val == static_cast<int16_t>(min_val) &&
                  max_val == static_cast<int16_t>(max_val)) {
            return DataType::INT16;
        } else if (min_val >= std::numeric_limits<int32_t>::min() && 
                  max_val <= std::numeric_limits<int32_t>::max() &&
                  min_val == static_cast<int32_t>(min_val) &&
                  max_val == static_cast<int32_t>(max_val)) {
            return DataType::INT32;
        } else {
            return DataType::INT64;
        }
    };

    // Determine optimal types for each dimension
    DataType x_type = getOptimalType(x_min_diff, x_max_diff);
    DataType y_type = getOptimalType(y_min_diff, y_max_diff);
    DataType z_type = getOptimalType(z_min_diff, z_max_diff);
    
    // Open output file in binary mode
    if (!outStream) {
        std::cerr << "Error creating output file" << std::endl;
        return;
    }
    
    // Write header
    CompressedHeader header{
        x_median, y_median, z_median,
        x_type, y_type, z_type,
        static_cast<uint32_t>(data.size())
    };
    std::cout << "Header: " << header.x_median << " " << header.y_median << " " << header.z_median;
    std::cout << " " << header.x_type << " " << header.y_type << " " << header.z_type;
    std::cout << " " << header.count << std::endl;
    outStream.write(reinterpret_cast<const char*>(&header), sizeof(header));
    
    // Helper function to write value with optimal type
    auto writeOptimizedValue = [&outStream](int64_t value, DataType type) {
        switch (type) {
            case DataType::INT8: {
                int8_t val = static_cast<int8_t>(value);
                outStream.write(reinterpret_cast<const char*>(&val), sizeof(int8_t));
                break;
            }
            case DataType::INT16: {
                int16_t val = static_cast<int16_t>(value);
                outStream.write(reinterpret_cast<const char*>(&val), sizeof(int16_t));
                break;
            }
            case DataType::INT32: {
                int32_t val = static_cast<int32_t>(value);
                outStream.write(reinterpret_cast<const char*>(&val), sizeof(int32_t));
                break;
            }
            case DataType::INT64: {
                outStream.write(reinterpret_cast<const char*>(&value), sizeof(int64_t));
                break;
            }
        }
    };
    
    int lineCount = 0;
    // Write compressed data
    for (const auto& point : data) {
        // Convert to fixed-point and calculate differences from median
        int64_t x_scaled = static_cast<int64_t>(point.x * X_SCALE);
        int64_t y_scaled = static_cast<int64_t>(point.y * Y_SCALE);
        int64_t z_scaled = static_cast<int64_t>(point.z * Z_SCALE);
        
        int64_t x_diff = x_scaled - x_median;
        int64_t y_diff = y_scaled - y_median;
        int64_t z_diff = z_scaled - z_median;
        
        // Write the differences with optimal types
        writeOptimizedValue(x_diff, x_type);
        writeOptimizedValue(y_diff, y_type);
        writeOptimizedValue(z_diff, z_type);
        outStream.write(reinterpret_cast<const char*>(&point.r), sizeof(uint8_t));
        outStream.write(reinterpret_cast<const char*>(&point.g), sizeof(uint8_t));
        outStream.write(reinterpret_cast<const char*>(&point.b), sizeof(uint8_t));

        if (lineCount++ < 5) {
            std::cout << std::fixed
                      << std::setprecision(X_DECIMALS) << point.x << " "
                      << std::setprecision(Y_DECIMALS) << point.y << " "
                      << std::setprecision(Z_DECIMALS) << point.z << std::endl;
        }
    }
    
    // Calculate compressed size
    auto getTypeSize = [](DataType type) -> size_t {
        switch (type) {
            case DataType::INT8: return sizeof(int8_t);
            case DataType::INT16: return sizeof(int16_t);
            case DataType::INT32: return sizeof(int32_t);
            case DataType::INT64: return sizeof(int64_t);
            default: return 0;
        }
    };

    size_t compressed_size = sizeof(header) + 
                           data.size() * (getTypeSize(x_type) + 
                                        getTypeSize(y_type) + 
                                        getTypeSize(z_type) + 3/* rgb */);
    
    size_t original_size = dataRaw.size() * (3 * sizeof(double) + 3/* rgb */);
    std::cout << "Compression complete. Original size: " 
              << original_size << " bytes, "
              << "Compressed size: " << compressed_size << " bytes" << std::endl
              << "Compression ratio: " 
              << (1.0 - static_cast<double>(compressed_size) / 
                  original_size) * 100.0 
              << "%" << std::endl;
    auto end = std::chrono::high_resolution_clock::now();
    std::cout << "Time taken: " << std::chrono::duration_cast<std::chrono::milliseconds>(end - start).count() << " ms" << std::endl;
}

// Function to decompress data (for verification)
void PCDCompressor::decompressData(std::istream& inStream, DecompressedDataCallback callback) {
    // Read header
    CompressedHeader header;
    inStream.read(reinterpret_cast<char*>(&header), sizeof(header));
    
    std::cout << "Decompressed data (first 5 points):" << std::endl;
    std::cout << "X type: " << static_cast<int>(header.x_type) 
              << ", Y type: " << static_cast<int>(header.y_type)
              << ", Z type: " << static_cast<int>(header.z_type) << std::endl;
    
    // Helper function to read value with specified type
    auto readOptimizedValue = [&inStream](DataType type) -> int64_t {
        switch (type) {
            case DataType::INT8: {
                int8_t val;
                inStream.read(reinterpret_cast<char*>(&val), sizeof(int8_t));
                return static_cast<int64_t>(val);
            }
            case DataType::INT16: {
                int16_t val;
                inStream.read(reinterpret_cast<char*>(&val), sizeof(int16_t));
                return static_cast<int64_t>(val);
            }
            case DataType::INT32: {
                int32_t val;
                inStream.read(reinterpret_cast<char*>(&val), sizeof(int32_t));
                return static_cast<int64_t>(val);
            }
            case DataType::INT64: {
                int64_t val;
                inStream.read(reinterpret_cast<char*>(&val), sizeof(int64_t));
                return val;
            }
            default:
                return 0;
        }
    };
    
    // Read and decompress points
    for (uint32_t i = 0; i < header.count; ++i) {
        // Read differences using the stored types
        int64_t x_diff = readOptimizedValue(header.x_type);
        int64_t y_diff = readOptimizedValue(header.y_type);
        int64_t z_diff = readOptimizedValue(header.z_type);
        
        // Reconstruct original values (convert back from fixed-point)
        double x = static_cast<double>(header.x_median + x_diff) / X_SCALE;
        double y = static_cast<double>(header.y_median + y_diff) / Y_SCALE;
        double z = static_cast<double>(header.z_median + z_diff) / Z_SCALE;
        uint8_t r, g, b;
        inStream.read(reinterpret_cast<char*>(&r), sizeof(uint8_t));
        inStream.read(reinterpret_cast<char*>(&g), sizeof(uint8_t));
        inStream.read(reinterpret_cast<char*>(&b), sizeof(uint8_t));
        
        
        if (i < 5) {
            std::cout << std::fixed 
                     << std::setprecision(X_DECIMALS) << x << " "
                     << std::setprecision(Y_DECIMALS) << y << " "
                     << std::setprecision(Z_DECIMALS) << z << std::endl;
        }

        callback(x, y, z, r, g, b);
    }
}

int testFile(int argc, char* argv[]) {
    if (argc != 3) {
        std::cout << "Usage: " << argv[0] << " <input_file> <output_file>" << std::endl;
        return 1;
    }
    
    PCDCompressor compressor;

    std::string inputFilePath = argv[1];
    std::string outputFilePath = argv[2];
    
    // Read data
    std::cout << "Reading data from " << inputFilePath << "..." << std::endl;
    auto data = readData(inputFilePath);
    
    if (data.empty()) {
        std::cerr << "No data read from file" << std::endl;
        return 1;
    }
    
    std::cout << "Read " << data.size() << " data points" << std::endl;
    
    // Compress data
    std::cout << "Compressing data..." << std::endl;
    std::ofstream outFile(outputFilePath, std::ios::binary);
    compressor.compressData(data, outFile);
    
    // Verify by decompressing first few points
    std::cout << "\nVerifying decompression..." << std::endl;
    std::ifstream inFile(outputFilePath, std::ios::binary);
    std::ofstream outFile1("decompressed.txt", std::ios::binary);
    compressor.decompressData(inFile, [&outFile1](double x, double y, double z, uint8_t r, uint8_t g, uint8_t b) {
        outFile1 << std::fixed 
               << std::setprecision(X_DECIMALS) << x << " "
               << std::setprecision(Y_DECIMALS) << y << " "
               << std::setprecision(Z_DECIMALS) << z << " "
               << static_cast<unsigned>(r) << " " << static_cast<unsigned>(g) << " " << static_cast<unsigned>(b) << std::endl;
    });

    
    // 输入文件、输出文件的大小对比
    std::ifstream inFile1(inputFilePath, std::ios::binary | std::ios::ate);
    std::ifstream inFile2(outputFilePath, std::ios::binary | std::ios::ate);
    
    auto inputSize = inFile1.tellg();
    auto outputSize = inFile2.tellg();
    
    std::cout << "Input file size: " << inputSize << " bytes" << std::endl;
    std::cout << "Output file size: " << outputSize << " bytes" << std::endl;
    std::cout << "Compression ratio: " << (1.0 - static_cast<double>(outputSize) / inputSize) * 100.0 << "%" << std::endl;
    
    return 0;
}

void testMemory() {
    PCDCompressor compressor;

    std::vector<PointXYZRGB> rawData;
    // add test data
    rawData.emplace_back(15.2905635834, 13.6955957413, 2.9959571362, 121, 131, 143);
    rawData.emplace_back(15.2030458450, 13.7859754562, 2.9795303345, 185, 200, 220);
    rawData.emplace_back(15.0613842010, 12.8196735382, 2.8272852898, 192, 203, 222);
    rawData.emplace_back(15.1698865891, 13.0721111298, 2.8460121155, 187, 198, 217);
    rawData.emplace_back(15.2857437134, 13.5000505447, 2.8656594753, 184, 198, 218);


    std::ostringstream oss;
    compressor.compressData(rawData, oss);

    std::istringstream iss(oss.str(), std::ios::binary);
    std::vector<PointXYZRGB> resData;
    compressor.decompressData(iss, [&resData](double x, double y, double z, uint8_t r, uint8_t g, uint8_t b) {
        resData.emplace_back(x, y, z, r, g, b);
    });
}

void testDecompress(char* argv[]) {
    std::cout << "\nVerifying decompression..." << std::endl;
    std::ifstream inFile(argv[1], std::ios::binary);
    std::ofstream outFile1("decompressed.txt", std::ios::binary);
    
    PCDCompressor compressor;
    compressor.decompressData(inFile, [&outFile1](double x, double y, double z, uint8_t r, uint8_t g, uint8_t b) {
        outFile1 << std::fixed 
               << std::setprecision(X_DECIMALS) << x << " "
               << std::setprecision(Y_DECIMALS) << y << " "
               << std::setprecision(Z_DECIMALS) << z << " "
               << static_cast<unsigned>(r) << " " << static_cast<unsigned>(g) << " " << static_cast<unsigned>(b) << std::endl;
    });   
}

int main(int argc, char* argv[]) {
    //testFile(argc, argv);
    //testMemory();

    testDecompress(argv);
    
    return 0;
}
