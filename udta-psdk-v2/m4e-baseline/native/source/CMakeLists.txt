cmake_minimum_required(VERSION 3.5)
project(m3_widget_gimbal CXX C)

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -std=gnu99")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS}")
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
    message(STATUS "Vision: native TensorRT backend loaded on demand through runtime ABI (no cross GPU link)")
endif()

# ==================== 三维建图模块(整合自 PointMeasure3D) ====================
# module/pm3d 为修复后的算法 core, 依赖 OpenCV + Eigen + Sophus(头文件库, 已 vendored)。
# 交叉工具链无 OpenCV, 故与推理同为可选: 默认关闭时 ReconService 为空壳,
# MAP 指令回 ERR,nomap; 原生编译加 -DMAICRO_ENABLE_RECON=ON 启用。
option(MAICRO_ENABLE_RECON "Enable 3D reconstruction (native build, needs OpenCV)" OFF)
file(GLOB_RECURSE MODULES_RECON_SRC module/recon/*.c*)
set(MAICRO_RECON_LIBS "")
set(PM3D_SRC "")
if(MAICRO_ENABLE_RECON)
    find_package(OpenCV REQUIRED)
    # 设备无系统 Eigen 时可传 -DEIGEN3_INCLUDE_DIR=<vendored 路径> 覆盖。
    set(EIGEN3_INCLUDE_DIR "" CACHE PATH "Override Eigen3 include dir (vendored fallback)")
    if(NOT EIGEN3_INCLUDE_DIR)
        find_package(Eigen3 REQUIRED)
    endif()
    include_directories(${OpenCV_INCLUDE_DIRS})
    include_directories(${EIGEN3_INCLUDE_DIR})
    include_directories(module/pm3d)          # pm3d/... 头
    include_directories(3rd_party/sophus)     # sophus/... 头
    include_directories(3rd_party/fmt/include) # Sophus 依赖 fmt
    include_directories(module/pm3d/glog)     # glog 兼容层 -> MaicroLogger
    # SPDLOG_FMT_EXTERNAL: 让 spdlog 也用 vendored fmt8, 避免其 bundled fmt7
    # 与 Sophus 所需 fmt8 两套 fmt 混用导致 format_system_error 签名冲突。
    add_definitions(-DMAICRO_HAS_RECON=1 -DFMT_HEADER_ONLY=1 -DSPDLOG_FMT_EXTERNAL=1)
    file(GLOB PM3D_SRC module/pm3d/src/*.cpp)
    set(MAICRO_RECON_LIBS ${OpenCV_LIBS})
    message(STATUS "Recon: 3D reconstruction ENABLED")
else()
    message(STATUS "Recon: disabled (MAP protocol stub only)")
endif()

set(APP_NAME m3_widget_gimbal)
add_executable(${APP_NAME} app/m3_widget_gimbal.cc
    ${COM_SRC} ${MODULES_CONF_SRC} ${MODULES_VEHICLE_SRC}
    ${MODULES_CONTROLLER_SRC} ${MODULES_WIDGET_SRC} ${MODULES_PIPELINE_SRC}
    ${MODULES_MOP_SRC} ${MODULES_VISION_SRC} ${MODULES_RECON_SRC} ${PM3D_SRC}
    ${PSDK_OSAL_SRC} ${PSDK_HAL_SRC})

# The UDTA controller uses C++17 (optional and clamp).
target_compile_features(${APP_NAME} PRIVATE cxx_std_17)
target_sources(${APP_NAME} PRIVATE module/udta/image_follow.cc)

target_link_libraries(${APP_NAME} ${DJI_PSDK_LIBS} ${COM_LIBS} ${MAICRO_VISION_LIBS} ${MAICRO_RECON_LIBS})
