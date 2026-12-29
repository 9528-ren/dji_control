#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
if pkg-config --exists opencv4; then
    opencv_flags=$(pkg-config --cflags --libs opencv4)
else
    opencv_flags='-I/usr/local/include/opencv4 -L/usr/local/lib -Wl,-rpath,/usr/local/lib -lopencv_imgproc -lopencv_core'
fi
c++ -std=c++14 -O2 tests/manual_region_test.cc runtime/manual_roi/RoiBackend.cc -o /tmp/m3-manual-region-test $opencv_flags $(pkg-config --cflags --libs libavcodec libavutil libswscale) -pthread
/tmp/m3-manual-region-test
