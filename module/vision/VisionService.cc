#include "vision/VisionService.h"

#include <unistd.h>

#include <chrono>
#include <cstring>

#include "MaicroLogger.inl"

namespace maicro {

VisionService *VisionService::s_instance = nullptr;

VisionService::VisionService() {}

VisionService::~VisionService() { Shutdown(); }

void VisionService::SetDetector(std::unique_ptr<VisionDetectorBase> detector) {
  detector_ = std::move(detector);
}

void VisionService::SetResultCallback(VisionResultCallback cb) {
  std::lock_guard<std::mutex> lk(cbMutex_);
  resultCb_ = std::move(cb);
}

void VisionService::SetFrameCallback(VisionFrameCallback cb) {
  std::lock_guard<std::mutex> lk(cbMutex_);
  frameCb_ = std::move(cb);
}

int VisionService::Init(const VisionConfig &conf) {
  std::lock_guard<std::mutex> lk(stateMutex_);
  if (!detector_) {
    MAICRO_ERROR("vision: no detector injected, call SetDetector first");
    return -1;
  }
  conf_ = conf;
  pos_ = conf_.defaultCameraPosition;
  if (conf_.metaEveryNFrames < 1) conf_.metaEveryNFrames = 1;

  // 用 write(2) 直写 stderr 打点: 实测卡死时 spdlog 一条都出不来,
  // 只有绕过 logger 才能确认执行到哪一步。定位完可移除。
  ::write(2, "[VIS] Init enter\n", 17);

  // 图传模块初始化。**实测此调用会阻塞**(主线程停在 hrtimer_nanosleep,
  // 整个 pipeline 起不来), 故默认跳过: PSDK 核心启动时已初始化过 Liveview
  // (日志可见 "Agent stream init success"), 这里无需再调。
  if (conf_.callLiveviewInit) {
    ::write(2, "[VIS] calling DjiLiveview_Init\n", 31);
    T_DjiReturnCode rc = DjiLiveview_Init();
    ::write(2, "[VIS] DjiLiveview_Init returned\n", 32);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_WARN("vision: DjiLiveview_Init rc=0x%08llX (may be already inited)",
                  (unsigned long long)rc);
    }
  } else {
    ::write(2, "[VIS] skip DjiLiveview_Init\n", 28);
  }

  // Register before detector initialization: in no-TensorRT builds the detector
  // reports unavailable but H264 receive callbacks must still update link stats.
  s_instance = this;

  ::write(2, "[VIS] calling detector Init\n", 28);
  int ret = detector_->Init(conf_.enginePath, conf_.labelsPath);
  ::write(2, "[VIS] detector Init returned\n", 29);
  if (ret != 0) {
    // 检测不可用不算致命: 飞行/云台功能必须照常。这里只降级, 不返回失败给上层。
    MAICRO_WARN("vision: detector init failed(%d), running without inference",
                ret);
    state_.store(VisionState::READY);
    return ret;
  }
  detector_->SetConfThreshold(conf_.confThreshold);
  detector_->SetNmsThreshold(conf_.nmsThreshold);

  // 本服务是进程内单例(静态回调靠 s_instance 找实例)
  state_.store(VisionState::READY);
  MAICRO_INFO("vision: init ok, inference=%s conf=%.2f nms=%.2f",
              detector_->HasInference() ? "yes" : "no", conf_.confThreshold,
              conf_.nmsThreshold);
  return 0;
}

