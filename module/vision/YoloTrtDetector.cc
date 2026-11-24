#include "vision/YoloTrtDetector.h"

#include <chrono>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <map>

#include "MaicroLogger.inl"
#include "dji_liveview.h"

// TensorRT + OpenCV 只在设备(妙算3)上具备。交叉编译时不定义此宏,
// 本文件退化为空实现, 但 BuildPilotMeta 仍然可用 —— 便于用假数据联调画框通路。
#if defined(MAICRO_HAS_TENSORRT)
#include <opencv2/opencv.hpp>
#include "YoloDetector.h"
#endif

namespace maicro {

namespace {

/**
 * COCO 类别号 -> 上报类型映射。
 *
 * **模型已从 VisDrone 换成 COCO 预训练 YOLOv5s**(80 类), 类别号完全不同:
 *   COCO: 0 person, 1 bicycle, 2 car, 3 motorcycle, 5 bus, 7 truck ...
 *   VisDrone(旧): 0 pedestrian, 3 car, 5 truck, 8 bus ...
 * 换模型必须同步改这张表, 否则会把 person 当成别的类别。
 *
 * 当前需求是**把人框出来**, 故 person 放首位; 同时保留车辆便于观察。
 * 未列入的类别直接丢弃, 避免画面上出现大量无关框。
 */
const std::map<int, uint8_t> kClassMap = {
    {0, VisionLabels::TYPE_PERSON},    // person  <- 本次目标
    {1, VisionLabels::TYPE_BICYCLE},   // bicycle
    {2, VisionLabels::TYPE_CAR},       // car
    {3, VisionLabels::TYPE_BICYCLE},   // motorcycle
    {5, VisionLabels::TYPE_BUS},       // bus
    {7, VisionLabels::TYPE_TRUCK},     // truck
};

/**
 * 上报给 Pilot 的标签表。**顺序即 type 下标**, 与 VisionLabels 常量严格对应。
 * 注册后 Pilot 按这个下标取字符串显示, 所以此表不可重排。
 */
const char *kPilotLabels[] = {"Car", "Truck", "Bus", "Person", "Bicycle"};
constexpr uint8_t kPilotLabelCount =
    sizeof(kPilotLabels) / sizeof(kPilotLabels[0]);

}  // namespace

struct YoloTrtDetector::Impl {
#if defined(MAICRO_HAS_TENSORRT)
  std::unique_ptr<yolo::Detector> det;
#endif
  bool labelsRegistered = false;
};

YoloTrtDetector::YoloTrtDetector() : impl_(new Impl) {}
YoloTrtDetector::~YoloTrtDetector() { Shutdown(); }

bool YoloTrtDetector::HasInference() const {
#if defined(MAICRO_HAS_TENSORRT)
  return true;
#else
  return false;
#endif
}

int YoloTrtDetector::Init(const std::string &enginePath,
                          const std::string &labelsPath) {
  // 分步计时: 初始化涉及两个可能长耗时/阻塞的外部调用(PSDK 标签注册、
  // TensorRT 反序列化), 必须能区分是哪一步慢, 否则只能看到"卡住"而无从定位。
  auto t0 = std::chrono::steady_clock::now();
  auto ms = [&t0]() -> long long {
    return std::chrono::duration_cast<std::chrono::milliseconds>(
               std::chrono::steady_clock::now() - t0)
        .count();
  };
  MAICRO_INFO("yolo: init begin, engine=%s", enginePath.c_str());

  // 标签注册与推理能力无关: 即使没有 TensorRT, 也先注册, 这样画框通路可联调。
  // 注意: 官方文档指出 AI 标签推送需以 DPK 应用方式启动才生效; 直接跑 bin 时
  // 此调用可能失败或耗时, 故失败只告警, 绝不阻塞后续初始化。
  // 默认不注册: 该调用在非 DPK 运行时实测会阻塞(见头文件说明)。
  if (registerLabels_ && !impl_->labelsRegistered) {
    MAICRO_INFO("yolo: registering pilot labels...");
    T_DjiReturnCode rc =
        DjiLiveview_RegUserAiTargetLableList(kPilotLabelCount, kPilotLabels);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_WARN("yolo: RegUserAiTargetLableList rc=0x%08llX (%lldms)",
                  (unsigned long long)rc, ms());
    } else {
      impl_->labelsRegistered = true;
      MAICRO_INFO("yolo: pilot labels registered (%d) %lldms",
                  (int)kPilotLabelCount, ms());
    }
  } else {
    MAICRO_INFO("yolo: pilot label registration skipped (MOP self-draw path)");
  }

#if defined(MAICRO_HAS_TENSORRT)
  if (enginePath.empty()) {
    MAICRO_ERROR("yolo: engine path empty");
    return -1;
  }
  // 先查文件可读性: yolo::Detector::init 内部若 deserialize 失败会返回 null
  // 并紧接着解引用(空指针崩溃), 这里提前挡掉最常见的"文件不存在/不可读"。
  {
    std::ifstream probe(enginePath.c_str(), std::ios::binary);
    if (!probe.good()) {
      MAICRO_ERROR("yolo: engine not readable: %s", enginePath.c_str());
      return -1;
    }
  }
  impl_->det.reset(new yolo::Detector());
  yolo::Config cfg;
  cfg.engine_path = enginePath;
  cfg.labels_path = labelsPath;
  cfg.conf_threshold = conf_;
  cfg.nms_threshold = nms_;
  MAICRO_INFO("yolo: deserializing engine (may take seconds)...");
  long long tBefore = ms();
  if (!impl_->det->init(cfg)) {
    MAICRO_ERROR("yolo: engine init failed: %s (%lldms)", enginePath.c_str(),
                 ms() - tBefore);
    impl_->det.reset();
    return -1;
  }
  MAICRO_INFO("yolo: engine loaded %lldms, warming up...", ms() - tBefore);
  // 预热: 首帧推理含 kernel 编译/显存分配, 会明显慢, 先用空图跑一次
  {
    long long tWarm = ms();
    cv::Mat dummy = cv::Mat::zeros(640, 640, CV_8UC3);
    impl_->det->detect(dummy);
    MAICRO_INFO("yolo: warmup done %lldms", ms() - tWarm);
  }
  ready_ = true;
  MAICRO_INFO("yolo: ready, engine=%s conf=%.2f nms=%.2f total=%lldms",
              enginePath.c_str(), conf_, nms_, ms());
  return 0;
#else
  (void)enginePath;
  (void)labelsPath;
  ready_ = false;
  MAICRO_WARN(
      "yolo: built without TensorRT (MAICRO_HAS_TENSORRT off), "
      "detection disabled; stream/meta path still usable");
  return -1;
#endif
}

