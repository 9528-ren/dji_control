#pragma once

#include <cstdint>
#include <optional>

namespace udta {

enum class TargetKind { Person, Car, Truck, Bus, Uav };

struct Rect {
    double left;
    double top;
    double right;
    double bottom;
};

struct FollowBox {
    std::int64_t observed_ms;
    std::int64_t sample_ns;
    TargetKind kind;
    bool zoom;
    int stop_percent;
    double x_error;
    double y_error;
    double size;

    static std::optional<FollowBox> from(std::int64_t observed_ms, std::int64_t sample_ns,
                                         TargetKind kind, bool zoom, int stop_percent,
                                         Rect normalized_box, double width, double height, Rect content);
    double error() const;
};

enum class FollowStop { None, Clipped, Reached, Overhead, ProfileChanged, SampleReversed };

struct HorizontalVelocity {
    double north = 0;
    double east = 0;
};

// Equivalent of the RC ImageFollow controller. The flight task owns identity,
// authorization, observation freshness, and latching terminal stop decisions.
class ImageFollow {
public:
    ImageFollow(std::int64_t now_ms, const FollowBox& initial);
    FollowStop termination(const FollowBox* box, double pitch_deg) const;
    HorizontalVelocity update(std::int64_t now_ms, const FollowBox* box,
                              double yaw_deg, double pitch_deg);

private:
    HorizontalVelocity hold();
    double motion_boost(std::int64_t now_ms, const FollowBox& box, double pitch_deg);
    void clear_motion();
    TargetKind kind_;
    bool zoom_;
    int stop_percent_;
    std::int64_t last_at_;
    std::int64_t last_sample_;
    std::int64_t motion_sample_ = 0;
    std::int64_t motion_observed_at_ = 0;
    double motion_size_ = 0;
    double motion_pitch_ = 0;
    double retreat_rate_ = 0;
    int retreat_hits_ = 0;
    HorizontalVelocity velocity_;
};

}  // namespace udta
