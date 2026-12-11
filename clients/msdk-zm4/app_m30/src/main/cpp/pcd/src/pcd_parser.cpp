#include "pcd_parser.h"
#include <Eigen/Dense>
#include <sstream>
#include <stdexcept>
#include <cstdint>
#include <cstring>
#include <iostream>
#include <fstream>
#include <vector>
#include <string>
#include <algorithm>
#include <tuple>

using namespace std;

// 获取变换矩阵
Eigen::Matrix4f PCDParser::getMatrix4f(float x, float y, float z, float roll, float pitch, float yaw) {
    Eigen::Matrix4f matrix = Eigen::Matrix4f::Identity();
    // 设置平移
    matrix(0, 3) = x;
    matrix(1, 3) = y;
    matrix(2, 3) = z;
    
    // 设置旋转（欧拉角转旋转矩阵）
    float cy = cos(yaw);
    float sy = sin(yaw);
    float cp = cos(pitch);
    float sp = sin(pitch);
    float cr = cos(roll);
    float sr = sin(roll);
    
    matrix(0, 0) = cy * cp;
    matrix(0, 1) = cy * sp * sr - sy * cr;
    matrix(0, 2) = cy * sp * cr + sy * sr;
    matrix(1, 0) = sy * cp;
    matrix(1, 1) = sy * sp * sr + cy * cr;
    matrix(1, 2) = sy * sp * cr - cy * sr;
    matrix(2, 0) = -sp;
    matrix(2, 1) = cp * sr;
    matrix(2, 2) = cp * cr;
    
    return matrix;
}

bool PCDParser::loadFromFileWithTransform(const std::string& file_path, std::vector<PointXYZRGB>& points) {
    std::ifstream file(file_path, std::ios::binary);
    if (!file.is_open()) {
        std::cerr << "无法打开文件: " << file_path << std::endl;
        return false;
    }

    if (!parseHeader(file)) {
        std::cerr << "解析PCD文件头失败" << std::endl;
        return false;
    }

    bool suc = loadFromFile(file_path, points);

    if (suc) {
        // 创建地理坐标转换器
        ZtGeographyCoordinateTransform ztGCT('g');
        
        // 设置全局坐标系原点（示例坐标）
        std::tuple<double, double, double> point1 = {32.028329183, 118.917491578, 21.300};
        double origin_lat = std::get<0>(point1);
        double origin_lon = std::get<1>(point1);
        double origin_alt = std::get<2>(point1);

        // 1. 将原点GPS坐标转换为平面坐标
        double origin_x, origin_y;
        if (!ztGCT.BL2XY(origin_lat, origin_lon, origin_x, origin_y)) {
            std::cerr << "坐标转换失败" << std::endl;
            return false;
        }

        std::cout << "全局坐标系原点: GPS(" << origin_lat << "," << origin_lon << "," << origin_alt 
                << ") -> 平面(" << origin_x << "," << origin_y << "," << origin_alt << ")" << std::endl;

        // 2. 创建转换矩阵：从局部坐标系转换到全局平面坐标系
        Eigen::Matrix4f transform_matrix = getMatrix4f(origin_x, origin_y, origin_alt, 0, 0, 0);

        // 4. 手动应用变换矩阵
        for (size_t i = 0; i < points.size(); ++i) {
            const auto& pt_in = points[i];
            Eigen::Vector4f p(pt_in.x, pt_in.y, pt_in.z, 1.0f);
            Eigen::Vector4f p_out = transform_matrix * p;
            
            // 存储转换后的点
            points[i].x = p_out.x();
            points[i].y = p_out.y();
            points[i].z = p_out.z();
        }

        std::cout << "坐标转换完成: 局部系点数=" << points.size() 
                << " -> 全局系点数=" << points.size() << std::endl;
        return true;
    }
    return false;
}

bool PCDParser::loadFromFile(const std::string& file_path, std::vector<PointXYZRGB>& points) {
    std::ifstream file(file_path, std::ios::binary);
    if (!file.is_open()) {
        std::cerr << "无法打开文件: " << file_path << std::endl;
        return false;
    }

    if (!parseHeader(file)) {
        std::cerr << "解析PCD文件头失败" << std::endl;
        return false;
    }

    // 根据数据格式调用相应的解析函数
    if (header_.data == "ascii") {
        if (!parseASCII(file, points)) {
            std::cerr << "解析ASCII格式点云数据失败" << std::endl;
            return false;
        }
    } else if (header_.data == "binary") {
        if (!parseBinary(file, points)) {
            std::cerr << "解析二进制格式点云数据失败" << std::endl;
            return false;
        }
    } else {
        std::cerr << "不支持的数据格式: " << header_.data << std::endl;
        return false;
    }
    return true;
}

