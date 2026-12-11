cmake_minimum_required(VERSION 3.10)

# 设置项目名称
project(ZtGeographyCoordinateTransformTest)

# 设置 C++ 标准
set(CMAKE_CXX_STANDARD 11)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# 查找 GoogleTest 包
find_package(GTest REQUIRED)

# 设置源代码目录
set(MAIN_SOURCE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp)
set(TEST_SOURCE_DIR ${CMAKE_CURRENT_SOURCE_DIR})

# 设置包含目录
include_directories(
    ${GTEST_INCLUDE_DIRS}
    ${MAIN_SOURCE_DIR}/pcd/include
    ${MAIN_SOURCE_DIR}
)

# 添加可执行文件
add_executable(test_ztgeographycoordinatetransform 
    ${TEST_SOURCE_DIR}/test_ztgeographycoordinatetransform.cpp
    ${MAIN_SOURCE_DIR}/pcd/src/ztgeographycoordinatetransform.cpp
)

# 链接库
target_link_libraries(test_ztgeographycoordinatetransform 
    ${GTEST_LIBRARIES} 
    pthread
    m  # 数学库
)

# 添加测试
enable_testing()
add_test(NAME ZtGeographyCoordinateTransformTest 
         COMMAND test_ztgeographycoordinatetransform)
