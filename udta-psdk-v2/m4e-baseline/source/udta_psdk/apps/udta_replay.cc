#include <json-c/json.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <limits>
#include <map>
#include <memory>
#include <optional>
#include <stdexcept>
#include <string>
#include <tuple>
#include <utility>
#include <vector>

#ifdef UDTA_REPLAY_WITH_VIDEO
#include "video_inspection.h"
#endif

namespace {

using Json = std::unique_ptr<json_object, decltype(&json_object_put)>;
using FrameKey = std::tuple<std::string, std::int64_t, std::int64_t>;
using Counts = std::map<std::string, std::int64_t>;

constexpr const char* kObservationFields[] = {
    "mode", "camera_live", "protocol", "source_size", "content_box", "objects",
    "uav_proposals", "locked", "track_id", "state", "selection_epoch", "control_profile",
};

struct IndexedFrame {
    Json detail{nullptr, json_object_put};
    bool duplicate = false;
};

using FrameIndex = std::map<FrameKey, IndexedFrame>;

struct Recording {
    FrameIndex frames;
    FrameIndex consumed;
    Counts events;
    Counts unkeyed;
    Counts versions;
    Counts exit_reasons;
    std::vector<std::string> exit_sequence;
    std::vector<std::int64_t> invalid_lines;
};

json_object* member(json_object* object, const char* name) {
    return json_object_object_get(object, name);
}

std::string string_value(json_object* value, const char* fallback = "") {
    if (!json_object_is_type(value, json_type_string)) {
        return fallback;
    }
    return std::string(json_object_get_string(value), json_object_get_string_len(value));
}

std::optional<FrameKey> frame_key(json_object* detail) {
    const auto session = string_value(member(detail, "board_id"));
    auto* seq = member(detail, "seq");
    auto* decoded = member(detail, "decoded_at_monotonic_ns");
    if (session.empty() || !json_object_is_type(seq, json_type_int)
        || !json_object_is_type(decoded, json_type_int)) {
        return std::nullopt;
    }
    const auto sequence = json_object_get_int64(seq);
    const auto timestamp = json_object_get_int64(decoded);
    if (sequence < 0 || timestamp < 0
        || json_object_get_uint64(seq) > std::uint64_t(std::numeric_limits<std::int64_t>::max())
        || json_object_get_uint64(decoded) > std::uint64_t(std::numeric_limits<std::int64_t>::max())) {
        return std::nullopt;
    }
    return FrameKey(session, sequence, timestamp);
}

void index_frame(Recording& recording, FrameIndex& index, const std::string& event,
                 json_object* detail) {
    const auto key = frame_key(detail);
    if (!key) {
        ++recording.unkeyed[event];
        return;
    }
    auto [position, inserted] = index.try_emplace(*key);
    if (inserted) {
        position->second.detail.reset(json_object_get(detail));
    } else {
        position->second.duplicate = true;
    }
}

Recording read_recording(const std::filesystem::path& path) {
    if (!std::filesystem::is_regular_file(path)) {
        throw std::runtime_error("Expected a saved recording file: " + path.string());
    }
    std::ifstream input(path);
    if (!input) {
        throw std::runtime_error("Cannot read " + path.string());
    }
    std::unique_ptr<json_tokener, decltype(&json_tokener_free)> parser(
        json_tokener_new(), json_tokener_free);
    if (!parser) {
        throw std::bad_alloc();
    }
    json_tokener_set_flags(parser.get(), JSON_TOKENER_STRICT | JSON_TOKENER_VALIDATE_UTF8);
    Recording result;
    std::string line;
    for (std::int64_t line_number = 1; std::getline(input, line); ++line_number) {
        if (line.find_first_not_of(" \t\r") == std::string::npos) {
            continue;
        }
        if (line.size() > std::size_t(std::numeric_limits<int>::max())) {
            result.invalid_lines.push_back(line_number);
            continue;
        }
        json_tokener_reset(parser.get());
        Json row(json_tokener_parse_ex(parser.get(), line.data(), static_cast<int>(line.size())),
                 json_object_put);
        if (json_tokener_get_error(parser.get()) != json_tokener_success
            || json_tokener_get_parse_end(parser.get()) != line.size()
            || !json_object_is_type(row.get(), json_type_object)) {
            result.invalid_lines.push_back(line_number);
            continue;
        }
        auto* event_value = member(row.get(), "event");
        json_object* detail = nullptr;
        if (!json_object_object_get_ex(row.get(), "detail", &detail)) {
            detail = row.get();
        }
        if (!json_object_is_type(event_value, json_type_string)
            || !json_object_is_type(detail, json_type_object)) {
            result.invalid_lines.push_back(line_number);
            continue;
        }
        const auto event = string_value(event_value);
        ++result.events[event];
        if (event == "frame") {
            index_frame(result, result.frames, event, detail);
        } else if (event == "frame_consumed") {
            index_frame(result, result.consumed, event, detail);
        } else if (event == "session_open") {
            ++result.versions[string_value(member(detail, "app_version"), "unknown")];
        } else if (event == "image_follow_exit") {
            auto reason = string_value(member(detail, "reason"), "unknown");
            ++result.exit_reasons[reason];
            result.exit_sequence.push_back(std::move(reason));
        }
    }
    if (!input.eof()) {
        throw std::runtime_error("Reading failed: " + path.string());
    }
    return result;
}

void set_integer(json_object* output, const char* name, std::int64_t value) {
    json_object_object_add(output, name, json_object_new_int64(value));
}

json_object* counts_json(const Counts& counts) {
    auto* output = json_object_new_object();
    for (const auto& [name, value] : counts) {
        set_integer(output, name.c_str(), value);
    }
    return output;
}

const IndexedFrame* unique_frame(const FrameIndex& index, const FrameKey& key) {
    const auto found = index.find(key);
    return found != index.end() && !found->second.duplicate ? &found->second : nullptr;
}

json_object* summarize(const Recording& recording) {
    Counts lenses;
    Counts locked;
    std::int64_t ambiguous_frames = 0;
    for (const auto& [key, frame] : recording.frames) {
        if (frame.duplicate) {
            ++ambiguous_frames;
            continue;
        }
        auto* lens = member(frame.detail.get(), "rc_lens");
        if (json_object_is_type(lens, json_type_string)) {
            ++lenses[string_value(lens)];
        }
        auto* target = member(frame.detail.get(), "locked");
        if (json_object_is_type(target, json_type_object)) {
            ++locked[string_value(member(target, "kind"), "unknown")];
        }
    }

    std::int64_t ambiguous_consumed = 0;
    std::int64_t matched = 0;
    std::int64_t unmatched = 0;
    std::vector<double> ages;
    for (const auto& [key, frame] : recording.consumed) {
        if (frame.duplicate) {
            ++ambiguous_consumed;
            continue;
        }
        if (!unique_frame(recording.frames, key)) {
            ++unmatched;
            continue;
        }
        ++matched;
        auto* age = member(frame.detail.get(), "age_ms");
        if (json_object_is_type(age, json_type_int) || json_object_is_type(age, json_type_double)) {
            const auto ms = json_object_get_double(age);
            if (std::isfinite(ms) && ms >= 0) {
                ages.push_back(ms);
            }
        }
    }

    auto* output = json_object_new_object();
    json_object_object_add(output, "versions", counts_json(recording.versions));
    json_object_object_add(output, "events", counts_json(recording.events));
    json_object_object_add(output, "unkeyed_records", counts_json(recording.unkeyed));
    auto* invalid = json_object_new_array();
    for (const auto number : recording.invalid_lines) {
        json_object_array_add(invalid, json_object_new_int64(number));
    }
    json_object_object_add(output, "invalid_record_lines", invalid);
    set_integer(output, "unique_frame_keys",
                static_cast<std::int64_t>(recording.frames.size()) - ambiguous_frames);
    set_integer(output, "ambiguous_frame_keys", ambiguous_frames);
    set_integer(output, "ambiguous_consumed_keys", ambiguous_consumed);
    set_integer(output, "consumed_with_matching_frame", matched);
    set_integer(output, "consumed_without_matching_frame", unmatched);
    set_integer(output, "consumed_frame_age_samples", ages.size());
    json_object* p95 = nullptr;
    if (!ages.empty()) {
        std::sort(ages.begin(), ages.end());
        const auto rank = ages.size() - ages.size() / 20;
        p95 = json_object_new_double(ages[rank - 1]);
    }
    json_object_object_add(output, "consumed_frame_age_p95_ms", p95);
    json_object_object_add(output, "frames_by_lens", counts_json(lenses));
    json_object_object_add(output, "locked_frames_by_kind", counts_json(locked));
    json_object_object_add(output, "recorded_exit_reasons", counts_json(recording.exit_reasons));
    auto* exits = json_object_new_array();
    for (const auto& reason : recording.exit_sequence) {
        json_object_array_add(exits, json_object_new_string_len(reason.data(), reason.size()));
    }
    json_object_object_add(output, "recorded_exit_sequence", exits);
    return output;
}

bool same_value(json_object* a, json_object* b);

bool same_field(json_object* first, json_object* second, const char* field) {
    json_object* a = nullptr;
    json_object* b = nullptr;
    const bool has_a = json_object_object_get_ex(first, field, &a);
    const bool has_b = json_object_object_get_ex(second, field, &b);
    return has_a == has_b && same_value(a, b);
}

bool same_number(json_object* integer, json_object* decimal) {
    const double value = json_object_get_double(decimal);
    if (!std::isfinite(value) || std::trunc(value) != value) {
        return false;
    }
    const auto signed_value = json_object_get_int64(integer);
    if (signed_value < 0) {
        return value >= -0x1p63 && value < 0 && static_cast<std::int64_t>(value) == signed_value;
    }
    return value >= 0 && value < 0x1p64
        && static_cast<std::uint64_t>(value) == json_object_get_uint64(integer);
}

bool same_value(json_object* a, json_object* b) {
    if (a == b) {
        return true;
    }
    if (!a || !b) {
        return false;
    }
    const auto a_type = json_object_get_type(a);
    const auto b_type = json_object_get_type(b);
    if (a_type != b_type) {
        if (a_type == json_type_int && b_type == json_type_double) {
            return same_number(a, b);
        }
        return a_type == json_type_double && b_type == json_type_int && same_number(b, a);
    }
    if (a_type == json_type_array) {
        const auto length = json_object_array_length(a);
        if (length != json_object_array_length(b)) {
            return false;
        }
        for (std::size_t i = 0; i < length; ++i) {
            if (!same_value(json_object_array_get_idx(a, i), json_object_array_get_idx(b, i))) {
                return false;
            }
        }
        return true;
    }
    if (a_type == json_type_object) {
        if (json_object_object_length(a) != json_object_object_length(b)) {
            return false;
        }
        json_object_iter item;
        json_object_object_foreachC(a, item) {
            if (!same_field(a, b, item.key)) {
                return false;
            }
        }
        return true;
    }
    return json_object_equal(a, b);
}

json_object* compare(const Recording& board, const Recording& controller) {
    Counts mismatches;
    std::int64_t paired = 0;
    std::int64_t identical = 0;
    std::int64_t rc_only = 0;
    for (const auto& [key, frame] : controller.frames) {
        if (frame.duplicate) {
            continue;
        }
        const auto* other = unique_frame(board.frames, key);
        if (!other) {
            ++rc_only;
            continue;
        }
        ++paired;
        bool equal = true;
        for (const auto* field : kObservationFields) {
            if (!same_field(frame.detail.get(), other->detail.get(), field)) {
                ++mismatches[field];
                equal = false;
            }
        }
        identical += equal;
    }
    std::int64_t board_only = 0;
    for (const auto& [key, frame] : board.frames) {
        if (!frame.duplicate && !unique_frame(controller.frames, key)) {
            ++board_only;
        }
    }
    auto* output = json_object_new_object();
    set_integer(output, "paired_frames", paired);
    set_integer(output, "identical_observations", identical);
    set_integer(output, "different_observations", paired - identical);
    json_object_object_add(output, "mismatches_by_field", counts_json(mismatches));
    set_integer(output, "board_frames_without_controller_pair", board_only);
    set_integer(output, "controller_frames_without_board_pair", rc_only);
    return output;
}

void usage(std::ostream& stream) {
    stream << "Usage: udta_replay --rc CONTROLLER.jsonl [--board BOARD.jsonl]\n"
           << "       udta_replay --video INPUT_RECORDING\n";
}

}  // namespace

