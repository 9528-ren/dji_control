# For more information about using CMake with Android Studio, read the
# documentation: https://d.android.com/studio/projects/add-native-code.html

# Sets the minimum version of CMake required to build the native library.

cmake_minimum_required(VERSION 3.10.2)

# Declares and names the project.

project("rtk")

# Creates and names a library, sets it as either STATIC
# or SHARED, and provides the relative paths to its source code.
# You can define multiple libraries, and CMake builds them for you.
# Gradle automatically packages shared libraries with your APK.
include_directories(include)
include_directories(${CMAKE_SOURCE_DIR}/eigen)

# Searches for a specified prebuilt library and stores the path as a
# variable. Because CMake includes system libraries in the search path by
# default, you only need to specify the name of the public NDK library
# you want to add. CMake verifies that the library exists before
# completing its build.

find_library( # Sets the name of the path variable.
        log-lib

        # Specifies the name of the NDK library that
        # you want CMake to locate.
        log)

add_library(
        maicro_rtk
        SHARED
        IMPORTED
)
set_target_properties(
        maicro_rtk
        PROPERTIES
        IMPORTED_LOCATION
        ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libmaicro_rtk.so
)

# Add ztgeography library
add_library(
        ztgeography
        SHARED
        ztgeography_jni.cpp
        pcd/src/ztgeographycoordinatetransform.cpp
)

# Include directories for ztgeography
target_include_directories(ztgeography PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/pcd/include
        ${CMAKE_SOURCE_DIR}/eigen
)

# Link libraries for ztgeography
target_link_libraries(ztgeography
        ${log-lib}
)

# Add pcd_parser library
add_library(
        pcd_parser
        SHARED
        pcd_parser_jni.cpp
        pcd/src/pcd_parser.cpp
)

# Include directories for pcd_parser
target_include_directories(pcd_parser PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/pcd/include
        ${CMAKE_SOURCE_DIR}/eigen
)

# Link libraries for pcd_parser
target_link_libraries(pcd_parser PRIVATE
        ${log-lib}
        ztgeography
)

add_library(pcd_compressor
    SHARED
    compress_data_jni.cpp
    pcd/src/compress_data.cpp
)

target_include_directories(pcd_compressor PRIVATE
    ${CMAKE_SOURCE_DIR}/pcd/include
    ${JNI_INCLUDE_DIRS}
)

target_link_libraries(pcd_compressor
    ${log-lib}
)

add_library( # Sets the name of the library.
        rtk

        # Sets the library as a shared library.
        SHARED

        # Provides a relative path to your source file(s).
        native-lib.cpp)

# Specifies libraries CMake should link to your target library. You
# can link multiple libraries, such as libraries you define in this
# build script, prebuilt third-party libraries, or system libraries.

target_link_libraries( # Specifies the target library.
        rtk
        maicro_rtk
        # Links the target library to the log library
        # included in the NDK.
        ${log-lib})