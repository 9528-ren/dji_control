// test_ztgeographycoordinatetransform.cpp
#include <gtest/gtest.h>
#include <cmath>
#include "../../../../main/cpp/pcd/include/ztgeographycoordinatetransform.h"

class ZtGeographyCoordinateTransformTest : public ::testing::Test {
protected:
    void SetUp() override {
        // 初始化测试数据
        // 北京天安门坐标 (WGS84)
        beijing_lat = 39.9087;
        beijing_lon = 116.3975;
        
        // 上海外滩坐标 (WGS84)
        shanghai_lat = 31.2304;
        shanghai_lon = 121.4737;
        
        // 广州塔坐标 (WGS84)
        guangzhou_lat = 23.1140;
        guangzhou_lon = 113.3240;
    }

    // 比较两个双精度浮点数是否在允许的误差范围内相等
    bool isApproxEqual(double a, double b, double epsilon = 1e-6) {
        return std::fabs(a - b) < epsilon;
    }

    // 测试数据
    double beijing_lat, beijing_lon;
    double shanghai_lat, shanghai_lon;
    double guangzhou_lat, guangzhou_lon;
};

// 测试UTM投影的正反转换
TEST_F(ZtGeographyCoordinateTransformTest, UTMProjectionTest) {
    ZtGeographyCoordinateTransform transform('u');
    double x, y, lat, lon;
    
    // 测试北京坐标的UTM投影
    ASSERT_TRUE(transform.BL2XY(beijing_lat, beijing_lon, x, y));
    ASSERT_TRUE(transform.XY2BL(x, y, lat, lon));
    
    // 验证转换后的经纬度与原始值接近
    EXPECT_TRUE(isApproxEqual(lat, beijing_lat, 1e-6));
    EXPECT_TRUE(isApproxEqual(lon, beijing_lon, 1e-6));
}

// 测试高斯-克吕格投影的正反转换
TEST_F(ZtGeographyCoordinateTransformTest, GaussKrugerProjectionTest) {
    ZtGeographyCoordinateTransform transform('g');
    double x, y, lat, lon;
    
    // 测试上海坐标的高斯-克吕格投影
    ASSERT_TRUE(transform.BL2XY(shanghai_lat, shanghai_lon, x, y));
    ASSERT_TRUE(transform.XY2BL(x, y, lat, lon));
    
    // 验证转换后的经纬度与原始值接近
    EXPECT_TRUE(isApproxEqual(lat, shanghai_lat, 1e-6));
    EXPECT_TRUE(isApproxEqual(lon, shanghai_lon, 1e-6));
}

// 测试兰伯特等角圆锥投影的正反转换
TEST_F(ZtGeographyCoordinateTransformTest, LambertProjectionTest) {
    ZtGeographyCoordinateTransform transform('l');
    double x, y, lat, lon;
    
    // 测试广州坐标的兰伯特投影
    ASSERT_TRUE(transform.BL2XY(guangzhou_lat, guangzhou_lon, x, y));
    ASSERT_TRUE(transform.XY2BL(x, y, lat, lon));
    
    // 验证转换后的经纬度与原始值接近
    EXPECT_TRUE(isApproxEqual(lat, guangzhou_lat, 1e-6));
    EXPECT_TRUE(isApproxEqual(lon, guangzhou_lon, 1e-6));
}

// 测试地心坐标与经纬度高程的相互转换
TEST_F(ZtGeographyCoordinateTransformTest, BLH_XYZ_ConversionTest) {
    ZtGeographyCoordinateTransform transform('u');
    double x, y, z, lat, lon, ht;
    
    // 设置一个测试点（北京，高度100米）
    double test_lat = beijing_lat;
    double test_lon = beijing_lon;
    double test_ht = 100.0; // 100米
    
    // 经纬度高程转地心坐标
    ASSERT_TRUE(transform.BLH2XYZ(test_lat, test_lon, test_ht, x, y, z));
    
    // 地心坐标转回经纬度高程
    double converted_lat, converted_lon, converted_ht;
    ASSERT_TRUE(transform.XYZ2BLH(x, y, z, converted_lat, converted_lon, converted_ht));
    
    // 验证转换后的值与原始值接近
    EXPECT_TRUE(isApproxEqual(converted_lat, test_lat, 1e-6));
    EXPECT_TRUE(isApproxEqual(converted_lon, test_lon, 1e-6));
    EXPECT_TRUE(isApproxEqual(converted_ht, test_ht, 1e-3)); // 高度允许更大误差
}

// 测试不同投影类型下的坐标转换
TEST_F(ZtGeographyCoordinateTransformTest, DifferentProjectionComparison) {
    // 创建不同投影类型的转换器
    ZtGeographyCoordinateTransform utm('u');
    ZtGeographyCoordinateTransform gk('g');
    ZtGeographyCoordinateTransform lambert('l');
    
    double utm_x, utm_y, gk_x, gk_y, lcc_x, lcc_y;
    double lat, lon;
    
    // 将北京坐标转换为不同投影
    ASSERT_TRUE(utm.BL2XY(beijing_lat, beijing_lon, utm_x, utm_y));
    ASSERT_TRUE(gk.BL2XY(beijing_lat, beijing_lon, gk_x, gk_y));
    ASSERT_TRUE(lambert.BL2XY(beijing_lat, beijing_lon, lcc_x, lcc_y));
    
    // 验证不同投影的坐标不同（因为投影方式不同）
    EXPECT_FALSE(isApproxEqual(utm_x, gk_x) && isApproxEqual(utm_y, gk_y));
    EXPECT_FALSE(isApproxEqual(utm_x, lcc_x) && isApproxEqual(utm_y, lcc_y));
    EXPECT_FALSE(isApproxEqual(gk_x, lcc_x) && isApproxEqual(gk_y, lcc_y));
    
    // 验证可以正确转回原始经纬度
    double converted_lat, converted_lon;
    ASSERT_TRUE(utm.XY2BL(utm_x, utm_y, converted_lat, converted_lon));
    EXPECT_TRUE(isApproxEqual(converted_lat, beijing_lat, 1e-6));
    EXPECT_TRUE(isApproxEqual(converted_lon, beijing_lon, 1e-6));
}

int main(int argc, char **argv) {
    ::testing::InitGoogleTest(&argc, argv);
    return RUN_ALL_TESTS();
}