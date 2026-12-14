#pragma once
#include <array>
#include <string>

namespace maicro {
// COCO IDs used by the installed 80-class runtime. Names do not add training
// classes to the engine: a cardboard box must never be relabelled as suitcase.
struct DetectionCatalog {
  static constexpr int Count = 80;
  static bool Valid(int id) { return id >= 0 && id < Count; }
  static const char *Name(int id) {
    static const char *names[] = {
      "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck",
      "boat", "traffic light", "fire hydrant", "stop sign", "parking meter", "bench",
      "bird", "cat", "dog", "horse", "sheep", "cow", "elephant", "bear", "zebra",
      "giraffe", "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee",
      "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove",
      "skateboard", "surfboard", "tennis racket", "bottle", "wine glass", "cup",
      "fork", "knife", "spoon", "bowl", "banana", "apple", "sandwich", "orange",
      "broccoli", "carrot", "hot dog", "pizza", "donut", "cake", "chair", "couch",
      "potted plant", "bed", "dining table", "toilet", "tv", "laptop", "mouse",
      "remote", "keyboard", "cell phone", "microwave", "oven", "toaster", "sink",
      "refrigerator", "book", "clock", "vase", "scissors", "teddy bear",
      "hair drier", "toothbrush"
    };
    static_assert(sizeof(names) / sizeof(names[0]) == Count, "COCO class count");
    return Valid(id) ? names[id] : "unknown";
  }
  // Preserve the five published Pilot label indexes; append other categories.
  static int PilotType(int id) {
    if (!Valid(id)) return -1;
    if (id == 2) return 0;
    if (id == 7) return 1;
    if (id == 5) return 2;
    if (id == 0) return 3;
    if (id == 1) return 4;
    int index = 5;
    for (int i = 0; i < id; ++i)
      if (i != 2 && i != 7 && i != 5 && i != 0 && i != 1) ++index;
    return index;
  }
  static const char **PilotNames() {
    static std::array<const char *, Count> names = [] {
      std::array<const char *, Count> out{};
      for (int i = 0; i < Count; ++i) out[PilotType(i)] = Name(i);
      return out;
    }();
    return names.data();
  }
  static std::string Describe() {
    std::string out = "COCO80";
    for (int i = 0; i < Count; ++i) out += "," + std::to_string(i) + ":" + Name(i);
    return out;
  }
};
} // namespace maicro
