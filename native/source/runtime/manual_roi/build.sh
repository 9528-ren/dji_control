#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build
if pkg-config --exists opencv4; then
    opencv_flags=$(pkg-config --cflags --libs opencv4)
elif test -f /usr/local/include/opencv4/opencv2/core.hpp && test -e /usr/local/lib/libopencv_imgproc.so; then
    opencv_flags='-I/usr/local/include/opencv4 -L/usr/local/lib -Wl,-rpath,/usr/local/lib -lopencv_imgproc -lopencv_core'
else
    echo 'OpenCV headers/libraries not found' >&2
    exit 1
fi
c++ -std=c++14 -O2 -fPIC -shared RoiBackend.cc -o build/libm3_roi_tracker.so $opencv_flags $(pkg-config --cflags --libs libavcodec libavutil libswscale) -pthread