void YoloTrtDetector::Shutdown() {
#if defined(MAICRO_HAS_TENSORRT)
  if (impl_ && impl_->det) impl_->det.reset();
#endif
  ready_ = false;
}

bool YoloTrtDetector::Ready() const { return ready_; }

void YoloTrtDetector::SetConfThreshold(float v) {
  conf_ = v;
  // yolo::Config 只在 init 时生效, 运行时改阈值需重建引擎。
  // 这里记录下来, 下次 Init 生效; 不做静默重建以免推理中断。
}

void YoloTrtDetector::SetNmsThreshold(float v) { nms_ = v; }

VisionFrameResult YoloTrtDetector::Detect(const uint8_t *bgr, int width,
                                          int height, uint32_t frameId) {
  VisionFrameResult out;
  out.frameId = frameId;
  out.imageWidth = width;
  out.imageHeight = height;
  if (!ready_ || !bgr || width <= 0 || height <= 0) return out;

#if defined(MAICRO_HAS_TENSORRT)
  // 零拷贝包装: cv::Mat 不拥有数据, 生命周期由调用方的缓冲区保证。
  // 这里**不 clone**: 单帧槽在推理期间不会被回调改写(回调只在取走后才覆盖)。
  cv::Mat frame(height, width, CV_8UC3, const_cast<uint8_t *>(bgr));
  std::vector<yolo::Detection> dets = impl_->det->detect(frame);
  for (const auto &d : dets) {
    auto it = kClassMap.find(d.class_id);
    if (it == kClassMap.end()) continue;  // 非关注类别
    VisionDetection v;
    // cv::Rect 是左上角+宽高, 转成中心式(PSDK 要中心式)
    v.cx = d.box.x + d.box.width / 2.0f;
    v.cy = d.box.y + d.box.height / 2.0f;
    v.width = (float)d.box.width;
    v.height = (float)d.box.height;
    v.confidence = d.conf;
    v.classId = d.class_id;
    v.djiType = it->second;
    v.label = d.label;
    v.imageWidth = width;
    v.imageHeight = height;
    out.detections.push_back(v);
  }
#endif
  return out;
}

/**
 * 构造 PSDK 图传叠加数据。
 *
 * 关键约定(照抄参考实现, 错一个框就画歪):
 * 1. 变长结构: sizeof(MetaData) 已含 boxData[1], 所以额外只需 (n-1) 个 box。
 * 2. **坐标归一化到 0~10000**, 不是 0~1 也不是像素值。
 * 3. 用**同帧尺寸**归一化, 不能用模型输入尺寸(640)——那样框会整体缩放错位。
 * 4. 无检测时也返回 boxCount=0 的结构, 让 Pilot 清掉上一次的框(避免残影)。
 */
void *YoloTrtDetector::BuildPilotMeta(const VisionFrameResult &result) {
  const size_t n = result.detections.size();
  const int w = result.imageWidth;
  const int h = result.imageHeight;
  if (w <= 0 || h <= 0) return nullptr;

  // n==0 时也要分配基础结构(boxCount=0), 用于清框
  size_t bytes = sizeof(T_DjiLiveViewStandardMetaData);
  if (n > 1) bytes += sizeof(T_DjiLiveViewBoundingBox) * (n - 1);
  T_DjiLiveViewStandardMetaData *meta =
      (T_DjiLiveViewStandardMetaData *)malloc(bytes);
  if (!meta) return nullptr;
  memset(meta, 0, bytes);

  // boxCount 是 uint8_t, 超过 255 会截断; 截断比溢出安全
  meta->boxCount = (uint8_t)(n > 255 ? 255 : n);
  for (size_t i = 0; i < meta->boxCount; ++i) {
    const VisionDetection &d = result.detections[i];
    T_DjiLiveViewBoundingBox &b = meta->boxData[i];
    b.id = (uint16_t)i;
    b.type = d.djiType;
    b.state = 0;
    // 归一化并夹到 [0,10000]: 检测框可能略微出画, 不夹会溢出 uint16  wraps
    auto norm = [](float v, int span) -> uint16_t {
      if (span <= 0) return 0;
      float t = v / (float)span * 10000.0f;
      if (t < 0.0f) t = 0.0f;
      if (t > 10000.0f) t = 10000.0f;
      return (uint16_t)t;
    };
    b.box.cx = norm(d.cx, w);
    b.box.cy = norm(d.cy, h);
    b.box.w = norm(d.width, w);
    b.box.h = norm(d.height, h);
  }
  return meta;
}

}  // namespace maicro
