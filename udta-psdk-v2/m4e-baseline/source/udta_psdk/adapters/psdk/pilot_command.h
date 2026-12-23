#pragma once

#include "flight_runtime.h"

#include <array>
#include <string_view>

namespace udta {

struct DisplayedTarget {
    std::uint64_t epoch = 0;
    std::uint64_t id = 0;
    int class_id = -1;
    FollowObservation observation;
};

// Dispatch on the PSDK flight worker. Resolve latest from the aircraft's own
// published detection data. The operator's message names a target and the
// profile they saw, with no coordinates or speed supplied by the message.
FollowStatus authorize_displayed_target(PsdkFlightRuntime& runtime,
                                         const std::array<std::string_view, 4>& fields,
                                         const DisplayedTarget& latest);

}  // namespace udta
