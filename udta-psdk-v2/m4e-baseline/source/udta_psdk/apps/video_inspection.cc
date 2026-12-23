#include "video_inspection.h"

#include <json-c/json.h>
#include <opencv2/core.hpp>
#include <opencv2/videoio.hpp>

#include <cmath>
#include <cstdint>
#include <map>
#include <optional>
#include <stdexcept>
#include <utility>

json_object* inspect_video(const std::filesystem::path& path) {
    if (!std::filesystem::is_regular_file(path)) {
        throw std::runtime_error("Expected a saved video file: " + path.string());
    }
    cv::VideoCapture video(path.string(), cv::CAP_FFMPEG);
    if (!video.isOpened()) {
        throw std::runtime_error("Cannot open saved video: " + path.string());
    }

    const double declared_count = video.get(cv::CAP_PROP_FRAME_COUNT);
    const double fps = video.get(cv::CAP_PROP_FPS);
    const bool has_declared_count = std::isfinite(declared_count)
        && declared_count >= 1 && declared_count < 0x1p63
        && std::trunc(declared_count) == declared_count;
    std::map<std::pair<int, int>, std::int64_t> sizes;
    std::int64_t frames = 0;
    std::int64_t repeated_timestamps = 0;
    std::int64_t backwards_timestamps = 0;
    std::int64_t timestamp_samples = 0;
    std::optional<double> first_ms;
    std::optional<double> previous_ms;
    cv::Mat frame;
    while (video.read(frame)) {
        if (frame.empty()) {
            throw std::runtime_error("Decoder returned an empty frame: " + path.string());
        }
        ++frames;
        ++sizes[{frame.cols, frame.rows}];
        const double position_ms = video.get(cv::CAP_PROP_POS_MSEC);
        if (!std::isfinite(position_ms) || position_ms < 0) {
            continue;
        }
        ++timestamp_samples;
        if (!first_ms) {
            first_ms = position_ms;
        }
        if (previous_ms) {
            repeated_timestamps += position_ms == *previous_ms;
            backwards_timestamps += position_ms < *previous_ms;
        }
        previous_ms = position_ms;
    }
    if (frames == 0) {
        throw std::runtime_error("Video yielded no decoded frames: " + path.string());
    }

    auto* result = json_object_new_object();
    const auto expected = has_declared_count ? static_cast<std::int64_t>(declared_count) : 0;
    json_object_object_add(result, "decoded_frames", json_object_new_int64(frames));
    json_object_object_add(result, "declared_frames",
                           has_declared_count ? json_object_new_int64(expected) : nullptr);
    json_object_object_add(result, "decoded_matches_declared",
                           has_declared_count ? json_object_new_boolean(expected == frames) : nullptr);
    json_object_object_add(result, "nominal_fps",
                           std::isfinite(fps) && fps > 0 ? json_object_new_double(fps) : nullptr);
    auto* dimensions = json_object_new_array();
    for (const auto& [size, count] : sizes) {
        auto* resolution = json_object_new_object();
        json_object_object_add(resolution, "width", json_object_new_int(size.first));
        json_object_object_add(resolution, "height", json_object_new_int(size.second));
        json_object_object_add(resolution, "frames", json_object_new_int64(count));
        json_object_array_add(dimensions, resolution);
    }
    json_object_object_add(result, "decoded_dimensions", dimensions);
    auto* timing = json_object_new_object();
    json_object_object_add(timing, "valid_samples", json_object_new_int64(timestamp_samples));
    json_object_object_add(timing, "repeated", json_object_new_int64(repeated_timestamps));
    json_object_object_add(timing, "backwards", json_object_new_int64(backwards_timestamps));
    json_object_object_add(timing, "first_ms",
                           first_ms ? json_object_new_double(*first_ms) : nullptr);
    json_object_object_add(timing, "last_ms",
                           previous_ms ? json_object_new_double(*previous_ms) : nullptr);
    json_object_object_add(result, "decoder_positions", timing);
    return result;
}
