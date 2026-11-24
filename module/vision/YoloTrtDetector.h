#pragma once
/**
 * YOLO(TensorRT) 检测器实现。
 *
 * 依赖隔离: 头文件不含 opencv/YoloDetector.h, 只有 .cc 在
 * MAICRO_HAS_TENSORRT 打开时才包含它们。这样交叉编译环境(无 OpenCV/CUDA)
 * 仍能编译整个工程, 只是本实现退化为"无推理能力", 拉流与画框通路仍可联调。
 *
 * 模型: 参考工程用 VisDrone(无人机视角小目标), 类别号与 DJI 目标类型需映射。
 */
#include <memory>
#include <string>
#include <vector>

#include "vision/VisionDetectorBase.h"

namespace maicro {

class YoloTrtDetector : public VisionDetectorBase {
 public:
  YoloTrtDetector();
  ~YoloTrtDetector() override;

  int Init(const std::string &enginePath,
           const std::string &labelsPath) override;
  void Shutdown() override;
  bool Ready() const override;
  VisionFrameResult Detect(const uint8_t *bgr, int width, int height,
                           uint32_t frameId) override;
  void SetConfThreshold(float v) override;
  void SetNmsThreshold(float v) override;
  void *BuildPilotMeta(const VisionFrameResult &result) override;
  bool HasInference() const override;

  /**
   * 是否调用 DjiLiveview_RegUserAiTargetLableList 注册 Pilot 标签。
   *
   * **默认关闭**。原因: 实测该调用在非 DPK 方式运行时会阻塞初始化
   * (主线程停在 hrtimer_nanosleep, 整个 pipeline 起不来)。官方文档也说明
   * AI 标签推送需以 DPK 应用方式启动才生效。
   * 走 MOP 自绘框路线时完全不需要它, 故默认不调用。
   */
  void SetRegisterPilotLabels(bool on) { registerLabels_ = on; }

 private:
  // PIMPL: 把 yolo::Detector 与 cv 相关成员藏在 .cc, 头文件保持零第三方依赖
  struct Impl;
  std::unique_ptr<Impl> impl_;
  float conf_ = 0.35f;
  float nms_ = 0.45f;
  bool ready_ = false;
  bool registerLabels_ = false;
};

}  // namespace maicro