int main(int argc, char** argv) {
    if (argc == 2 && std::string(argv[1]) == "--help") {
        usage(std::cout);
        return 0;
    }
    std::string rc_path;
    std::string board_path;
    std::string video_path;
    for (int i = 1; i < argc; ++i) {
        const std::string option(argv[i]);
        if (option == "--rc" && rc_path.empty() && i + 1 < argc) {
            rc_path = argv[++i];
        } else if (option == "--board" && board_path.empty() && i + 1 < argc) {
            board_path = argv[++i];
        } else if (option == "--video" && video_path.empty() && i + 1 < argc) {
            video_path = argv[++i];
        } else {
            usage(std::cerr);
            return 2;
        }
    }
    if ((video_path.empty() && rc_path.empty())
        || (!video_path.empty() && (!rc_path.empty() || !board_path.empty()))) {
        usage(std::cerr);
        return 2;
    }
    try {
        Json report(json_object_new_object(), json_object_put);
        if (!video_path.empty()) {
#ifdef UDTA_REPLAY_WITH_VIDEO
            json_object_object_add(report.get(), "video", inspect_video(video_path));
#else
            throw std::runtime_error("Reconfigure with -DUDTA_REPLAY_WITH_VIDEO=ON");
#endif
        } else {
            const auto controller = read_recording(rc_path);
            json_object_object_add(report.get(), "controller", summarize(controller));
            if (!board_path.empty()) {
                const auto board = read_recording(board_path);
                json_object_object_add(report.get(), "board", summarize(board));
                json_object_object_add(report.get(), "comparison", compare(board, controller));
            }
        }
        std::cout << json_object_to_json_string_ext(report.get(), JSON_C_TO_STRING_PRETTY) << '\n';
        return std::cout ? 0 : 1;
    } catch (const std::exception& error) {
        std::cerr << "udta_replay: " << error.what() << '\n';
        return 1;
    }
}
