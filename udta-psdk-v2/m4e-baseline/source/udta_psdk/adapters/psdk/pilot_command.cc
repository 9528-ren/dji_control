#include "pilot_command.h"

#include <charconv>
#include <system_error>

namespace udta {
namespace {

template<typename T>
bool parse_unsigned(std::string_view text, T& value) {
    if (text.empty()) {
        return false;
    }
    const auto* end = text.data() + text.size();
    const auto result = std::from_chars(text.data(), end, value, 10);
    return result.ec == std::errc{} && result.ptr == end;
}

}  // namespace

FollowStatus authorize_displayed_target(PsdkFlightRuntime& runtime,
                                         const std::array<std::string_view, 4>& fields,
                                         const DisplayedTarget& latest) {
    std::uint64_t epoch = 0;
    std::uint64_t id = 0;
    unsigned class_id = 0;
    unsigned stop_percent = 0;
    if (!parse_unsigned(fields[0], epoch) || !parse_unsigned(fields[1], id) ||
        !parse_unsigned(fields[2], class_id) || !parse_unsigned(fields[3], stop_percent) ||
        epoch == 0 || id == 0 || class_id > 255 || stop_percent < 1 || stop_percent > 90 ||
        latest.epoch != epoch || latest.id != id ||
        latest.class_id != static_cast<int>(class_id) || !latest.observation.box ||
        latest.observation.box->stop_percent != static_cast<int>(stop_percent)) {
        return FollowStatus::TargetChanged;
    }

    const auto selection = runtime.select(latest.observation);
    if (!selection) {
        return FollowStatus::InterlockFailed;
    }
    return runtime.authorize(*selection, latest.observation);
}

}  // namespace udta
