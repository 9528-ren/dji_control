cmake_minimum_required(VERSION 3.5)
project(m3_widget_gimbal CXX C)

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -std=gnu99")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -std=c++14")
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
add_definitions(-D_GNU_SOURCE -DSYSTEM_ARCH_LINUX)

if(NOT PSDK_ROOT)
    set(PSDK_ROOT /home/dji/test_nat/Payload-SDK-3.18.0)
endif()
set(PSDK_PLATFORM ${PSDK_ROOT}/samples/sample_c/platform/linux)
message(STATUS "PSDK root: ${PSDK_ROOT}")

include_directories(3rd_party/spdlog-1.8.2/include)
include_directories(${PSDK_ROOT}/psdk_lib/include)
include_directories(${PSDK_PLATFORM}/common)
include_directories(${PSDK_PLATFORM}/manifold3)
include_directories(common)
include_directories(module)

link_directories(${PSDK_ROOT}/psdk_lib/lib/aarch64-linux-gnu-gcc)

file(GLOB_RECURSE COM_SRC common/*.c*)
file(GLOB_RECURSE MODULES_CONF_SRC module/conf/*.c*)
file(GLOB_RECURSE MODULES_VEHICLE_SRC module/vehicle/*.c*)
file(GLOB_RECURSE MODULES_CONTROLLER_SRC module/controller/*.c*)
file(GLOB_RECURSE MODULES_WIDGET_SRC module/widget/*.c*)
file(GLOB_RECURSE MODULES_PIPELINE_SRC module/pipeline/*.c*)
file(GLOB_RECURSE MODULES_MOP_SRC module/mop/*.c*)
file(GLOB_RECURSE MODULES_VISION_SRC module/vision/*.c*)
file(GLOB PSDK_OSAL_SRC ${PSDK_PLATFORM}/common/osal/*.c)
file(GLOB PSDK_HAL_SRC ${PSDK_PLATFORM}/manifold3/hal/*.c)

set(COM_LIBS pthread m dl)
set(DJI_PSDK_LIBS libpayloadsdk.a)

# ==================== 视觉模块可选依赖 ====================
# 拉流(RGB 帧)与画框(SendAiMetaToPilot)只依赖 PSDK, 任何环境都能编。
# 真实推理需要 OpenCV + TensorRT/CUDA, 而**交叉工具链里没有这两者**
# (nx_toolchains 下无 opencv2 头与 libopencv_*; CUDA/TensorRT 也无法交叉链接)。
# 因此默认关闭推理: 交叉编译可通过、拉流与画框通路可联调;
# 在妙算3上原生编译时加 -DMAICRO_ENABLE_TENSORRT=ON 打开完整功能。
option(MAICRO_ENABLE_TENSORRT "Enable YOLO/TensorRT inference (native build on Manifold3 only)" OFF)
set(MAICRO_VISION_LIBS "")
if(MAICRO_ENABLE_TENSORRT)
    find_package(OpenCV REQUIRED)
    # YOLO 封装库与头文件路径, 按实际部署位置传入
    set(YOLO_DEPLOY_ROOT "" CACHE PATH "Path to yolov5_deploy (contains include/ and lib/)")
    if(NOT YOLO_DEPLOY_ROOT)
        message(FATAL_ERROR "MAICRO_ENABLE_TENSORRT=ON requires -DYOLO_DEPLOY_ROOT=<path>")
    endif()
    include_directories(${OpenCV_INCLUDE_DIRS})
    include_directories(${YOLO_DEPLOY_ROOT}/include)
    link_directories(${YOLO_DEPLOY_ROOT}/lib)
    add_definitions(-DMAICRO_HAS_TENSORRT=1)
    set(MAICRO_VISION_LIBS ${OpenCV_LIBS} yolo_trt)
    message(STATUS "Vision: TensorRT inference ENABLED")
else()
    message(STATUS "Vision: inference disabled (stream + box path only)")
endif()

set(APP_NAME m3_widget_gimbal)
add_executable(${APP_NAME} app/m3_widget_gimbal.cc
    ${COM_SRC} ${MODULES_CONF_SRC} ${MODULES_VEHICLE_SRC}
    ${MODULES_CONTROLLER_SRC} ${MODULES_WIDGET_SRC} ${MODULES_PIPELINE_SRC}
    ${MODULES_MOP_SRC} ${MODULES_VISION_SRC}
    ${PSDK_OSAL_SRC} ${PSDK_HAL_SRC})

target_link_libraries(${APP_NAME} ${DJI_PSDK_LIBS} ${COM_LIBS} ${MAICRO_VISION_LIBS})
