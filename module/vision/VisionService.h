#pragma once
/**
 * 图传拉流 + 目标检测 + 画框回传服务。
 *
 * 数据通路(参考 M400-parking-monitor 的 DetectorService):
 *   DjiLiveview_StartImageStream(PIXFMT_RGB_PACKED)
 *     -> 静态回调收 RGB 帧 -> 转 BGR -> **只保留最新一帧**
 *     -> 工作线程取帧 -> VisionDetectorBase::Detect
 *     -> BuildPilotMeta -> DjiLiveview_SendAiMetaToPilot(Pilot 端叠加画框)
 *     -> 结果回调(供业务侧/MOP 上报使用)
 *
 * 关于"推流": 本工程不做 RTMP 推流。DJI 的图传链路本身就是推流通道,
 * 检测框通过 SendAiMetaToPilot 交给 Pilot 渲染叠加, 无需自己编码推流。
 * 若将来要推给第三方(如地面站), 应另加模块, 不要混进本服务。
 *
 * 线程模型: 回调线程(PSDK 内部) 只入队, 不做推理; 推理在本类工作线程。
 * 这样 PSDK 回调不会被推理阻塞 —— 参考实现也是这个分工。
 */
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "dji_liveview.h"
#include "vision/VisionDetectorBase.h"
#include "vision/VisionTypes.h"

namespace maicro {

/// 检测结果回调。运行在本类工作线程, 实现方不得阻塞或做飞行动作。
using VisionResultCallback = std::function<void(const VisionFrameResult &)>;

/// 原始帧回调(建图模块用)。运行在图传收包线程, **必须立即返回**:
/// 实现方只做拷贝入队, 处理放到自己的线程。data 为 BGR888 连续存储。
using VisionFrameCallback =
    std::function<void(const uint8_t *bgr, int w, int h, uint32_t frameId)>;

struct VisionConfig {
  std::string enginePath;   ///< TensorRT engine 绝对路径
  std::string labelsPath;   ///< 类别名文件绝对路径
  float confThreshold = 0.35f;  ///< 小目标(无人机视角)宜偏低
  float nmsThreshold = 0.45f;
  /// 每 N 帧向 Pilot 推一次框。1=每帧都推。推理快而链路慢时调大可减负。
  int metaEveryNFrames = 1;
  /// 每 N 帧打一条性能日志, 0=不打
  int perfLogEveryNFrames = 60;
  /// 是否把结果回调出去(MOP 推框依赖它, 必须开)
  bool enableResultCallback = true;
  /**
   * 是否调用 DjiLiveview_SendAiMetaToPilot 让 Pilot 官方渲染框。
   * **默认关闭**: 官方文档说明该能力需 DPK 方式启动才生效, 我们直接跑 bin;
   * 且实测相关 Liveview 调用会阻塞初始化。改由 MOP 把坐标送到 App 自绘。
   */
  bool sendPilotMeta = false;
  /// 是否注册 Pilot AI 标签(同上, 默认关闭)
  bool registerPilotLabels = false;
  /**
   * 是否显式调用 DjiLiveview_Init。
   * **默认关闭**: 实测该调用会阻塞主线程(hrtimer_nanosleep), 导致整个
   * pipeline 起不来。PSDK 核心启动时已完成 Liveview 初始化
   * (日志 "Agent stream init success"), 无需重复调用。
   */
  bool callLiveviewInit = false;
  E_DjiLiveViewCameraPosition defaultCameraPosition = DJI_LIVEVIEW_CAMERA_POSITION_NO_1;
};

class VisionService {
 public:
  VisionService();
  ~VisionService();

  VisionService(const VisionService &) = delete;
  VisionService &operator=(const VisionService &) = delete;

  /**
   * 注入检测器实现。**必须在 Init 之前调用**。
   * 依赖注入而非内部 new: 便于在无 TensorRT 环境下注入空实现做联调。
   */
  void SetDetector(std::unique_ptr<VisionDetectorBase> detector);

  /// 加载模型。失败返回非 0, 此时服务不可用但不影响其他模块。
  int Init(const VisionConfig &conf);

