#pragma once

#include <filesystem>

struct json_object;

// The caller owns the returned JSON object.
json_object* inspect_video(const std::filesystem::path& path);