int VisionService::StartStreamLocked() {
  if (streamOn_.load()) return 0;

  // 优先尝试 PSDK 解码后的图像流(最省事: 直接拿 RGB)。
  // **本机(M4E + 妙算3)实测不支持**: dji_liveview.c 报
  // "start YUV stream failed, platform not support", rc=0xE0。
  T_DjiReturnCode rc = DjiLiveview_StartImageStream(
      pos_, source_, PIXFMT_RGB_PACKED, &VisionService::OnImageFrame);
  if (rc == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    streamOn_.store(true);
    useH264_ = false;
    MAICRO_INFO("vision: image stream started pos=%d source=%d", (int)pos_,
                (int)source_);
    return 0;
  }

  // 回退到裸流 + 自行解码。**先用新接口 DjiLiveview_StartStream**:
  // 头文件明确 StartH264Stream "will no longer be maintained in future
  // releases", 而 StartStream "is compatible with the original
  // DjiLiveview_StartH264Stream interface" —— 官方 sample_c 的
  // test_liveview.c 用的正是 StartStream。
  MAICRO_WARN("vision: StartImageStream rc=0x%08llX, fallback to raw stream pos=%d source=%d",
              (unsigned long long)rc, (int)pos_, (int)source_);
  rc = DjiLiveview_StartStream(pos_, source_, &VisionService::OnH264Frame);
  if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_WARN("vision: StartStream rc=0x%08llX, try legacy StartH264Stream",
                (unsigned long long)rc);
    rc = DjiLiveview_StartH264Stream(pos_, source_,
                                     &VisionService::OnH264Frame);
  }
  if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_ERROR("vision: both StartStream and StartH264Stream failed rc=0x%08llX",
                 (unsigned long long)rc);
    return -1;
  }
  streamOn_.store(true);
  useH264_ = true;
  h264Bytes_ = 0;
  h264Frames_ = 0;
  MAICRO_INFO("vision: H264 stream started pos=%d source=%d (need decoder)",
              (int)pos_, (int)source_);
  return 0;
}

void VisionService::StopStreamLocked() {
  if (!streamOn_.load()) return;
  T_DjiReturnCode rc;
  if (useH264_) {
    // 与 StartStream 配对的新停流接口; 失败再退旧接口。
    rc = DjiLiveview_StopStream(pos_, source_);
    if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      rc = DjiLiveview_StopH264Stream(pos_, source_);
    }
  } else {
    rc = DjiLiveview_StopImageStream(pos_, source_);
  }
  if (rc != DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
    MAICRO_WARN("vision: StopStream rc=0x%08llX", (unsigned long long)rc);
  }
  streamOn_.store(false);
}

int VisionService::Start(E_DjiLiveViewCameraPosition pos,
                         E_DjiLiveViewCameraSource source) {
  std::lock_guard<std::mutex> lk(stateMutex_);
  if (state_.load() == VisionState::UNINITIALIZED) {
    MAICRO_ERROR("vision: Start before Init");
    return -1;
  }
  if (state_.load() == VisionState::RUNNING) return 0;

  // 从 PAUSED 恢复: 模型与工作线程都还在(Pause 只停流), 直接重开流即可。
  // App 的"检测开关"关=Pause 开=Start, 必须能这样往返, 否则关一次就再也开不了。
  if (state_.load() == VisionState::PAUSED) {
    pos_ = pos;
    source_ = source;
    if (StartStreamLocked() != 0) return -1;
    state_.store(VisionState::RUNNING);
    wake_.notify_all();
    MAICRO_INFO("vision: resumed via Start pos=%d source=%d", (int)pos,
                (int)source);
    return 0;
  }

  pos_ = pos;
  source_ = source;

  // 先起工作线程再开流: 反过来的话首帧可能在线程就绪前到达而被丢。
  if (!workerRun_.load()) {
    workerRun_.store(true);
    worker_ = std::thread(&VisionService::WorkerLoop, this);
  }
  if (StartStreamLocked() != 0) {
    workerRun_.store(false);
    frameCv_.notify_all();
    if (worker_.joinable()) worker_.join();
    return -1;
  }
  state_.store(VisionState::RUNNING);
  wake_.notify_all();
  return 0;
}

int VisionService::Pause() {
  std::lock_guard<std::mutex> lk(stateMutex_);
  if (state_.load() != VisionState::RUNNING) return -1;
  StopStreamLocked();
  state_.store(VisionState::PAUSED);
  // 丢掉在途帧: 恢复后不应拿暂停前的旧画面出框
  {
    std::lock_guard<std::mutex> flk(frameMutex_);
    frameFresh_ = false;
  }
  MAICRO_INFO("vision: paused (stream stopped, model kept)");
  return 0;
}

