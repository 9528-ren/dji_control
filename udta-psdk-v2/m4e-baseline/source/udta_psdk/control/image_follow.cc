#include "image_follow.h"

#include <algorithm>
#include <cmath>
#include <limits>

namespace udta {
namespace {

bool vehicle(TargetKind kind) {
    return kind == TargetKind::Car || kind == TargetKind::Truck || kind == TargetKind::Bus;
}

double axis_error(double low, double high, double source, double start, double end) {
    const auto invalid = std::numeric_limits<double>::quiet_NaN();
    if (!(low >= 0 && high <= 1 && high > low && start >= 0 &&
          end <= source && end > start && std::isfinite(source))) {
        return invalid;
    }
    const double center = ((low + high) * .5 * source - start) / (end - start);
    return center >= 0 && center <= 1 ? center - .5 : invalid;
}

}  // namespace

std::optional<FollowBox> FollowBox::from(std::int64_t observed_ms, std::int64_t sample_ns,
                                        TargetKind kind, bool zoom, int stop_percent,
                                        Rect box, double width, double height, Rect content) {
    const bool person = kind == TargetKind::Person;
    if ((!person && kind != TargetKind::Uav && !(vehicle(kind) && !zoom)) ||
        observed_ms <= 0 || sample_ns <= 0 || stop_percent < 1 || stop_percent > 90) {
        return std::nullopt;
    }
    const double x = axis_error(box.left, box.right, width, content.left, content.right);
    const double y = axis_error(box.top, box.bottom, height, content.top, content.bottom);
    if (!std::isfinite(x) || !std::isfinite(y)) {
        return std::nullopt;
    }
    const double content_width = content.right - content.left;
    const double content_height = content.bottom - content.top;
    const double w = (box.right - box.left) * width / content_width;
    const double h = (box.bottom - box.top) * height / content_height;
    const bool clipped = box.left * width <= content.left || box.top * height <= content.top ||
                         box.right * width >= content.right || box.bottom * height >= content.bottom;
    double size = h;
    if (vehicle(kind)) {
        size = std::max(w, h);
    } else if (!person && w * content_width >= h * content_height) {
        size = w;
    }
    return FollowBox{observed_ms, sample_ns, kind, zoom, stop_percent, x, y,
                     clipped ? std::numeric_limits<double>::infinity() : size};
}

double FollowBox::error() const {
    return std::max(std::abs(x_error), std::abs(y_error));
}

ImageFollow::ImageFollow(std::int64_t now_ms, const FollowBox& initial)
    : kind_(initial.kind), zoom_(initial.zoom), stop_percent_(initial.stop_percent),
      last_at_(now_ms), last_sample_(initial.sample_ns) {}

FollowStop ImageFollow::termination(const FollowBox* box, double pitch_deg) const {
    if (!box) {
        return FollowStop::None;
    }
    if (box->kind != kind_ || box->zoom != zoom_ || box->stop_percent != stop_percent_) {
        return FollowStop::ProfileChanged;
    }
    if (box->sample_ns < last_sample_) {
        return FollowStop::SampleReversed;
    }
    if (!std::isfinite(box->size)) {
        return FollowStop::Clipped;
    }
    if (box->size + 1e-9 >= box->stop_percent * .01) {
        return FollowStop::Reached;
    }
    return pitch_deg <= -87 && box->error() <= .03 ? FollowStop::Overhead : FollowStop::None;
}

HorizontalVelocity ImageFollow::update(std::int64_t now_ms, const FollowBox* box,
                                       double yaw_deg, double pitch_deg) {
    const double dt = std::clamp<std::int64_t>(now_ms - last_at_, 0, 200) / 1000.;
    last_at_ = now_ms;
    if (!box || box->observed_ms < 0 || now_ms < box->observed_ms ||
        now_ms - box->observed_ms > 450 || !std::isfinite(yaw_deg) || !std::isfinite(pitch_deg) ||
        termination(box, pitch_deg) != FollowStop::None) {
        return hold();
    }

    last_sample_ = box->sample_ns;
    if (pitch_deg <= -87 || box->error() >= .20) {
        return hold();
    }

    const bool person = kind_ == TargetKind::Person;
    const bool ground = person || vehicle(kind_);
    const double boost = ground ? motion_boost(now_ms, *box, pitch_deg) : 0;
    const double framing = std::min(1., (.20 - box->error()) / .15);
    const double ground_cruise = person ? .90 : 1.20;
    const double ground_max = person ? 3.2 : 3.;
    const double stop_fraction = box->size / (stop_percent_ * .01);
    const double speed = framing * (ground ? ground_cruise + (ground_max - ground_cruise) * boost
                                           : .8 * std::clamp((1 - stop_fraction) / .25, .2, 1.));
    const double heading = yaw_deg * (3.14159265358979323846 / 180);
    const double dn = speed * std::cos(heading) - velocity_.north;
    const double de = speed * std::sin(heading) - velocity_.east;
    const double delta = std::hypot(dn, de);
    double slew = .4;
    if (ground && std::hypot(velocity_.north, velocity_.east) > speed) {
        slew = 1.;
    } else if (ground && boost > 0) {
        slew = .8;
    }
    const double gain = delta == 0 ? 0 : std::min(1., slew * dt / delta);
    velocity_.north += gain * dn;
    velocity_.east += gain * de;
    return velocity_;
}

double ImageFollow::motion_boost(std::int64_t now_ms, const FollowBox& box, double pitch_deg) {
    if (now_ms - box.observed_ms > 400 || box.error() > .10 || pitch_deg < -65 || box.size < .025) {
        clear_motion();
        return 0;
    }
    if (box.sample_ns != motion_sample_) {
        const double seconds = (box.sample_ns - motion_sample_) * 1e-9;
        const bool continuous = motion_sample_ > 0 && seconds >= .04 && seconds <= .35 &&
                                motion_observed_at_ > 0 && now_ms - motion_observed_at_ <= 450 &&
                                std::abs(pitch_deg - motion_pitch_) <= 2.5;
        const double change = continuous ? std::log(motion_size_ / box.size) : 0;
        if (!continuous || std::abs(change) > .18 || change < -.018) {
            retreat_rate_ = 0;
            retreat_hits_ = 0;
        } else {
            const double rate = change / seconds;
            retreat_rate_ = .65 * retreat_rate_ + .35 * std::max(0., rate);
            retreat_hits_ = rate >= .045 ? std::min(3, retreat_hits_ + 1) : 0;
        }
        motion_sample_ = box.sample_ns;
        motion_observed_at_ = now_ms;
        motion_size_ = box.size;
        motion_pitch_ = pitch_deg;
    }
    return retreat_hits_ >= 3 ? std::clamp((retreat_rate_ - .045) / .215, 0., 1.) : 0;
}

void ImageFollow::clear_motion() {
    motion_sample_ = 0;
    motion_observed_at_ = 0;
    retreat_rate_ = 0;
    retreat_hits_ = 0;
}

HorizontalVelocity ImageFollow::hold() {
    clear_motion();
    velocity_ = {};
    return velocity_;
}

}  // namespace udta
