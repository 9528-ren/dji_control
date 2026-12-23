#ifndef PCD_PARSER_H
#define PCD_PARSER_H

#include <vector>
#include <string>
#include <fstream>
#include "ztgeographycoordinatetransform.h"
#include <Eigen/Dense>
#include <cstdint>
#include "common_point_types.h"

class PCDParser {
public:
    struct PCDHeader {
        std::string version;
        std::vector<std::string> fields;
        std::vector<int> size;
        std::vector<char> type;
        std::vector<int> count;
        int width = 0;
        int height = 0;
        std::vector<float> viewpoint;
        int points = 0;
        std::string data;  // "ascii" or "binary"
        bool has_intensity = false;
    };

    Eigen::Matrix4f getMatrix4f(float x, float y, float z, float roll, float pitch, float yaw);

    bool loadFromFileWithTransform(const std::string& file_path, std::vector<PointXYZRGB>& points);

    bool loadFromFile(const std::string& file_path, std::vector<PointXYZRGB>& points);

private:
    bool parseHeader(std::istream& file);
    bool parseASCII(std::istream& file, std::vector<PointXYZRGB>& points);
    bool parseBinary(std::istream& file, std::vector<PointXYZRGB>& points);

    PCDHeader header_;
};

#endif // PCD_PARSER_H
