#include "vision/UdtaNativeDetector.h"

#include <chrono>
#include <dlfcn.h>

namespace maicro {
namespace {
VisionFrameResult Convert(const UdtaNativeFrame& frame, uint32_t id) {
  VisionFrameResult result;
  result.frameId = id;
  result.captureMs = frame.capture_ms;
  result.imageWidth = frame.width;
  result.imageHeight = frame.height;
  result.nativeTracking = true;
  result.selectedId = frame.selected_id;
  for (int i = 0; i < frame.count && i < UDTA_MAX_BOXES; ++i) {
    const auto& box = frame.boxes[i];
    VisionDetection d;
    d.cx = box.cx;
    d.cy = box.cy;
    d.width = box.width;
    d.height = box.height;
    d.confidence = box.confidence;
    d.classId = box.class_id;
    switch(d.classId) {
      case 0: d.label="person";d.djiType=VisionLabels::TYPE_PERSON;break;
      case 2: d.label="car";d.djiType=VisionLabels::TYPE_CAR;break;
      case 5: d.label="bus";d.djiType=VisionLabels::TYPE_BUS;break;
      case 7: d.label="truck";d.djiType=VisionLabels::TYPE_TRUCK;break;
      case UDTA_UAV_CLASS: d.label="uav";d.djiType=5;break;
    }
    d.imageWidth = frame.width;
    d.imageHeight = frame.height;
    d.trackId = box.id;
    result.detections.push_back(std::move(d));
  }
  return result;
}
} // namespace

int UdtaNativeDetector::Init(const std::string&, const std::string&) {
  Shutdown();
  library_ = dlopen((root_ + "/lib/libudta_vision_backend.so").c_str(), RTLD_NOW | RTLD_LOCAL);
  if (!library_) return -1;
  const auto abi = reinterpret_cast<decltype(&udta_vision_abi)>(dlsym(library_, "udta_vision_abi"));
  const auto create = reinterpret_cast<decltype(&udta_vision_create)>(dlsym(library_, "udta_vision_create"));
  destroy_ = reinterpret_cast<decltype(destroy_)>(dlsym(library_, "udta_vision_destroy"));
  bgr_ = reinterpret_cast<decltype(bgr_)>(dlsym(library_, "udta_vision_bgr"));
  h264_ = reinterpret_cast<decltype(h264_)>(dlsym(library_, "udta_vision_h264"));
  select_ = reinterpret_cast<decltype(select_)>(dlsym(library_, "udta_vision_select"));
  clear_ = reinterpret_cast<decltype(clear_)>(dlsym(library_, "udta_vision_clear"));
  reset_ = reinterpret_cast<decltype(reset_)>(dlsym(library_, "udta_vision_reset"));
  resetDecoder_ = reinterpret_cast<decltype(resetDecoder_)>(dlsym(library_, "udta_vision_reset_decoder"));
  review_ = reinterpret_cast<decltype(review_)>(dlsym(library_, "udta_vision_review"));
  confirm_ = reinterpret_cast<decltype(confirm_)>(dlsym(library_, "udta_vision_confirm_review"));
  pushH264_ = reinterpret_cast<decltype(pushH264_)>(dlsym(library_, "udta_vision_push_h264"));
  detectLatest_ = reinterpret_cast<decltype(detectLatest_)>(dlsym(library_, "udta_vision_detect_latest"));
  if (abi && abi() == UDTA_VISION_ABI && create && destroy_ && bgr_ &&
      h264_ && pushH264_ && detectLatest_ && select_ && clear_ && reset_ && resetDecoder_ && review_ && confirm_) {
    context_ = create((root_ + "/models").c_str());
  }
  if (Ready()) return 0;
  Shutdown();
  return -1;
}

void UdtaNativeDetector::Shutdown() {
  if (context_) destroy_(context_);
  context_ = nullptr;
  if (library_) dlclose(library_);
  library_ = nullptr;
}

VisionFrameResult UdtaNativeDetector::Detect(const uint8_t* bgr, int w, int h, uint32_t id) {
  const auto now = std::chrono::steady_clock::now().time_since_epoch();
  return DetectAt(bgr, w, h, id, std::chrono::duration_cast<std::chrono::milliseconds>(now).count());
}

VisionFrameResult UdtaNativeDetector::DetectAt(const uint8_t* bgr, int w, int h,
                                               uint32_t id, uint64_t stamp) {
  UdtaNativeFrame frame{};
  return Ready() && bgr_(context_, bgr, w, h, stamp, &frame) == 0
      ? Convert(frame, id) : VisionFrameResult{};
}

VisionFrameResult UdtaNativeDetector::DetectLatestH264(uint32_t id) {
  UdtaNativeFrame frame{};
  return Ready() && detectLatest_(context_, &frame) == 0
      ? Convert(frame, id) : VisionFrameResult{};
}

VisionFrameResult UdtaNativeDetector::DetectH264(const uint8_t* data, uint32_t len,
                                                 uint32_t id, uint64_t stamp) {
  UdtaNativeFrame frame{};
  return Ready() && h264_(context_, data, len, stamp, &frame) == 0
      ? Convert(frame, id) : VisionFrameResult{};
}
} // namespace maicro