int VisionService::Resume() {
  std::lock_guard<std::mutex> lk(stateMutex_);
  if (state_.load() != VisionState::PAUSED) return -1;
  if (StartStreamLocked() != 0) return -1;
  state_.store(VisionState::RUNNING);
  wake_.notify_all();
  MAICRO_INFO("vision: resumed");
  return 0;
}

void VisionService::Shutdown() {
  {
    std::lock_guard<std::mutex> lk(stateMutex_);
    if (state_.load() == VisionState::UNINITIALIZED) return;
    StopStreamLocked();
    state_.store(VisionState::STOPPED);
  }
  workerRun_.store(false);
  frameCv_.notify_all();
  wake_.notify_all();
  if (worker_.joinable()) worker_.join();

  if (detector_) {
    detector_->Shutdown();
    detector_.reset();
  }
  if (s_instance == this) s_instance = nullptr;
  {
    std::lock_guard<std::mutex> flk(frameMutex_);
    latestFrame_.clear();
    latestFrame_.shrink_to_fit();
    frameFresh_ = false;
  }
  state_.store(VisionState::UNINITIALIZED);
  MAICRO_INFO("vision: shutdown, recv=%llu detected=%llu dropped=%llu boxes=%llu",
              (unsigned long long)framesReceived_.load(),
              (unsigned long long)framesDetected_.load(),
              (unsigned long long)framesDropped_.load(),
              (unsigned long long)boxesSent_.load());
}

/**
 * H264 裸流回调。**必须尽快返回**, 这里只统计, 不做解码。
 *
 * 分阶段验证: 先确认码流真的到达(本机 StartImageStream 被平台拒绝,
 * 需要证明 StartH264Stream 这条路可行), 再引入解码器。
 * 一次堆入解码会让"没出框"无法区分是链路问题还是解码问题。
 */
void VisionService::OnH264Frame(E_DjiLiveViewCameraPosition position,
                                const uint8_t *buf, uint32_t len) {
  VisionService *self = s_instance;
  if (!self || !buf || len == 0) return;
  uint64_t n = self->h264Frames_.fetch_add(1) + 1;
  self->h264Bytes_.fetch_add(len);
  // 前几次与每 200 次打一条, 避免刷屏(码流回调频率很高)
  if (n <= 3 || n % 200 == 0) {
    MAICRO_INFO("vision: h264 cb #%llu len=%u total=%llu bytes",
                (unsigned long long)n, len,
                (unsigned long long)self->h264Bytes_.load());
  }
}

/**
 * 图传回调。**必须尽快返回**: 这里只做 RGB->BGR 与单槽覆盖, 不做推理。
 *
 * 不用 OpenCV 做色彩转换: 交叉工具链无 OpenCV, 而 RGB888->BGR888 只是交换
 * 每像素的 R/B 两字节, 手写循环即可, 省掉一个强依赖。
 */
void VisionService::OnImageFrame(E_DjiLiveViewCameraPosition position,
                                 const uint8_t *buf, uint32_t len,
                                 T_DjiLiveviewImageInfo imageInfo) {
  VisionService *self = s_instance;
  if (!self || !buf) return;
  if (self->state_.load() != VisionState::RUNNING) return;

  const int w = imageInfo.width;
  const int h = imageInfo.height;
  if (w <= 0 || h <= 0) return;
  const size_t need = (size_t)w * (size_t)h * 3u;
  if (len < need) {
    // 长度不足说明格式与预期不符(例如实际给了 NV12), 直接丢弃而不是越界读
    MAICRO_WARN("vision: frame len %u < expected %zu (fmt=%d), dropped", len,
                need, (int)imageInfo.pixFmt);
    return;
  }

  uint64_t frameCount = self->framesReceived_.fetch_add(1) + 1;
  if (frameCount <= 3 || frameCount % 120 == 0) {
    MAICRO_INFO("vision: image cb #%llu pos=%d size=%dx%d len=%u",
                (unsigned long long)frameCount, (int)position, w, h, len);
  }
  std::lock_guard<std::mutex> lk(self->frameMutex_);
  if (self->frameFresh_) {
    // 上一帧还没被取走 -> 覆盖即丢帧。宁可丢也不能积压。
    self->framesDropped_.fetch_add(1);
  }
  self->latestFrame_.resize(need);
  // RGB -> BGR: 交换第 0 与第 2 字节
  const uint8_t *src = buf;
  uint8_t *dst = self->latestFrame_.data();
  for (size_t i = 0; i < need; i += 3) {
    dst[i] = src[i + 2];
    dst[i + 1] = src[i + 1];
    dst[i + 2] = src[i];
  }
  self->frameWidth_ = w;
  self->frameHeight_ = h;
  self->frameId_ = imageInfo.frameId;
  self->frameFresh_ = true;
  self->frameCv_.notify_one();

  // 建图取帧通道: 在 frameMutex_ 内调用, 实现方只拷贝入队、立即返回。
  if (self->frameCb_) {
    self->frameCb_(self->latestFrame_.data(), w, h, imageInfo.frameId);
  }
}

