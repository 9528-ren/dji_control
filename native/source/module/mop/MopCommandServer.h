#pragma once
#include "controller/FlightController.h"
#include "controller/GimbalController.h"
#include "controller/TrackStore.h"
#include "vision/VisionService.h"
#include "recon/ReconService.h"
#include "record/RecorderService.h"
#include "mop/NetBridge.h"
#include "mop/ManualPhotoReceipt.h"
#include "mop/CameraRangeProbe.h"
#include "dji_mop_channel.h"
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace maicro {
class VisionFollowBridge;
class MopCommandServer {
public:
  enum : uint16_t { CHANNEL_ID = 8888 };
  MopCommandServer();
  ~MopCommandServer();

  /**
   * @param track 航迹存储, 可为 nullptr(此时所有 TRK 命令回 ERROR:nostore)。
   *              生命周期必须长于本对象。
   */
  int Init(GimbalController *gimbal, FlightController *flight,
           TrackStore *track);

  /// 注入视觉服务(可选)。必须在 Init 之后、开始收包前调用。
  void SetVision(VisionService *v) { vision_ = v; }
  void SetFollowBridge(VisionFollowBridge*v){followBridge_=v;}
  /// 注入建图服务(可选)。MAP 指令依赖它。
  void SetRecon(ReconService *r) { recon_ = r; }
  /// 注入录制服务(可选)。REC 指令依赖它。
  void SetRecorder(RecorderService *r) { recorder_ = r; }
  void DeInit(void);

  int StartNetBridge(uint16_t port, const std::string &tlsCert = "",
                     const std::string &tlsKey = "",
                     const std::string &token = "");

  /// 注入硬件层(POS 位置上报需要 QueryDronePosition 等)。Init 后调用。
  void SetVehicle(VehicleBase *v) { vehicle_ = v; }

  /// 网络指令入口(NetBridge 收线程调用), 语义与 MOP 收包一行完全一致。
  void DispatchNetLine(const std::string &line);

  /// 任一控制链路存活(MOP 会话或网络口客户端)。失联保护判据, 线程安全。
  bool HasControlLink() {
    if (clientAlive_.load()) return true;
    if (net_ && net_->ClientCount() > 0) return true;
    return false;
  }



  /**
   * 把一行主动推送事件放入发送队列(供 FlightController 的航迹事件回调使用)。
   * 与 QueueResponse 同一队列, 但**不校验 running_**, 因为航迹事件可能在
   * DeInit 竞态窗口内产生; 队列在连接关闭时会被清空, 不会泄漏到下一个客户端。
   */
  void QueueEvent(const std::string &line);

  /**
   * P2 高频可丢事件专用入口(检测框 DET / 星数 RTK)。
   *
   * 与 QueueEvent 的本质区别: **覆盖式单槽, 不排队**。
   * 新值直接覆盖旧值 —— 高频数据只有最新一帧有意义, 排队只会让 App
   * 收到越来越旧的框, 还把 1024 的公共队列挤满导致 TRK/UPG 回包被丢。
   * 发送侧仅在 P0(飞行 ACK) 与 P1(可靠业务) 都空闲时才取用此槽,
   * 链路一忙立即让行, 保证控制指令永不被高频数据挤占。
   *
   * 与 QueueEvent 同样**不阻塞**: 调用方可能是飞行/视觉工作线程。
   */
  void QueueDetection(const std::string &line);

private:
  void NetPushLoop();
  void InitAndAccept(void);
  void AcceptLoop(void);
  void HandleClient(T_DjiMopChannelHandle clientCn, uint64_t session);
  void SendLoop(T_DjiMopChannelHandle clientCn, std::atomic<bool> *alive,
                uint64_t session);
  void DispatchCommand(const std::string &cmd);
  void QueueResponse(const std::string &resp);

  /** 处理 TRK,<rid>,<VERB>[,<arg>...] 形式的航迹命令 */
  void HandleTrackCommand(const std::string &cmd);

  /**
   * 处理 UPG,<VERB>[,args] 形式的分片升级命令。
   *
   * 与飞行/航迹完全隔离: 响应行统一 "UPG," 前缀, 不影响指令 ACK 语义。
   * 数据落到 kUpgradeDir 下的 staging 文件, UPG,END 校验通过后由
   * upgrade::CommitPending 落成 pending, 下次启动自动替换并 exec。
   */
  void HandleUpgradeCommand(const std::string &cmd);

  /** VIS,<VERB>[,args] 视觉控制: START/STOP/PAUSE/RESUME/STAT */
  void HandleVisionCommand(const std::string &cmd);
  /** MAP,<VERB>[,args] 建图控制: START/STOP/STAT/SAVE */
  void HandleMapCommand(const std::string &cmd);
  /** REC,<VERB>[,args] 数据录制: START[,dir]/STOP/STAT */
  void HandleRecordCommand(const std::string &cmd);
  void CloseUpgradeFile();

  GimbalController *gimbal_ = nullptr;
  FlightController *flight_ = nullptr;
  TrackStore *track_ = nullptr;
  /// 视觉服务, 可为 nullptr(未启用/初始化失败)。生命周期由 Pipeline 持有。
  VisionService *vision_ = nullptr;
  std::atomic<VisionFollowBridge*>followBridge_{nullptr};
  /// 建图服务, 可为 nullptr。生命周期由 Pipeline 持有。
  ReconService *recon_ = nullptr;
  /// 录制服务, 可为 nullptr。生命周期由 Pipeline 持有。
  RecorderService *recorder_ = nullptr;
  /// 硬件层(POS 上报取数), 可为 nullptr。生命周期由 Pipeline 持有。
  VehicleBase *vehicle_ = nullptr;
  ManualPhotoReceipt manualPhotoReceipt_;
  CameraRangeProbe cameraRangeProbe_;
  /// 网页直连网络口。未启动时为空。
  std::unique_ptr<NetBridge> net_;
  std::thread netPushThread_;
  T_DjiMopChannelHandle listenCn_ = nullptr;
  std::atomic<bool> running_{false};
  std::atomic<unsigned>activeClients_{0};
  std::mutex clientDrainMutex_;
  std::condition_variable clientDrain_;
  std::shared_ptr<std::thread> acceptThread_ = nullptr;

  // ---- 发送队列 ----
  // urgent_ 专放飞行/云台指令的 ACK(OK / ERROR:), 永远先发;
  // sendQueue_ 放 TRK/UPG/EVT 等批量回包。二者分开的理由见 QueueResponse。
  std::deque<std::string> urgent_;
  std::deque<std::string> sendQueue_;
  // P2 覆盖式单槽: DET 检测框 / RTK 星数等高频可丢数据。
  // 只保留最新一条, 空串表示无待发。与上面两个队列共用 sendMutex_。
  // **DET 与 RTK 各自独立槽**: 共用会互相覆盖 —— 30fps 的框会把 1Hz 的
  // 星数冲掉, 导致星数几乎发不出去。
  std::string detSlot_;
  std::string rtkSlot_;
  // 上次 1Hz RTK 上报时刻(SendLoop 局部即可, 但放成员便于将来其他路径复用)。
  std::chrono::steady_clock::time_point lastRtkPush_{};
  // 上次发送 P0/P1 的时刻, 用于 P2 空闲门控(距上次业务发送足够久才发高频)。
  std::chrono::steady_clock::time_point lastBusySend_{};
  // 上次发送 DET/VDET 的时刻, 防止跟踪模式下高频轮询 FOLLOW_STAT/PING 把框饿死。
  std::chrono::steady_clock::time_point lastDetSend_{};
  std::mutex sendMutex_;
  std::condition_variable sendCond_;

  // ---- 单客户端闸门 ----
  // 发送队列是**对象级共享**的, 不是每连接一份。若同时存在两个客户端会话,
  // A 的 QueueResponse 会被 B 的 SendLoop 取走, 回包发到另一条通道;
  // 两份心跳同时跑, 两路飞行指令还会抢同一个 TaskWorker 单槽。
  // App 看门狗判死后会重连, 而旧连接未必已拆完 —— 这个场景实际会发生。
  // 故约定: 只保留一个会话, 新连接到来即令旧会话退出(见 AcceptLoop)。
  // txMutex_ 串行化"检查会话有效性 + 实际发送"这一对动作。
  // 只靠 sessionSeq_ 比对是不够的: 比对通过后、SendData 真正发出前,
  // 新会话可能刚好接管, 于是旧会话又往旧通道发出一个残留包(并发测试实测到 1 个)。
  // 接管方在递增会话号后抢这把锁, 即可确保旧会话要么已发完、要么还没开始发。
  // **不能用 sendMutex_ 兼任**: 它保护队列, 而 SendData 可能阻塞数十毫秒,
  // 持它发送会把入队侧(含飞行工作线程的 QueueEvent)一起卡住。
  std::mutex txMutex_;
  std::mutex sessionMutex_;
  std::atomic<bool> clientAlive_{false};
  std::atomic<uint64_t> sessionSeq_{0};

  // ---- 分片升级状态(只在 MOP 收包线程读写, 无需加锁) ----
  int upgFd_ = -1;
  uint64_t upgSize_ = 0;      // 目标文件总字节
  uint64_t upgChunk_ = 0;     // 每片原始字节数
  uint64_t upgSeqTotal_ = 0;  // 总分片数
  uint64_t upgSeenCount_ = 0; // 已收到(去重后)的分片数
  std::string upgMd5_;        // 期望 MD5
  std::vector<uint8_t> upgSeen_; // 分片到达位图
};
} // namespace maicro