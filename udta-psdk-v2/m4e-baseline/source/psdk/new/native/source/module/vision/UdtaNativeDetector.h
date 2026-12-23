#pragma once
#include "udta/backend_api.h"
#include "vision/VisionDetectorBase.h"

namespace maicro {
class UdtaNativeDetector final : public VisionDetectorBase {
 public:
  explicit UdtaNativeDetector(std::string root) : root_(std::move(root)) {}
  ~UdtaNativeDetector() override { Shutdown(); }

  int Init(const std::string&, const std::string&) override;
  void Shutdown() override;
  bool Ready() const override { return context_ != nullptr; }
  bool HasInference() const override { return Ready(); }
  bool NativeTracking() const override { return true; }
  bool SelectNative(uint64_t id, int klass, uint64_t stamp) override { return select_(context_, id, klass, stamp) == 0; }
  bool ReviewNative(uint64_t id,uint64_t stamp,int chunk,uint8_t* out) override {
    return Ready()&&review_(context_,id,stamp,chunk,out)==0;
  }
  bool ConfirmReviewNative(uint64_t id,uint64_t stamp) override {
    return Ready()&&confirm_(context_,id,stamp)==0;
  }
  void ClearNative() override { if (Ready()) clear_(context_); }
  void ResetDecoder() override { if (Ready()) resetDecoder_(context_); }
  void ResetStream() override { if (Ready()) reset_(context_); }
  void SetConfThreshold(float) override {}
  void SetNmsThreshold(float) override {}
  void* BuildPilotMeta(const VisionFrameResult&) override { return nullptr; }
  VisionFrameResult Detect(const uint8_t*, int, int, uint32_t) override;
  VisionFrameResult DetectAt(const uint8_t*, int, int, uint32_t, uint64_t) override;
  bool UsesLatestH264() const override {return true;}
  bool PushH264(const uint8_t* data,uint32_t size,uint64_t stamp) override {
    return Ready()&&pushH264_(context_,data,size,stamp)==0;
  }
  VisionFrameResult DetectLatestH264(uint32_t id) override;
  VisionFrameResult DetectH264(const uint8_t*, uint32_t, uint32_t, uint64_t) override;

 private:
  std::string root_;
  void* library_ = nullptr;
  void* context_ = nullptr;
  decltype(&udta_vision_destroy) destroy_ = nullptr;
  decltype(&udta_vision_bgr) bgr_ = nullptr;
  decltype(&udta_vision_h264) h264_ = nullptr;
  decltype(&udta_vision_push_h264) pushH264_ = nullptr;
  decltype(&udta_vision_detect_latest) detectLatest_ = nullptr;
  decltype(&udta_vision_select) select_ = nullptr;
  decltype(&udta_vision_review) review_ = nullptr;
  decltype(&udta_vision_confirm_review) confirm_ = nullptr;
  decltype(&udta_vision_clear) clear_ = nullptr;
  decltype(&udta_vision_reset) reset_ = nullptr;
  decltype(&udta_vision_reset_decoder) resetDecoder_ = nullptr;
};
} // namespace maicro