void VisionService::WorkerLoop() {
  MAICRO_INFO("vision: worker thread start");
  std::vector<uint8_t> local;
  uint64_t metaTick = 0;
  int64_t costAccum = 0;
  uint64_t costCount = 0;

  while (workerRun_.load()) {
    int w = 0, h = 0;
    uint32_t fid = 0;
    {
      std::unique_lock<std::mutex> lk(frameMutex_);
      frameCv_.wait_for(lk, std::chrono::milliseconds(100),
                        [&] { return frameFresh_ || !workerRun_.load(); });
      if (!workerRun_.load()) break;
      if (!frameFresh_) continue;
      // 取走帧:  swap 避免整帧拷贝
      local.swap(latestFrame_);
      w = frameWidth_;
      h = frameHeight_;
      fid = frameId_;
      frameFresh_ = false;
    }
    if (!detector_ || !detector_->Ready()) continue;

    auto t0 = std::chrono::steady_clock::now();
    VisionFrameResult r = detector_->Detect(local.data(), w, h, fid);
    auto t1 = std::chrono::steady_clock::now();
    r.costMs =
        std::chrono::duration_cast<std::chrono::milliseconds>(t1 - t0).count();
    framesDetected_.fetch_add(1);
    costAccum += r.costMs;
    costCount++;

    // 画框回传: 无检测也要推空框, 否则 Pilot 上会残留上一次的框。
    // 参考实现只在非空时推, 那会留残影; 这里空结果也推(boxCount=0)。
    metaTick++;
    if ((int)(metaTick % (uint64_t)conf_.metaEveryNFrames) == 0) {
      // 官方 Pilot 渲染通道: 默认关闭(需 DPK 且实测会阻塞)。
      if (conf_.sendPilotMeta) {
        void *meta = detector_->BuildPilotMeta(r);
        if (meta) {
          T_DjiReturnCode rc = DjiLiveview_SendAiMetaToPilot(
              (T_DjiLiveViewStandardMetaData *)meta);
          if (rc == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
            boxesSent_.fetch_add(r.detections.size());
          } else {
            MAICRO_WARN("vision: SendAiMetaToPilot rc=0x%08llX",
                        (unsigned long long)rc);
          }
          free(meta);  // BuildPilotMeta 用 malloc 分配, 约定由调用方释放
        }
      }
    }

    // MOP 自绘路线: 无论有无检测都回调, 让 App 能清掉上一帧的框。
    // 只在非空时回调会导致框残留在画面上(与官方通道同样的坑)。
    if (conf_.enableResultCallback) {
      std::lock_guard<std::mutex> lk(cbMutex_);
      if (resultCb_) resultCb_(r);
    }

    if (conf_.perfLogEveryNFrames > 0 &&
        costCount >= (uint64_t)conf_.perfLogEveryNFrames) {
      MAICRO_INFO(
          "vision: perf frames=%llu avg=%.1fms recv=%llu drop=%llu boxes=%llu",
          (unsigned long long)framesDetected_.load(),
          (double)costAccum / (double)costCount,
          (unsigned long long)framesReceived_.load(),
          (unsigned long long)framesDropped_.load(),
          (unsigned long long)boxesSent_.load());
      costAccum = 0;
      costCount = 0;
    }
  }
  MAICRO_INFO("vision: worker thread exit");
}

}  // namespace maicro
