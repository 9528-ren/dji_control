#pragma once

#include <cerrno>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>

#include "vision/VisionTypes.h"

namespace maicro {

namespace observation_preview {

struct DetectionClass {
  const char *name;
  int label;
};

constexpr int kPendingLabel = -1;
constexpr DetectionClass kClasses[] = {
    {"pending", kPendingLabel},
    {"person", VisionLabels::TYPE_PERSON},
    {"car", VisionLabels::TYPE_CAR},
    {"truck", VisionLabels::TYPE_TRUCK},
    {"bus", VisionLabels::TYPE_BUS},
    {"bicycle", VisionLabels::TYPE_BICYCLE},
};

inline const DetectionClass *FindClass(const char *name) {
  for (const auto &entry : kClasses) {
    if (std::strcmp(entry.name, name) == 0) {
      return &entry;
    }
  }
  return nullptr;
}

// Only matches a requested category against caller-supplied sample labels.
// This entry point returns before opening the camera or the aircraft interface.
inline int Run(int argc, char *argv[]) {
  if (argc < 5) {
    std::fprintf(stderr,
                 "Usage: %s --preview-observation <aircraft 1-4> "
                 "<heading degrees> <pending|person|car|truck|bus|bicycle> "
                 "[sample-class ...]\n", argv[0]);
    return 2;
  }

  const char *aircraft = argv[2];
  if (aircraft[0] < '1' || aircraft[0] > '4' || aircraft[1] != '\0') {
    std::fprintf(stderr, "Invalid aircraft. Expected 1 to 4.\n");
    return 2;
  }

  char *end = nullptr;
  errno = 0;
  const double heading = std::strtod(argv[3], &end);
  if (errno || end == argv[3] || *end || !std::isfinite(heading) ||
      heading < 0 || heading >= 360) {
    std::fprintf(stderr, "Invalid heading. Expected 0 <= heading < 360.\n");
    return 2;
  }

  const auto *target = FindClass(argv[4]);
  if (!target) {
    std::fprintf(stderr, "Unsupported detection category.\n");
    return 2;
  }

  int matches = 0;
  for (int i = 5; i < argc; ++i) {
    const auto *sample = FindClass(argv[i]);
    if (!sample || sample->label == kPendingLabel) {
      std::fprintf(stderr, "Unsupported sample detection category.\n");
      return 2;
    }
    if (sample->label == target->label) {
      ++matches;
    }
  }

  const char *result = "target_pending";
  if (target->label != kPendingLabel) {
    if (argc == 5) {
      result = "no_sample";
    } else {
      result = matches ? "matched" : "not_detected";
    }
  }

  std::printf("{\"mode\":\"preview\",\"source\":\"simulated\","
              "\"aircraft\":%c,\"heading\":%.17g,\"target\":\"%s\","
              "\"result\":\"%s\",\"sample_count\":%d,\"matches\":%d}\n",
              aircraft[0], heading, target->name, result, argc - 5, matches);
  return 0;
}

}  // namespace observation_preview
}  // namespace maicro