  /**
   * 开始拉流并检测。
   * @param pos 相机挂载位(与云台/相机模块用的是同一套枚举)
   * @param source 码流源(广角/变焦/红外)
   */
  int Start(E_DjiLiveViewCameraPosition pos, E_DjiLiveViewCameraSource source);

  /// 暂停: 停止图传订阅, 保留模型。取证等独占带宽阶段用。
  int Pause();

  /// 从暂停恢复: 重新订阅图传。
  int Resume();

  /// 停止并释放模型。可重复调用。
  void Shutdown();

  VisionState State() const { return state_.load(); }
  bool IsRunning() const { return state_.load() == VisionState::RUNNING; }
  E_DjiLiveViewCameraPosition DefaultPosition() const { return conf_.defaultCameraPosition; }

  void SetResultCallback(VisionResultCallback cb);
  void SetFrameCallback(VisionFrameCallback cb);

  /// 累计统计, 供 MOP 查询或日志
  uint64_t FramesReceived() const { return framesReceived_.load(); }
  uint64_t FramesDetected() const { return framesDetected_.load(); }
  uint64_t FramesDropped() const { return framesDropped_.load(); }
  uint64_t BoxesSent() const { return boxesSent_.load(); }

  /**
   * PSDK 图传回调(静态, 因为 C 接口只能传函数指针)。
   * 内部通过 s_instance 找到服务实例 —— 因此**本服务是进程内单例**,
   * 同时开两路码流需要改成按 position 路由的实例表, 当前只支持一路。
   */
  static void OnImageFrame(E_DjiLiveViewCameraPosition position,
                           const uint8_t *buf, uint32_t len,
                           T_DjiLiveviewImageInfo imageInfo);

  /**
   * H264 裸流回调(回退路径)。本机不支持 PSDK 代解码图像流时走这里。
   * 当前先统计码流是否真的到达, 解码另行接入 —— 先证明链路通, 再堆解码。
   */
  static void OnH264Frame(E_DjiLiveViewCameraPosition position,
                          const uint8_t *buf, uint32_t len);

  /// 是否走 H264 回退路径
  bool UsingH264() const { return useH264_; }
  uint64_t H264Bytes() const { return h264Bytes_.load(); }
  uint64_t H264Callbacks() const { return h264Frames_.load(); }

 private:
  void WorkerLoop();
  void StopStreamLocked();
  int StartStreamLocked();

  std::unique_ptr<VisionDetectorBase> detector_;
  VisionConfig conf_;
  std::atomic<VisionState> state_{VisionState::UNINITIALIZED};

  E_DjiLiveViewCameraPosition pos_ = DJI_LIVEVIEW_CAMERA_POSITION_NO_1;
  E_DjiLiveViewCameraSource source_ = DJI_LIVEVIEW_CAMERA_SOURCE_DEFAULT;
  std::atomic<bool> streamOn_{false};

  std::thread worker_;
  std::atomic<bool> workerRun_{false};
  std::mutex stateMutex_;
  std::condition_variable wake_;

  // ---- 单帧槽(不排队) ----
  // 只保留最新帧: 推理慢于帧率时宁可丢帧, 也不能让画面与框越差越远。
  // 参考实现用 queue 但取前先 pop 到只剩一个, 等价于单槽, 这里直接用单槽更省拷贝。
  std::mutex frameMutex_;
  std::condition_variable frameCv_;
  std::vector<uint8_t> latestFrame_;  ///< BGR888 连续存储
  int frameWidth_ = 0;
  int frameHeight_ = 0;
  uint32_t frameId_ = 0;
  bool frameFresh_ = false;

  VisionResultCallback resultCb_;
  std::mutex cbMutex_;
  VisionFrameCallback frameCb_;  ///< 建图取帧通道, 收包线程调用

  std::atomic<uint64_t> framesReceived_{0};
  std::atomic<uint64_t> framesDetected_{0};
  std::atomic<uint64_t> framesDropped_{0};
  std::atomic<uint64_t> boxesSent_{0};

  // ---- H264 回退路径 ----
  bool useH264_ = false;
  std::atomic<uint64_t> h264Bytes_{0};
  std::atomic<uint64_t> h264Frames_{0};

  static VisionService *s_instance;
};

}  // namespace maicro