bool PCDParser::parseHeader(std::istream& file) {
    std::string line;
    header_ = PCDHeader(); // 重置header
    // 读取文件头直到DATA行
    while (std::getline(file, line)) {
        std::istringstream iss(line);
        std::string token;
        iss >> token;
        if (token == "#" || line.empty()) {
            continue; // 跳过注释和空行
        } else if (token == "VERSION") {
            iss >> header_.version;
        } else if (token == "FIELDS") {
            std::string field;
            while (iss >> field) {
                header_.fields.push_back(field);
                if (field == "intensity") {
                    header_.has_intensity = true;
                }
            }
        } else if (token == "SIZE") {
            int size;
            while (iss >> size) {
                header_.size.push_back(size);
            }
        } else if (token == "TYPE") {
            char type;
            while (iss >> type) {
                header_.type.push_back(type);
            }
        } else if (token == "COUNT") {
            int count;
            while (iss >> count) {
                header_.count.push_back(count);
            }
        } else if (token == "WIDTH") {
            iss >> header_.width;
        } else if (token == "HEIGHT") {
            iss >> header_.height;
        } else if (token == "VIEWPOINT") {
            float val;
            while (iss >> val) {
                header_.viewpoint.push_back(val);
            }
        } else if (token == "POINTS") {
            iss >> header_.points;
        } else if (token == "DATA") {
            iss >> header_.data;
            break; // 文件头解析结束
        }
    }
    // 验证必要的字段
    if (header_.version.empty() || header_.fields.empty() || 
        header_.size.empty() || header_.type.empty() || 
        header_.count.empty() || header_.data.empty()) {
        return false;
    }
    return true;
}

/**
*# .PCD v0.7 - Point Cloud Data file format
*VERSION 0.7
*FIELDS x y z rgb
*SIZE 4 4 4 4
*TYPE F F F U
*COUNT 1 1 1 1
*WIDTH 6305802
*HEIGHT 1
*VIEWPOINT 0 0 0 1 0 0 0
*POINTS 6305802
*DATA ascii
*/
bool PCDParser::parseASCII(std::istream& file, std::vector<PointXYZRGB>& points) {
    points.clear();
    points.reserve(header_.points);
    std::string line;
    while (std::getline(file, line)) {
        if (line.empty()) continue;
        std::istringstream iss(line);
        PointXYZRGB point;
        
        // 读取x, y, z坐标
        if (!(iss >> point.x >> point.y >> point.z)) {
            return false;
        }
        // 读取打包的 RGB 值
        uint32_t rgb_packed;
        if ((iss >> rgb_packed)) {
            // 从 0x00RRGGBB 中提取 R, G, B 分量
            point.r = (rgb_packed >> 16) & 0x0000FF;  // 取 R 分量
            point.g = (rgb_packed >> 8)  & 0x0000FF;  // 取 G 分量
            point.b = rgb_packed & 0x0000FF;
        } else {
            // 如果没有rgb，默认白色
            point.r = 255;
            point.g = 255;
            point.b = 255;
        }


        // 如果有点强度信息，也读取
        if (header_.has_intensity) {
            float intensity;
            if (!(iss >> intensity)) {
                return false;
            }
        }
        points.push_back(point);
        // 如果已经读取了足够的点，提前退出
        if (points.size() >= static_cast<size_t>(header_.points)) {
            break;
        }
    }
    return points.size() == static_cast<size_t>(header_.points);
}
bool PCDParser::parseBinary(std::istream& file, std::vector<PointXYZRGB>& points) {
    points.clear();
    points.reserve(header_.points);
    // 计算每个点占用的字节数
    size_t point_size = 0;
    for (size_t i = 0; i < header_.fields.size(); ++i) {
        point_size += header_.size[i] * header_.count[i];
    }
    // 读取所有点云数据
    std::vector<char> buffer(header_.points * point_size);
    file.read(buffer.data(), buffer.size());
    if (file.gcount() != static_cast<std::streamsize>(buffer.size())) {
        return false;
    }
    // 解析二进制数据
    for (size_t i = 0; i < header_.points; ++i) {
        const char* ptr = buffer.data() + i * point_size;
        PointXYZRGB point;
        
        // 假设前三个字段是x, y, z
        std::memcpy(&point.x, ptr, sizeof(float));
        ptr += sizeof(float);
        std::memcpy(&point.y, ptr, sizeof(float));
        ptr += sizeof(float);
        std::memcpy(&point.z, ptr, sizeof(float));

        std::memcpy(&point.r, ptr, sizeof(uint8_t));
        ptr += sizeof(uint8_t);
        std::memcpy(&point.g, ptr, sizeof(uint8_t));
        ptr += sizeof(uint8_t);
        std::memcpy(&point.b, ptr, sizeof(uint8_t));

        points.push_back(point);
    }
    return true;
}