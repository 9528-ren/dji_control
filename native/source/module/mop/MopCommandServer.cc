#include "vision/VisionFollowBridge.h"
#include <limits>
#include "MopCommandServer.h"
#include "MaicroLogger.inl"
#include "controller/CommandTable.h"
#include "controller/TrackFlightSettings.h"
#include "controller/MotionSequence.h"
#include "mop/Md5.h"
#include "mop/NetworkInfo.h"
#include "mop/SelfUpgrade.h"
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>
#include <algorithm>
#include <chrono>
#include <ctime>
#include <cmath>
#include <mutex>
#include <stdio.h>
#include <stdlib.h>
#include <thread>

namespace maicro {
// 网络指令路由: NetBridge 收线程在调用 DispatchCommand 前设置,
// QueueResponse/HandleXxx 产生的同步响应据此只回发起连接。
thread_local NetBridge *tl_netRoute = nullptr;
thread_local uint64_t tl_netRouteGen = 0;
namespace {
std::string AttitudeFields(const VehicleTelemetry &frame) {
  if (!frame.attitudeValid) return {};
  char out[80];
  snprintf(out, sizeof(out), ",ATT,%.2f,%.2f,%.2f,%u",
           (double)frame.yawDeg, (double)frame.pitchDeg, (double)frame.rollDeg, frame.attitudeAgeMs);
  return out;
}

// Versioned extension: preserve legacy STAT field offsets and never relabel f[18].
std::string SeaLevelFields(const VehicleTelemetry &frame, bool relativeValid, float relativeHeight) {
  char out[128];
  const bool valid=frame.seaLevelAltitudeFresh && relativeValid && std::isfinite(relativeHeight);
  snprintf(out,sizeof(out),",ALTMSL1,%u,%.3f,%u,%.3f,fused",valid?1u:0u,
      valid ? (double)frame.altitude:0.0,frame.seaLevelAltitudeAgeMs,
      valid ? (double)relativeHeight:0.0);
  return out;
}

std::string RtkAbsoluteFields(const VehicleTelemetry &frame) {
  char out[192];
  const bool valid=frame.rtkPositionFresh && frame.rtkSolutionFresh;
  const unsigned age=std::max(frame.rtkPositionAgeMs,frame.rtkAgeMs);
  const bool ready=valid && frame.flightStatusFresh && frame.displayModeFresh && frame.attitudeValid;
  snprintf(out,sizeof(out),",RTKABS1,%u,%.3f,%u,%.9f,%.9f,%u,%u",valid?1u:0u,
    valid?(double)frame.rtkPosition.altitude:0.0,age,valid?frame.rtkPosition.latitude:0.0,
    valid?frame.rtkPosition.longitude:0.0,(unsigned)frame.rtkSolution,ready?1u:0u);
  return std::string(out)+",NAVSRC1,"+(frame.rtkSimulatorNavigation?"simulator":"rtk_native");
}
std::string FleetNavigation(const VehicleTelemetry &frame, bool relativeValid, float relativeHeight) {
  const unsigned solution = frame.rtkSolutionFresh ? frame.rtkSolution : 0;
  char out[160];
  if (!frame.rtkPositionFresh || !relativeValid || !std::isfinite(relativeHeight)) {
    snprintf(out, sizeof(out), "NAV3,,,,,%u,0", solution);
    return out;
  }
  const auto captured = std::chrono::system_clock::now().time_since_epoch();
  const auto timestamp = std::chrono::duration_cast<std::chrono::milliseconds>(captured).count() -
      std::max(frame.rtkPositionAgeMs, frame.rtkAgeMs);
  const auto &position = frame.rtkPosition;
  snprintf(out, sizeof(out), "NAV3,%.9f,%.9f,%.3f,%.3f,%u,%lld",
           position.latitude, position.longitude, (double)position.altitude,
           (double)relativeHeight, solution, (long long)timestamp);
  return out;
}

// 心跳周期。App 侧判死阈值 RX_DEAD_MS = SERVER_HB_MS*2+5000 = 35s
// (M3WidgetController.kt:81)。15s 改 5s 后留 7 倍余量: 即使个别心跳
// 被单条 SendData(实测 20~76ms) 或队列调度推迟, 也远够不到判死线。
// App 侧常量本轮不改: 它按 15s 推导仍得 35s 阈值, 收到更密的 HB 只会更安全。
const uint64_t kHeartbeatIntervalMs = 5000;
const char kHeartbeatText[] = "HB\n";

const uint32_t kMaxConsecutiveRecvErr = 100;

const size_t kMaxSendQueue = 1024;

// 飞行 ACK 专用队列上限。人手点击级频率, 正常绝不会堆积;
// 堆到这个量说明链路异常, 丢弃比无界增长安全。
const size_t kMaxUrgentQueue = 64;
const size_t kMaxCommandBytes = 4096;

// 每轮最多连续排空多少条回包。原先这个常量声明了却没用上, SendLoop 每轮只发一条,
// 升级传 4000+ 分片时逐条往返锁与条件变量, 吞吐被白白拖低。
const size_t kSendDrainBatch = 16;

// P2(DET/RTK 高频可丢)空闲门控: 距上次 P0/P1 业务发送至少这么久才发一条高频。
// 单条 SendData 实测 20~76ms, 120ms 约等于"让出 2~6 个业务发送窗口",
// 保证控制指令与可靠回包始终优先; 链路空闲时高频仍可达约 8Hz, 足够画框。
const uint64_t kIdleGapMs = 120;

// 收包连续出错的退避间隔。原实现只是累加计数不睡眠, 瞬时错误会在毫秒级
// 空转满 100 次直接放弃 —— "容忍"名存实亡, 还白烧 CPU。
const uint32_t kRecvErrBackoffUs = 20 * 1000;
} // namespace

MopCommandServer::MopCommandServer() {}
MopCommandServer::~MopCommandServer() { DeInit(); }

/**
 * 初始化 MOP 命令服务端: 保存三个业务对象指针, 接线航迹事件输出,
 * 启动 accept 线程。track 可为 nullptr, 此时 TRK 命令统一回 ERROR:nostore。
 * 事件回调运行在飞行工作线程, 故只做加锁入队, 不做任何阻塞操作。
 */
int MopCommandServer::Init(GimbalController *gimbal, FlightController *flight,
                           TrackStore *track) {
  gimbal_ = gimbal;
  flight_ = flight;
  track_ = track;
  running_ = true;

  // 航迹事件(TRK,EVT,...)经发送队列推给 App。
  // 注意: 此回调运行在飞行工作线程, QueueEvent 只加锁入队, 不做阻塞操作。
  if (flight_) {
    flight_->SetEventSink(
        [this](const std::string &line) { QueueEvent(line); });
  }

  acceptThread_ =
      std::make_shared<std::thread>(&MopCommandServer::InitAndAccept, this);
  return 0;
}

/**
 * 建立监听通道并进入 accept 循环(运行在独立线程)。
 * MOP 模块初始化可能晚于本线程启动, 故最多重试 5 次、每次间隔 2s。
 * 通道创建后 Bind 到 CHANNEL_ID, 随后循环 Accept。
 * 注: PSDK 3.17 无 Listen 接口, Bind 后直接 Accept 即为正确序列。
 */
void MopCommandServer::InitAndAccept(void) {
  int initTries = 0;
  while (running_ && initTries < 5) {
    T_DjiReturnCode ret = DjiMopChannel_Init();
    if (ret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      MAICRO_INFO("mop channel init success");
      break;
    }
    initTries++;
    MAICRO_WARN("mop channel init retry(%d) err=0x%08X", initTries, ret);
    sleep(2);
  }
  if (initTries >= 5) {
    MAICRO_ERROR("mop channel init failed after %d tries continue anyway",
                 initTries);
  }

  while (running_) {
    T_DjiReturnCode ret =
        DjiMopChannel_Create(&listenCn_, DJI_MOP_CHANNEL_TRANS_RELIABLE);
    if (ret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      ret = DjiMopChannel_Bind(listenCn_, CHANNEL_ID);
      if (ret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        MAICRO_INFO("mop cmd server started channel=%u", CHANNEL_ID);
        AcceptLoop();
        return;
      } else {
        MAICRO_ERROR("mop cmd server: bind error 0x%08X retry...", ret);
        DjiMopChannel_Destroy(listenCn_);
        listenCn_ = nullptr;
      }
    } else {
      MAICRO_WARN("mop cmd server: channel create retry err=0x%08X", ret);
    }
    sleep(2);
  }
}

/**
 * 停止服务: 置运行标志为 false, 关闭并销毁监听通道, 等 accept 线程退出。
 * 必须在释放 flight_/gimbal_/track_ 之前调用, 否则收包线程可能访问已析构对象。
 */
void MopCommandServer::DeInit(void) {
  running_ = false;
  // 网络口先停: 收线程还会调 DispatchCommand, 必须在业务对象析构前 join。
  if (net_) {
    net_->Stop();
  }
  if (netPushThread_.joinable()) netPushThread_.join();
  net_.reset();
  // 递增会话号并唤醒发送线程: 让当前会话的收发循环立刻看到失效并收尾,
  // 不必等 RecvData / 条件等待自然超时。否则 DeInit 返回后上层就析构
  // flight_/gimbal_/track_, 而收包线程可能仍在跑 —— 悬空指针窗口。
  {
    std::lock_guard<std::mutex> lk(sessionMutex_);
    ++sessionSeq_;
    clientAlive_.store(false);
  }
  sendCond_.notify_all();
  if (listenCn_) {
    DjiMopChannel_Close(listenCn_);
    DjiMopChannel_Destroy(listenCn_);
    listenCn_ = nullptr;
  }
  if (acceptThread_ && acceptThread_->joinable()) {
    acceptThread_->join();
  }
  std::unique_lock<std::mutex>drain(clientDrainMutex_);
  clientDrain_.wait(drain,[this]{return activeClients_.load()==0;});
  manualPhotoReceipt_.Stop();
  cameraRangeProbe_.Stop();
}

/**
 * accept 循环: 每 500ms 尝试接受一个客户端连接。
 * 接受成功即为该客户端起一个 detached 收包线程(HandleClient)。
 *
 * **只保留一个会话**: 发送队列是对象级共享的, 多会话并存会让回包串到别的
 * 通道、心跳重复下发, 两路指令还会抢同一个 TaskWorker 单槽。
 * App 看门狗判死即重连, 旧连接未必已拆完, 这个场景实际会发生。
 * 因此新连接到来时先令旧会话退出并等其收尾, 再接管 —— 而不是拒绝新连接
 * (拒新会让 App 重连永远失败, 因为它认定旧链路已死)。
 */
void MopCommandServer::AcceptLoop(void) {
  while (running_) {
    T_DjiMopChannelHandle clientCn = nullptr;
    T_DjiReturnCode ret = DjiMopChannel_Accept(listenCn_, &clientCn);
    if (ret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS && clientCn) {
      uint64_t session = 0;
      bool evicted = false;
      {
        std::lock_guard<std::mutex> lk(sessionMutex_);
        evicted = clientAlive_.load();
        // 递增会话号即令旧会话的收发循环退出(它们每轮比对该号)。
        session = ++sessionSeq_;
        clientAlive_.store(true);
      }
      // 唤醒旧会话的发送线程, 使其立刻发现会话失效。
      // **必须在释放 sessionMutex_ 之后做队列操作**: SendLoop 会在持有
      // sendMutex_ 的条件等待里求值谓词, 若在持 sessionMutex_ 时再去抢
      // sendMutex_, 两把锁的获取顺序就与 SendLoop 相反, 构成死锁风险。
      // 故这里统一约定: sessionMutex_ 与 sendMutex_ **绝不嵌套持有**。
      sendCond_.notify_all();
      {
        // 等旧会话把"正在发的那一条"发完并让出。拿到本锁即保证:
        // 旧会话此后每次发送前都会重新比对会话号, 不会再发出残留包。
        std::lock_guard<std::mutex> tlk(txMutex_);
      }
      {
        std::lock_guard<std::mutex> qlk(sendMutex_);
        urgent_.clear();
        sendQueue_.clear();
        detSlot_.clear();  // P2 槽同样清: 旧会话的框不得串到新客户端
        rtkSlot_.clear();
        lastBusySend_ = std::chrono::steady_clock::time_point{};
        lastDetSend_ = std::chrono::steady_clock::time_point{};
      }
      if (evicted) {
        MAICRO_WARN("mop cmd server: new client arrived while old session "
                    "alive; evicted old session");
      }
      MAICRO_INFO("mop cmd server: client connected session=%llu",
                  (unsigned long long)session);
      ++activeClients_;
      std::thread([this,clientCn,session]{
        HandleClient(clientCn,session);
        {std::lock_guard<std::mutex>l(clientDrainMutex_);--activeClients_;}
        clientDrain_.notify_all();
      }).detach();
    } else {
      usleep(500 * 1000);
    }
  }
}

/**
 * 单个客户端的收包循环(每客户端一个线程)。
 *
 * 按字节累积到缓冲区, **凑齐整行('\n')才解码**, 避免跨包汉字被截断损坏。
 * 每行交 DispatchCommand 处理。同时启动 SendLoop 线程负责回包与心跳。
 * 连续超时/错误达阈值才判链路断开, 单次超时不判死(实测对端仍活)。
 */
void MopCommandServer::HandleClient(T_DjiMopChannelHandle clientCn,
                                    uint64_t session) {
  char recvBuf[1024];
  uint32_t realLen = 0;
  std::string lineBuf;
  uint32_t timeoutCount = 0;
  uint32_t errBurst = 0;
  std::atomic<bool> alive{true};

  MAICRO_INFO("mop cmd server: handler start sendLoop+hb every %llums",
              (unsigned long long)kHeartbeatIntervalMs);

  std::thread sendThread(&MopCommandServer::SendLoop, this, clientCn, &alive,
                         session);

  // sessionSeq_ 变化说明已被新连接接管, 本会话必须尽快退出。
  while (running_ && sessionSeq_.load() == session) {
    T_DjiReturnCode ret = DjiMopChannel_RecvData(clientCn, (uint8_t *)recvBuf,
                                                 sizeof(recvBuf), &realLen);

    if (ret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
      timeoutCount = 0;
      errBurst = 0;
      if (realLen > 0) {
        if (lineBuf.size() + realLen > kMaxCommandBytes) {
          MAICRO_WARN(
              "mop command exceeds maximum length; dropping buffered input");
          lineBuf.clear();
          continue;
        }
        lineBuf.append(recvBuf, realLen);
        size_t pos;
        while ((pos = lineBuf.find('\n')) != std::string::npos) {
          std::string cmd = lineBuf.substr(0, pos);
          lineBuf.erase(0, pos + 1);
          if (!cmd.empty() && cmd.back() == '\r')
            cmd.pop_back();
          if (!cmd.empty()) {
            auto t0 = std::chrono::steady_clock::now();
            uint64_t ms0 =
                std::chrono::duration_cast<std::chrono::milliseconds>(
                    t0.time_since_epoch())
                    .count();
            // 升级分片每秒几十条, 逐条打日志会拖慢传输, 这里静默
            if (cmd.compare(0, 9, "UPG,DATA,") != 0) {
              MAICRO_INFO("mop [recv] cmd=%s t=%llums", cmd.c_str(),
                          (unsigned long long)ms0);
            }
            DispatchCommand(cmd);
          }
        }
      }
    } else if (ret == DJI_ERROR_SYSTEM_MODULE_CODE_TIMEOUT) {
      if (++timeoutCount % 100 == 1) {
        MAICRO_INFO("mop cmd server: recv timeout x%u link alive keep waiting",
                    timeoutCount);
      }
    } else if (ret == DJI_ERROR_MOP_CHANNEL_MODULE_CODE_CONNECTION_CLOSE) {
      MAICRO_INFO("mop cmd server: peer closed connection ret=0x%08X", ret);
      break;
    } else {
      if (++errBurst == 1 || errBurst % 50 == 0) {
        MAICRO_WARN(
            "mop cmd server: recv err burst ret=0x%08X count=%u (tolerating)",
            ret, errBurst);
      }
      // 退避: 否则瞬时错误会瞬间累满阈值, 容忍机制形同虚设。
      usleep(kRecvErrBackoffUs);
      if (errBurst >= kMaxConsecutiveRecvErr) {
        MAICRO_ERROR("mop cmd server: too many consecutive recv errors (%u) "
                     "give up ret=0x%08X",
                     errBurst, ret);
        break;
      }
    }
  }

  alive = false;
  sendCond_.notify_all();
  if (sendThread.joinable())
    sendThread.join();

  // 只有仍是当前会话才落标志/清队列: 被新连接接管时队列已属新会话,
  // 旧会话在这里清理会把新客户端的回包一并丢掉。
  // 两把锁分别获取、绝不嵌套(理由见 AcceptLoop)。
  bool stillCurrent = false;
  {
    std::lock_guard<std::mutex> lk(sessionMutex_);
    stillCurrent = (sessionSeq_.load() == session);
    if (stillCurrent) {
      clientAlive_.store(false);
    }
  }
  if (stillCurrent) {
    std::lock_guard<std::mutex> qlk(sendMutex_);
    urgent_.clear();
    sendQueue_.clear();
    detSlot_.clear();  // 同上: 会话结束清 P2 槽
    rtkSlot_.clear();
    lastBusySend_ = std::chrono::steady_clock::time_point{};
  }

  DjiMopChannel_Close(clientCn);
  DjiMopChannel_Destroy(clientCn);
  MAICRO_INFO("mop cmd server: handler exit");
}

/**
 * 发送线程: 排空发送队列并按周期下发心跳("HB\n")。
 *
 * 发送顺序: **urgent_(飞行指令 ACK) 优先于 sendQueue_(TRK/UPG/EVT)**。
 * App 侧等 ACK 上限 4 秒, 若 ACK 排在成批升级分片回包之后就可能超时,
 * 被误判为"未送达"——而飞机其实已经动了。
 * 每轮最多排空 kSendDrainBatch 条, 减少逐条往返锁与条件变量的开销;
 * 但每条仍单独 SendData, 不合并成一个大包(App 按行解析, 且合并会放大单次阻塞)。
 *
 * **独立线程而非在收包线程里发**: 早期版本共用一个线程时,
 * 一次 SendData 阻塞会把收包也卡住, 表现为指令延迟累积。
 * 心跳周期须与 App 侧看门狗阈值匹配, 否则 App 会误判链路中断。
 * 发送耗时超 10ms 或非心跳包都记日志, 便于定位链路抖动。
 */
void MopCommandServer::SendLoop(T_DjiMopChannelHandle clientCn,
                                std::atomic<bool> *alive, uint64_t session) {
  auto lastHb = std::chrono::steady_clock::now();

  // 发送与会话校验绑定。txMutex_ 只保证"校验 -> 发出"这一对动作不被接管打断,
  // 但**它挡不住旧会话回到循环再取下一条**: 批量排空里 sessionValid() 通过后,
  // 若此刻发生接管, 下一条仍会被取走并发出(实测漏出 1 个包)。
  // 因此每条待发数据都必须在**取出它的那个临界区内**连带校验会话号 ——
  // 见下面 takeNext(): 取条目与校验共用 sendMutex_, 接管方推进会话号后
  // 再抢 txMutex_, 于是旧会话要么已发完在途那一条, 要么取不到新条目。
  // retryable: **按来源队列判定, 不按字符串前缀**。
  // 飞行 ACK 与部分业务应答都是 "OK"/"ERROR:" 前缀, 无法从内容区分;
  // 只有 urgent_ 取出的才是飞行 ACK(严禁重发), sendQueue_ 取出的才可重试。
  // 返回值仍表示"会话是否存活"(false=退出 SendLoop), 与原语义一致。
  auto sendOne = [&](const std::string &data, bool retryable) -> bool {
    // P1 可靠业务失败后就地限次重试(3 次, 50/100/200ms 退避)。
    // 就地重试而非回队首: 避免打乱顺序与重复入队的竞态。
    const int kMaxTry = retryable ? 3 : 1;
    for (int attempt = 0; attempt < kMaxTry; ++attempt) {
      std::lock_guard<std::mutex> tlk(txMutex_);
      if (sessionSeq_.load() != session || !alive->load() || !running_) {
        return false;
      }
      uint32_t sentLen = 0;
      auto s0 = std::chrono::steady_clock::now();
      T_DjiReturnCode sret = DjiMopChannel_SendData(
          clientCn, (uint8_t *)data.c_str(), data.size(), &sentLen);
      auto s1 = std::chrono::steady_clock::now();
      auto sendCostMs =
          std::chrono::duration_cast<std::chrono::milliseconds>(s1 - s0)
              .count();
      if (sendCostMs > 10 || data != "HB\n")
        MAICRO_INFO("mop SendData cost=%lldms ret=0x%08X sent=%u",
                    (long long)sendCostMs, sret, sentLen);
      if (sret == DJI_ERROR_MOP_CHANNEL_MODULE_CODE_CONNECTION_CLOSE) {
        MAICRO_INFO("mop sendLoop: connection close detected");
        alive->store(false);
        return false;
      }
      if (sret == DJI_ERROR_SYSTEM_MODULE_CODE_SUCCESS) {
        return true;
      }
      // 失败: 可重试且还有次数则退避后再试; 否则丢弃并计数。
      const bool lastTry = (attempt + 1 >= kMaxTry);
      if (sret == DJI_ERROR_SYSTEM_MODULE_CODE_TIMEOUT) {
        MAICRO_WARN("mop sendLoop: send timeout ret=0x%08X try=%d/%d", sret,
                    attempt + 1, kMaxTry);
      } else {
        MAICRO_WARN("mop sendLoop: send err ret=0x%08X try=%d/%d", sret,
                    attempt + 1, kMaxTry);
      }
      if (lastTry) {
        if (retryable) {
          MAICRO_ERROR("mop sendLoop: reliable packet dropped after %d tries",
                       kMaxTry);
        }
        // 不可重试类(飞行 ACK / 心跳 / P2)失败即弃: 严禁重发飞行指令。
        return true;
      }
      usleep((useconds_t)(50 * 1000) << attempt);  // 50/100/200ms
    }
    return true;
  };

  // 会话是否仍有效: 被新连接接管后立即退出, 不再往旧通道发任何数据。
  auto sessionValid = [&] {
    return alive->load() && running_ && sessionSeq_.load() == session;
  };

  while (sessionValid()) {
    std::string item;
    // 本条是否来自 P1 可靠业务队列(只有它可重试; P0 飞行 ACK 严禁重发)。
    bool itemRetryable = false;
    {
      std::unique_lock<std::mutex> lk(sendMutex_);
      auto nextHb = lastHb + std::chrono::milliseconds(kHeartbeatIntervalMs);
      sendCond_.wait_until(lk, nextHb, [&] {
        return !urgent_.empty() || !sendQueue_.empty() || !detSlot_.empty() ||
               !rtkSlot_.empty() || !sessionValid();
      });
      if (!sessionValid())
        return;
      // **心跳按时间独立判定, 不再要求队列为空**。
      // 原实现只在 urgent_ 与 sendQueue_ 皆空时才发 HB: 队列一旦持续非空
      // (DET 30fps / TRK LIST 几百行 / 升级分片数千条), 心跳就永远发不出去,
      // App 侧 RX_DEAD_MS=35s 看门狗判死并重连 —— 这就是"PSDK 又断了"的真因。
      // 改为到期即先发 HB, 与队列长度无关。
      if (std::chrono::steady_clock::now() >= nextHb) {
        lastHb = std::chrono::steady_clock::now();
        lk.unlock();
        if (!sendOne(std::string(kHeartbeatText), false))
          return;
        continue;
      }
      // **1Hz 主动上报 RTK 星数与解状态**。
      // 原先只有被动查询 TRK,<rid>,RTK(App 问才答), 所以状态栏看不到星数。
      // 数据载荷侧早就有: FlightController::QueryRtkStatus 一次给出
      // 解状态/是否固定/星数/网络状态(VehicleDjiPsdk 订阅 POSITION_FUSED
      // 的 visibleSatelliteNumber)。这里写 P2 覆盖槽, 与 DET 同级让行,
      // 1Hz 约 20B, 带宽可忽略。
      if (flight_ && std::chrono::steady_clock::now() - lastRtkPush_ >=
                         std::chrono::seconds(1)) {
        lastRtkPush_ = std::chrono::steady_clock::now();
        uint8_t sol = 0, net = 0;
        bool fixed = false;
        uint16_t sat = 0;
        flight_->QueryRtkStatus(sol, fixed, sat, net);
        char rbuf[64];
        snprintf(rbuf, sizeof(rbuf), "RTK,%u,%d,%u,%u\n", (unsigned)sol,
                 fixed ? 1 : 0, (unsigned)sat, (unsigned)net);
        rtkSlot_ = rbuf;  // 独立 P2 槽, 不与 DET 互相覆盖
        sendCond_.notify_one();
      }
      // **取条目时必须连带复核会话号**: 条件等待醒来与真正取出之间可能已被接管,
      // 此时条目属于新会话, 旧会话不得取走。
      if (sessionSeq_.load() != session) {
        return;
      }
      // ---- 三级优先级取序 ----
      // P0 飞行/云台 ACK: 永远最先, 语义零改动。
      // P1 可靠业务(TRK/UPG/VIS 应答): 次之。
      // P2 高频可丢(DET/RTK): **仅当 P0/P1 皆空且距上次业务发送 >= kIdleGapMs**
      //    才发一条 —— 链路一忙立即让行, 控制指令永不被高频挤占。
      const auto nowTp = std::chrono::steady_clock::now();
      if (!urgent_.empty()) {
        item = std::move(urgent_.front());
        urgent_.pop_front();
        lastBusySend_ = nowTp;
      } else if (!sendQueue_.empty()) {
        item = std::move(sendQueue_.front());
        sendQueue_.pop_front();
        lastBusySend_ = nowTp;
        itemRetryable = true;  // P1: TRK/UPG/VIS 应答, 失败可限次重试
      } else if (!rtkSlot_.empty() &&
                 nowTp - lastBusySend_ >=
                     std::chrono::milliseconds(kIdleGapMs)) {
        // RTK 优先于 DET: 1Hz 低频且是用户要看的状态, 不能被 30fps 框饿死。
        item = std::move(rtkSlot_);
        rtkSlot_.clear();
      } else if (!detSlot_.empty() &&
                 (nowTp - lastBusySend_ >=
                      std::chrono::milliseconds(kIdleGapMs) ||
                  nowTp - lastDetSend_ >=
                      std::chrono::milliseconds(200))) {
        item = std::move(detSlot_);
        detSlot_.clear();
        lastDetSend_ = nowTp;
        // 不更新 lastBusySend_: P2 不算"业务忙", 否则连续高频会自我抑制。
      } else {
        // 无可发或 P2 尚未到空闲窗口: 回到条件等待。
        // 若槽非空只是在等空闲窗口, 需定时醒来复查, 否则会睡到下次心跳。
        if (!detSlot_.empty() || !rtkSlot_.empty()) {
          sendCond_.wait_for(lk, std::chrono::milliseconds(kIdleGapMs));
        }
        continue;
      }
    }
    {
      auto t0 = std::chrono::steady_clock::now();
      uint64_t ms0 = std::chrono::duration_cast<std::chrono::milliseconds>(
                         t0.time_since_epoch())
                         .count();
      // 分片 ACK 同样静默, 避免 4000+ 条日志拖慢升级
      if (item.compare(0, 6, "UPG,D,") != 0) {
        MAICRO_INFO("mop [send] data=%s t=%llums", item.c_str(),
                    (unsigned long long)ms0);
      }
    }
    if (!sendOne(item, itemRetryable))
      return;

    // 批量排空: 一轮内继续发, 直到两个队列都空或达到批量上限。
    // 每发一条都重新检查会话有效性, 避免被接管后仍继续发。
    for (size_t n = 1; n < kSendDrainBatch && sessionValid(); ++n) {
      std::string next;
      bool nextRetryable = false;
      {
        std::lock_guard<std::mutex> lk(sendMutex_);
        // 同上: 取出与复核在同一临界区, 杜绝接管后继续取走新会话的回包。
        if (sessionSeq_.load() != session) {
          return;
        }
        // 批量排空期间也要保心跳: 单条 SendData 实测 20~76ms,
        // 16 条批量最坏约 1.2s, 虽远小于 35s 判死, 但仍按到期优先发 HB,
        // 避免长队列下批量循环连续多轮把心跳一直往后推。
        if (std::chrono::steady_clock::now() - lastHb >=
            std::chrono::milliseconds(kHeartbeatIntervalMs)) {
          lastHb = std::chrono::steady_clock::now();
          next = kHeartbeatText;
        } else if (!urgent_.empty()) {
          next = std::move(urgent_.front());
          urgent_.pop_front();
          lastBusySend_ = std::chrono::steady_clock::now();
        } else if (!sendQueue_.empty()) {
          next = std::move(sendQueue_.front());
          sendQueue_.pop_front();
          lastBusySend_ = std::chrono::steady_clock::now();
          nextRetryable = true;  // P1 可重试
        } else {
          // 批量排空只服务 P0/P1。P2 留给外层循环做空闲门控,
          // 否则批量里连发高频会绕过 kIdleGapMs 让行策略。
          break;
        }
      }
      if (next.compare(0, 6, "UPG,D,") != 0) {
        MAICRO_INFO("mop [send] data=%s", next.c_str());
      }
      if (!sendOne(next, nextRetryable))
        return;
    }
  }
}

/**
 * 把一行响应放入发送队列(线程安全)。
 *
 * **飞行/云台指令的 ACK(OK / ERROR:) 走 urgent_, 其余走 sendQueue_。**
 * 二者分开的原因: App 等 ACK 上限 4 秒, 而升级期间会有成批分片回包;
 * 若混在一个队列里排队, ACK 可能等不到就超时, App 误判"未送达",
 * 可飞机已经执行了动作。urgent_ 永远先发, 且不与批量回包共用容量上限,
 * 因此批量回包再多也挤不掉飞行 ACK。
 *
 * 队列满则丢弃并告警 —— 宁可丢一条回包, 也不让队列无界增长吃掉内存。
 * urgent_ 上限单独给一个小值: 飞行指令是人手点击级频率, 堆到几十条
 * 就说明链路已经不正常, 此时丢弃比无界增长安全。
 */
void MopCommandServer::QueueResponse(const std::string &resp) {
  // 网络指令的同步响应: 只回发起连接, 不进 MOP 队列(避免串台)。
  if (tl_netRoute) {
    tl_netRoute->SendToDispatcher(resp);
    return;
  }
  const bool isCmdAck = resp.compare(0, 3, "OK\n") == 0 ||
                        resp.compare(0, 6, "ERROR:") == 0;
  std::lock_guard<std::mutex> lk(sendMutex_);
  if (isCmdAck) {
    if (urgent_.size() >= kMaxUrgentQueue) {
      MAICRO_WARN("mop urgent queue full; cmd ack dropped");
      return;
    }
    urgent_.push_back(resp);
  } else {
    if (sendQueue_.size() >= kMaxSendQueue) {
      MAICRO_WARN("mop send queue full; response dropped");
      return;
    }
    sendQueue_.push_back(resp);
  }
  sendCond_.notify_one();
}

/**
 * 把一行主动事件放入发送队列(线程安全)。与响应同一队列。
 * **不校验 running_**: 航迹事件可能在 DeInit 竞态窗口内产生,
 * 此时入队无害 —— 连接关闭时队列会被清空, 不会串到下一个客户端。
 */
void MopCommandServer::QueueEvent(const std::string &line) {
  // 主动事件(TRK,EVT 等)同时广播给网络客户端。
  if (net_) net_->Broadcast(line);
  // 与 QueueResponse 同一队列。不校验 running_: 航迹事件可能在 DeInit
  // 竞态窗口内 产生, 此时入队无害(连接关闭时队列会被清空,
  // 不会串到下一个客户端)。
  std::lock_guard<std::mutex> lk(sendMutex_);
  if (sendQueue_.size() >= kMaxSendQueue) {
    MAICRO_WARN("mop send queue full; event dropped");
    return;
  }
  sendQueue_.push_back(line);
  sendCond_.notify_one();
}

/**
 * P2 高频可丢事件: 覆盖式单槽, 永不排队、永不占用公共队列容量。
 * 只加锁赋值, 不阻塞 —— 调用方可能是视觉/飞行工作线程。
 */
void MopCommandServer::QueueDetection(const std::string &line) {
  if (net_) net_->Broadcast(line);
  {
    std::lock_guard<std::mutex> lk(sendMutex_);
    detSlot_ = line;  // 覆盖: 旧帧直接丢, 只有最新一帧有意义
  }
  sendCond_.notify_one();
}

/**
 * 指令分发。三条独立协议互不干扰:
 *   TRK,...  航迹与语音脚本(独立 rid 与聚合语义)
 *   UPG,...  分片自升级(独立响应前缀)
 *   其余     12 条飞行/云台指令, 查 CommandTable 分派, 回 OK / ERROR:unknown
 * 飞行指令的 ACK 语义(只认 OK/ERROR: 前缀、发送前清队列、严禁重发)保持不变。
 * UPG,DATA 分片不逐条打日志, 否则会刷满日志。
 */
void MopCommandServer::DispatchCommand(const std::string &cmd) {
  if (cmd.compare(0, 9, "UPG,DATA,") != 0) {
    MAICRO_INFO("mop cmd: %s", cmd.c_str());
  }

  // Read-only NIC query, independent from flight authority and navigation gates.
  if (cmd.compare(0, 4, "NET,") == 0) {
    for (const auto &line : network_info::Handle(cmd)) QueueResponse(line);
    return;
  }

  // 航迹命令走独立协议(TRK,<rid>,<VERB>...), 与 12 条飞行指令完全隔离:
  // 飞行指令的 ACK 语义(只认 OK/ERROR: 前缀、发送前清队列、不重发)一字不动。
  if (cmd.compare(0, 4, "TRK,") == 0) {
    HandleTrackCommand(cmd);
    return;
  }

  // 分片升级(UPG,...) 同样走独立前缀, 不影响飞行指令 ACK
  if (cmd.compare(0, 4, "UPG,") == 0) {
    HandleUpgradeCommand(cmd);
    return;
  }

  // 视觉控制走独立前缀, 同样不影响飞行指令 ACK 语义
  if (cmd.compare(0, 4, "VIS,") == 0) {
    HandleVisionCommand(cmd);
    return;
  }

  // 建图控制走独立前缀
  if (cmd.compare(0, 4, "MAP,") == 0) {
    HandleMapCommand(cmd);
    return;
  }

  // 数据录制走独立前缀(IMU/RTK/姿态/点云时间戳落盘)
  if (cmd.compare(0, 4, "REC,") == 0) {
    HandleRecordCommand(cmd);
    return;
  }

  if (cmd == "HEARTBEAT") {
    QueueResponse("OK\n");
    return;
  }
  if (cmd == "CANCEL_BRAKE") {
    if (!vehicle_ || !vehicle_->IsFlightCtrlReady()) {
      QueueResponse("ERROR:flightctrl\n");
      return;
    }
    if (vehicle_->CancelEmergencyBrake(/*force=*/true) != 0) {
      QueueResponse("ERROR:brake_cancel_failed\n");
      return;
    }
    QueueResponse("OK\n");
    return;
  }

  // 查集中指令表(见 CommandTable.h)。原先这里是 12 个 else-if 字符串比较,
  // 原生Pilot控件已移除；保留共享MOP指令映射以兼容现有遥控APP。
  const CommandSpec *spec = FindCommandByName(cmd);
  if (!spec) {
    QueueResponse("ERROR:unknown\n");
    return;
  }
  if (spec->target == CmdTarget::FLIGHT) {
    if (!flight_->PostCmd(static_cast<FlightCmd>(spec->code))) {
      QueueResponse("ERROR:stop_pending\n");
      return;
    }
  } else {
    gimbal_->PostCmd(static_cast<GimbalCmd>(spec->code));
  }
  QueueResponse("OK\n");
}

namespace {
// 按逗号切分, 保留空字段(STAT 的 name 可能为空, App 侧依赖固定字段位)
std::vector<std::string> SplitComma(const std::string &s) {
  std::vector<std::string> out;
  size_t start = 0;
  while (true) {
    size_t p = s.find(',', start);
    if (p == std::string::npos) {
      out.push_back(s.substr(start));
      break;
    }
    out.push_back(s.substr(start, p - start));
    start = p + 1;
  }
  return out;
}

// 航迹状态的线上短标记, 与 EVT 事件用同一套词汇(RUN/DONE/ABORT/ERR)
const char *TrackStateName(TrackState s) {
  switch (s) {
    case TrackState::RETURNING: return "RETURN";
    case TrackState::LANDED: return "LANDED";
  case TrackState::RUNNING:
    return "RUN";
  case TrackState::DONE:
    return "DONE";
  case TrackState::ABORTED:
    return "ABORT";
  case TrackState::FAILED:
    return "ERR";
  case TrackState::IDLE:
  default:
    return "IDLE";
  }
}
} // namespace

// 处理 TRK,<rid>,<VERB>[,<arg>...] 航迹命令。
// 与 12 条飞行指令完全隔离: 响应行一律带 TRK,<rid>, 前缀, 飞行指令的 ACK
// 语义不受影响。 所有文件 IO 都在 MOP 线程(本函数所在线程)完成,
// 不进飞行工作线程。
void MopCommandServer::HandleTrackCommand(const std::string &cmd) {
  std::vector<std::string> f = SplitComma(cmd);
  std::string rid = (f.size() > 1) ? f[1] : "0";

  auto emit = [&](const std::string &payload) {
    QueueResponse("TRK," + rid + "," + payload + "\n");
  };
  auto emitErr = [&](const char *code) {
    QueueResponse("TRK," + rid + ",ERROR:" + code + "\n");
  };

  if (f.size() < 3) {
    emitErr("badcmd");
    return;
  }
  const std::string &verb = f[2];
  if (verb == "PHOTO_WATCH" || verb == "PHOTO_RECEIPT") {
    if (f.size() != 4 || f[3].size() != 32 ||
        f[3].find_first_not_of("0123456789abcdef") != std::string::npos) {
      emitErr("badrequest");
      return;
    }
    if (!vehicle_) { emitErr("camera_unavailable"); return; }
    const char *state = nullptr;
    if (verb == "PHOTO_WATCH") {
      if (flight_ && flight_->IsTrackRunning()) { emitErr("busy"); return; }
      state = manualPhotoReceipt_.Start(f[3], [this] {
        if (flight_ && flight_->IsTrackRunning()) return -1;
        return vehicle_->TrackPhotoState();
      });
      if (!state) { emitErr("busy"); return; }
    } else {
      state = manualPhotoReceipt_.Status(f[3]);
    }
    emit("OK,PHOTO," + f[3] + "," + state);
    return;
  }
  if(verb=="RANGE_READ" || verb=="RANGE_STAT") {
    if(f.size()!=4||f[3].empty()||f[3].size()>48||f[3].find_first_not_of("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-")!=std::string::npos){emitErr("range_args");return;}
    if(!vehicle_){emitErr("camera_unavailable");return;}
    if(verb=="RANGE_READ") {
      const std::string result=cameraRangeProbe_.Start(f[3],[this]{return vehicle_->ReadCameraTargetRange();});
      if(result!="OK"){emitErr(result.c_str());return;}
    }
    emit("OK,"+cameraRangeProbe_.Status(f[3]));return;
  }
  if (verb == "OBSERVE_FRAME") {
    // TRK,<rid>,OBSERVE_FRAME,<observation epoch>,<detected object ID>
    const auto parseId = [](const std::string &text, uint64_t &value) {
      if (text.empty() || text.size() > 20) return false;
      value = 0;
      for (char digit : text) {
        if (digit < '0' || digit > '9') return false;
        const auto n = static_cast<uint64_t>(digit - '0');
        if (value > (std::numeric_limits<uint64_t>::max() - n) / 10) return false;
        value = value * 10 + n;
      }
      return value != 0;
    };
    uint64_t epoch = 0;
    uint64_t id = 0;
    if (f.size() != 5 || !parseId(f[3], epoch) || !parseId(f[4], id)) {
      emitErr("observation_args");
      return;
    }
    const auto *bridge = followBridge_.load();
    if (!bridge) { emitErr("vision_unavailable"); return; }
    S_MaicroGimbalAngles angles{};
    const bool hasPitch = vehicle_ && vehicle_->IsGimbalAvailable() &&
        vehicle_->QueryTrackGimbalAngles(angles) == 0 && std::isfinite(angles.pitch);
    const auto framing = bridge->ObservationFraming(epoch, id,
        hasPitch ? static_cast<double>(angles.pitch) : std::numeric_limits<double>::quiet_NaN());
    emit("OK,FRAMING," + std::string(framing.state) + "," + std::to_string(epoch) + "," +
        std::to_string(id) + "," + std::to_string(framing.frame) + "," +
        std::to_string(framing.ageMs) + "," + std::to_string(framing.classId) + "," +
        (hasPitch ? std::to_string(angles.pitch) : "") + ",POSITION_UNVERIFIED");
    return;
  }
  if(verb=="OBSERVE_CLASSES" || verb=="OBSERVE_START" || verb=="OBSERVE_STAT" || verb=="OBSERVE_STOP") {
    auto *bridge=followBridge_.load();
    if(!bridge){emitErr("vision_unavailable");return;}
    if(verb=="OBSERVE_START") {
      if(f.size()!=4){emitErr("observation_args");return;}
      int klass=-1;
      if(f[3]!="ALL") {
        if(f[3].empty()||f[3].size()>2||f[3].find_first_not_of("0123456789")!=std::string::npos){emitErr("observation_class");return;}
        klass=std::stoi(f[3]);
        if(!DetectionCatalog::Valid(klass)){emitErr("observation_class");return;}
      }
      if(const char *error=bridge->Observe(klass)){emitErr(error);return;}
      emit("OK,QUEUED");return;
    }
    if(f.size()!=3){emitErr("observation_args");return;}
    if(verb=="OBSERVE_CLASSES"){emit("OK,"+DetectionCatalog::Describe());return;}
    if(verb=="OBSERVE_STOP"){bridge->StopObservation();emit("OK,QUEUED");return;}
    emit("OK,"+bridge->ObservationStatus());return;
  }
  // Atomic parameterized task: kind,heading,speed,class,limit,pitch,navPolicy,ratio.
  if(verb=="ROI_SET"){
    auto*b=followBridge_.load();if(!b){emitErr("vision_unavailable");return;}
    if(f.size()!=9){emitErr("roi_args");return;}
    uint64_t ids[2];for(int i=0;i<2;i++){const auto&s=f[i+3];if(s.empty()||s.size()>19||s.find_first_not_of("0123456789")!=std::string::npos){emitErr("roi_args");return;}ids[i]=strtoull(s.c_str(),nullptr,10);}
    float values[4];for(int i=0;i<4;i++){char*end=nullptr;values[i]=strtof(f[i+5].c_str(),&end);if(f[i+5].empty()||*end||!std::isfinite(values[i])){emitErr("roi_args");return;}}
    if(const char*e=b->RegionSet(ids[0],ids[1],values[0],values[1],values[2],values[3])){emitErr(e);return;}
    emit("OK,ROI_ARMED");return;
  }
  if(verb=="TASK_START"||verb=="TASK_SPEED"){
    auto*bridge=followBridge_.load();if(!bridge){emitErr("vision_unavailable");return;}
    auto number=[](const std::string&s,float&v){char*end=nullptr;v=strtof(s.c_str(),&end);return !s.empty()&&!*end&&std::isfinite(v);};
    if(verb=="TASK_SPEED"){
      float speed;if(f.size()!=4||!number(f[3],speed)){emitErr("task_speed");return;}
      if(const char*e=bridge->TaskSpeed(speed)){emitErr(e);return;}
      emit("OK,SPEED,"+std::to_string(speed));return;
    }
    if((f.size()!=11&&f.size()!=13)||(f[3]!="FOLLOW"&&f[3]!="PHOTO"&&f[3]!="ROI_FOLLOW"&&f[3]!="ROI_PHOTO")){emitErr("task_args");return;}
    VisionTaskSettings s;float klass,policy;
    s.kind=f[3]=="PHOTO"?VisionTaskSettings::PHOTO:f[3]=="ROI_PHOTO"?VisionTaskSettings::ROI_PHOTO:f[3]=="ROI_FOLLOW"?VisionTaskSettings::ROI_FOLLOW:VisionTaskSettings::PERSON;
    if(s.Manual()){
      if(f.size()!=13){emitErr("task_args");return;}
      uint64_t*ids[]={&s.roiEpoch,&s.roiToken};for(int i=0;i<2;i++){const auto&v=f[i+11];if(v.empty()||v.size()>19||v.find_first_not_of("0123456789")!=std::string::npos){emitErr("task_args");return;}*ids[i]=strtoull(v.c_str(),nullptr,10);}
    }else if(f.size()!=11){emitErr("task_args");return;}
    if(!number(f[4],s.heading)||!number(f[5],s.speed)||!number(f[6],klass)||klass!=std::floor(klass)||klass<0||klass>=80||
       !number(f[7],s.limitM)||!number(f[8],s.cameraPitch)||!number(f[9],policy)||(policy!=0&&policy!=1)||!number(f[10],s.heightFraction)){
      emitErr("task_args");return;
    }
    s.targetClass=(int)klass;s.navigation=policy==1?VisionNavigationPolicy::FloatOrFix:VisionNavigationPolicy::FusedPosition;
    if(!s.Valid()){emitErr("task_args");return;}
    if(const char*e=bridge->TaskStart(s)){emitErr(e);return;}
    emit("OK,QUEUED");return;
  }
  if(verb=="FOLLOW_RECON" || verb=="FOLLOW_RECON_V2" || verb=="FOLLOW_DETECT" || verb=="FOLLOW_DETECT_STOP" || verb=="FOLLOW_START" || verb=="FOLLOW_STOP" || verb=="FOLLOW_STAT" || verb=="FOLLOW_PING"){
    auto*bridge=followBridge_.load();
    if(!bridge){emitErr("follow_unavailable");return;}
    if(verb=="FOLLOW_RECON_V2"){
      if(f.size()!=8){emitErr("follow_args");return;}
      float value[5];char*end=nullptr;
      for(int i=0;i<5;++i){value[i]=strtof(f[i+3].c_str(),&end);if(f[i+3].empty()||*end||!std::isfinite(value[i])){emitErr("follow_args");return;}}
      FollowSettings settings;settings.speed=value[3];settings.heightFraction=value[4];
      if(value[0]<0||value[0]>=360||value[1]<5||value[1]>100||value[2]<.2f||value[2]>2.f||!settings.Valid()){emitErr("follow_args");return;}
      if(const char*error=bridge->Recon(value[0],settings,value[1],value[2])){emitErr(error);return;}
      emit("OK,QUEUED");return;
    }
    if(verb=="FOLLOW_RECON"){
      if(f.size()!=6){emitErr("follow_args");return;}
      char*end=nullptr;const float heading=strtof(f[3].c_str(),&end);
      if(f[3].empty()||*end||!std::isfinite(heading)||heading<0||heading>=360){emitErr("follow_args");return;}
      FollowSettings settings;settings.speed=strtof(f[4].c_str(),&end);
      if(f[4].empty()||*end){emitErr("follow_args");return;}
      settings.heightFraction=strtof(f[5].c_str(),&end);
      if(f[5].empty()||*end||!settings.Valid()){emitErr("follow_args");return;}
      if(const char*error=bridge->Recon(heading,settings)){emitErr(error);return;}
      emit("OK,QUEUED");return;
    }
    if(verb=="FOLLOW_START"){
      if(f.size()!=3 && f.size()!=4 && f.size()!=7){emitErr("follow_args");return;}
      auto nonNegInt=[](const std::string&s,uint64_t&out){if(s.empty()||s.size()>19)return false;out=0;for(char c:s){if(c<'0'||c>'9')return false;const auto n=out*10+(c-'0');if(n<out)return false;out=n;}return true;};
      uint64_t epoch=0,id=0,lockedId=0;char*end=nullptr;FollowSettings settings;
      if(f.size()==4){
        if(!nonNegInt(f[3],id)){emitErr("follow_args");return;}
      }else if(f.size()==7){
        if(!nonNegInt(f[3],epoch)||!nonNegInt(f[4],id)){emitErr("follow_args");return;}
        settings.speed=strtof(f[5].c_str(),&end);if(f[5].empty()||*end){emitErr("follow_args");return;}
        settings.heightFraction=strtof(f[6].c_str(),&end);if(f[6].empty()||*end||!settings.Valid()){emitErr("follow_args");return;}
      }
      if(const char*error=bridge->Start(epoch,id,settings,&lockedId)){emitErr(error);return;}
      emit("OK,QUEUED,"+std::to_string(lockedId));return;
    }
    if(f.size()!=3){emitErr("follow_args");return;}
    if(verb=="FOLLOW_DETECT"){
      if(flight_->IsTrackRunning()){emitErr("busy");return;}
      bridge->Enable(true);emit("OK,QUEUED");return;
    }
    if(verb=="FOLLOW_DETECT_STOP"){bridge->Enable(false);emit("OK,QUEUED");return;}
    if(verb=="FOLLOW_STOP"){if(!flight_->RequestVisualFollowStop()){emitErr("stop_pending");return;}emit("OK,QUEUED");return;}
    if(verb=="FOLLOW_PING"){flight_->KeepVisualFollowAlive();emit("OK");return;}
    emit("OK,"+bridge->Status());return;
  }
  // 找箱拍照全流程: BOX_START,<航向>,<上限米>,<速度> / BOX_STAT / BOX_STOP
  // BOX_START_V3 追加 <类别>,<confirm 0|1>; confirm=1 时 FOUND 后 WAIT_CONFIRM 悬停,
  // 操作员 BOX_GO 放行才接近拍照。BOX_STAT 顺带续租(3.5s 租约), 网页 1s 轮询即可保活; 终态后网页应调 BOX_STOP。
  if(verb=="BOX_START" || verb=="BOX_START_V2" || verb=="BOX_START_V3" || verb=="BOX_GO" || verb=="BOX_STAT" || verb=="BOX_STOP" || verb=="BOX_PAUSE" || verb=="BOX_RESUME"){
    auto*bridge=followBridge_.load();
    if(!bridge){emitErr("vision_unavailable");return;}
    if(verb=="BOX_START" || verb=="BOX_START_V2" || verb=="BOX_START_V3"){
      if(f.size()!=(verb=="BOX_START_V3"?8u:verb=="BOX_START_V2"?7u:6u)){emitErr("box_args");return;}
      char*end=nullptr;BoxSearchSettings settings;
      settings.heading=strtof(f[3].c_str(),&end);
      if(f[3].empty()||*end){emitErr("box_args");return;}
      settings.limitM=strtof(f[4].c_str(),&end);
      if(f[4].empty()||*end){emitErr("box_args");return;}
      settings.speed=strtof(f[5].c_str(),&end);
      if(f[5].empty()||*end||!settings.Valid()){emitErr("box_args");return;}
      if(verb=="BOX_START_V2"||verb=="BOX_START_V3"){
        char*classEnd=nullptr;long klass=strtol(f[6].c_str(),&classEnd,10);
        if(f[6].empty()||*classEnd||klass<0||klass>=80){emitErr("target_class");return;}
        settings.targetClass=static_cast<int>(klass);
      }
      if(verb=="BOX_START_V3"){
        if(f[7]!="0"&&f[7]!="1"){emitErr("box_args");return;}
        settings.waitConfirm=(f[7]=="1");
      }
      if(const char*error=bridge->BoxSearch(settings)){emitErr(error);return;}
      emit("OK,QUEUED");return;
    }
    if(f.size()!=3){emitErr("box_args");return;}
    if(verb=="BOX_GO"){if(const char*error=bridge->BoxGo()){emitErr(error);return;}emit("OK,QUEUED");return;}
    if(verb=="BOX_PAUSE"){if(const char*error=bridge->BoxPause()){emitErr(error);return;}emit("OK,QUEUED");return;}
    if(verb=="BOX_RESUME"){if(const char*error=bridge->BoxResume()){emitErr(error);return;}emit("OK,QUEUED");return;}
    if(verb=="BOX_STOP"){bridge->BoxStop();emit("OK,QUEUED");return;}
    flight_->KeepBoxSearchAlive();
    emit("OK,BOX,"+bridge->BoxStatus());return;
  }

  char buf[768];

  // HELLO 只用于探测服务端是否已升级, 不依赖 track_/flight_, 最先处理
  if (verb == "HELLO") {
    emit("OK,1");
    return;
  }
  if (verb == "CANCEL_BRAKE") {
    if (f.size() != 3) { emitErr("badcmd"); return; }
    if (!vehicle_ || !vehicle_->IsFlightCtrlReady()) { emitErr("flightctrl"); return; }
    if (vehicle_->CancelEmergencyBrake(/*force=*/true) != 0) { emitErr("brake_cancel_failed"); return; }
    emit("OK");
    return;
  }
  if (verb == "WIDGET_LATEST") {
    if (!flight_) {
      emitErr("flightctrl");
      return;
    }
    if (f.size() != 4) {
      emitErr("badcmd");
      return;
    }
    FlightCmd action;
    if (f[3] == "TAKEOFF")
      action = FlightCmd::TAKEOFF;
    else if (f[3] == "LANDING")
      action = FlightCmd::LANDING;
    else if (f[3] == "FLY_TO_TARGET")
      action = FlightCmd::FLY_TO_TARGET;
    else if (f[3] == "MOVE_FORWARD")
      action = FlightCmd::MOVE_FORWARD;
    else if (f[3] == "MOVE_BACKWARD")
      action = FlightCmd::MOVE_BACKWARD;
    else if (f[3] == "MOVE_LEFT")
      action = FlightCmd::MOVE_LEFT;
    else if (f[3] == "MOVE_RIGHT")
      action = FlightCmd::MOVE_RIGHT;
    else if (f[3] == "GO_HOME")
      action = FlightCmd::GO_HOME;
    else if (f[3] == "GO_HOME_RTK")
      action = FlightCmd::GO_HOME_RTK;
    else {
      emitErr("badcmd");
      return;
    }
    bool ignored = false;
    if (!flight_->PostCmd(action, &ignored)) {
      emitErr("stop_pending");
      return;
    }
    emit(ignored ? "OK,IGNORED,already_airborne" : "OK,QUEUED");
    return;
  }
  if (verb == "VOICE" || verb == "VOICE_LATEST") {
    const bool latest = (verb == "VOICE_LATEST");
    if (!flight_) {
      emitErr("flightctrl");
      return;
    }
    VoiceFlightStatus status;
    if (f.size() == 4 && f[3] == "STATUS") {
      status = flight_->GetVoiceFlightStatus();
    } else {
      if ((f.size() != 5 && f.size() != 6) || f[4].size() != 32 ||
          f[4].find_first_not_of("0123456789abcdef") != std::string::npos) {
        emitErr("badrequest");
        return;
      }
      FlightCmd action;
      if (f[3] == "PREPARE")
        action = FlightCmd::VOICE_PREPARE;
      else if (f[3] == "ASCEND")
        action = FlightCmd::VOICE_ASCEND;
      else if (f[3] == "DEPART")
        action = FlightCmd::VOICE_DEPART;
      else if (f[3] == "FORM_FRONT")
        action = FlightCmd::VOICE_FORM_FRONT;
      else if (f[3] == "FORM_VERTICAL")
        action = FlightCmd::VOICE_FORM_VERTICAL;
      else if (f[3] == "FORM_ORIGIN" || f[3] == "RETURN_ORIGIN" || f[3] == "ORIGIN")
        action = FlightCmd::VOICE_FORM_ORIGIN;
      else if (f[3] == "STOP")
        action = FlightCmd::VOICE_STOP;
      else {
        emitErr("badcmd");
        return;
      }
      const bool formation = action == FlightCmd::VOICE_FORM_FRONT ||
          action == FlightCmd::VOICE_FORM_VERTICAL || action == FlightCmd::VOICE_FORM_ORIGIN;
      int role = 0;
      if (action == FlightCmd::VOICE_DEPART) {
        if (f.size() != 6 || f[5].size() != 1 || f[5][0] < '1' || f[5][0] > '3') {
          emitErr("formation_role");
          return;
        }
        role = f[5][0]-'0';
      } else if (formation) {
        if (f.size() == 6) {
          if (f[5].size() != 1 || f[5][0] < '1' || f[5][0] > '3') {
            emitErr("formation_role");
            return;
          }
          role = f[5][0]-'0';
        } else if (f.size() != 5) {
          emitErr("formation_role");
          return;
        }
      } else if (f.size() != 5) {
        emitErr("badrequest");
        return;
      }
      if (const char *error =
              flight_->RequestVoiceFlight(action, f[4], status, latest, role)) {
        emitErr(error);
        return;
      }
    }
    emit(std::string(latest ? "OK,VOICE2," : "OK,VOICE1,") +
         FlightController::VoiceStageName(status.stage) + "," +
         (status.request.empty() ? "-" : status.request) + "," + status.detail);
    return;
  }
  if (!track_ || !flight_) {
    emitErr("nostore");
    return;
  }

  // Batch point pages into one queued payload; UTF-8/newline framing is unchanged.
  auto emitPoints=[&](const std::string &name,const std::vector<S_TrackPoint> &points,int offset,int count,const std::string &fingerprint,bool dirty=false) {
    std::string reply;
    auto line=[&](const std::string &value) {reply+="TRK,"+rid+","+value+"\n";};
    snprintf(buf,sizeof(buf),"GETOK,%s,%u,%d,%d,%s,%d",TrackStore::EncodeName(name).c_str(),(unsigned)points.size(),offset,count,fingerprint.c_str(),dirty?1:0);
    const char *heightRef=points.empty()?"unknown":
      points.front().heightReference==TrackHeightReference::AppReported?"app_fused":
      points.front().heightReference==TrackHeightReference::Simulator?"simulator":
      points.front().heightReference==TrackHeightReference::RtkNative?"rtk_native":
      points.front().heightReference==TrackHeightReference::SeaLevel?"msl":
      points.front().heightReference==TrackHeightReference::RelativeOnly?"relative":"legacy";
    line(std::string(buf)+",ALTREF1,"+heightRef);
    for(int i=offset;i<offset+count;++i) {
      const auto &v=points[i];
      snprintf(buf,sizeof(buf),"PT,%u,%.9f,%.9f,%.3f,%.3f,%.2f,%.2f,%.2f,%u,%u,%lld",
        v.idx,v.lat,v.lon,(double)v.relH,v.absoluteHeight,(double)v.gPitch,(double)v.gYaw,
        (double)v.dYaw,v.rtkSol,v.takePhoto?1u:0u,(long long)v.tsMs);
      char action[192];snprintf(action,sizeof(action),",ACT1,%.3f,%u,%.3f,%u,%u,%.2f,%.2f,%.2f",(double)v.dwellS,(unsigned)v.yawAct,(double)v.speed,(unsigned)v.gYawAct,(unsigned)v.gRollAct,(double)v.dYaw,(double)v.gYaw,(double)v.gRoll);
      line(std::string(buf)+action);
    }
    line("GETEND");QueueResponse(reply);
  };
  if (verb == "RTK") {
    uint8_t sol = 0, net = 0;
    bool fixed = false;
    uint16_t sat = 0;
    flight_->QueryRtkStatus(sol, fixed, sat, net);
    snprintf(buf, sizeof(buf), "OK,%u,%d,%u,%u", (unsigned)sol, fixed ? 1 : 0,
             (unsigned)sat, (unsigned)net);
    emit(buf);
    return;
  }

  if (verb == "TRACK_CAPS") { emit("OK,5,photo_flags,ground_home_roles,ground_home_absolute_v1,live_trace,rtk_snapshot,load_session,gps_policy_prepare,route_settings_v2,photo_run_id,track_stop,heading_forward,photo_gimbal_v3,photo_resume_v1,visual_follow_v1,person_follow_v1,voice_recon_v1,voice_recon_sweep_v2,voice_recon_bearing_v3,fleet_fixed_reference_v1,target_observation_coco80_v1,camera_target_range_read_v1,observation_framing_v1,box_search_photo_v1,target_search_photo_v2,person_search_follow_v2,vision_task_settings_v3,box_confirm_v1,box_pause_v1,rtk_float_v1,sol_sanitize_v1,stat_ellipsoid_v1,ud_fleet_admit_v1,track_rtk_status_v1,sea_level_height_v1,rtk_absolute_track_v1,rtk_simulator_track_v1,app_position_track_v1,track_actions_v5,formation_gimbal_snapshot_v1,motion_sequence_v1"+std::string(followBridge_.load()&&followBridge_.load()->ManualAvailable()?",manual_region_v1":"")); return; }
  if (verb == "LOAD_SESSION") {
    if(f.size()!=4){emitErr("badcmd");return;}
    if(flight_->IsTrackRunning()){emitErr("busy");return;}
    const int result=track_->LoadSession(TrackStore::DecodeName(f[3]));
    if(result){emitErr(result==-2?"notfound":"corrupt");return;}
    emit("OK,"+std::to_string(track_->SessionPointCount())+","+track_->SessionFingerprint());return;
  }
  if (verb == "TRACE") {
    if(f.size()!=6){emitErr("badcmd");return;}
    char *end=nullptr;const auto offset=strtoul(f[4].c_str(),&end,10);
    if(f[4].empty() || *end || f[4][0]=='-' || offset>36000){emitErr("badidx");return;}
    const auto count=strtoul(f[5].c_str(),&end,10);
    if(f[5].empty() || *end || count<1 || count>128){emitErr("badidx");return;}
    auto page=flight_->ReadTrackTrace(f[3],offset,count);
    if(page.runId=="changed"){emitErr("trace_changed");return;}
    if(page.runId=="bad_offset"){emitErr("badidx");return;}
    if(page.finished) flight_->PersistTrackTrace();
    std::string reply;
    auto line=[&](const std::string &value){reply+="TRK,"+rid+","+value+"\n";};
    snprintf(buf,sizeof(buf),"TRACEOK,%s,%s,%s,%u,%u,%u,%d,%d,%s,%s",
      page.runId.c_str(),TrackStore::EncodeName(page.name).c_str(),page.fingerprint.c_str(),
      page.offset,(unsigned)page.points.size(),page.total,page.finished?1:0,page.truncated?1:0,
      page.state.c_str(),page.detail.c_str());line(buf);
    for(const auto &v:page.points) {
      snprintf(buf,sizeof(buf),"TP,%u,%lld,%.9f,%.9f,%.3f,%.3f,%.2f,%u,%s,%d",
        v.sequence,(long long)v.elapsedMs,v.lat,v.lon,v.relativeHeight,v.altitude,v.yaw,
        v.rtkSolution,v.phase.c_str(),v.target);line(buf);
    }
    line("TRACEEND");QueueResponse(reply);return;
  }
  if (verb == "SESSION") {
    auto points=track_->SessionPoints();
    if (f.size()>4) { emitErr("badcmd"); return; }
    char *end=nullptr;
    long parsed=f.size()==4 ? strtol(f[3].c_str(),&end,10) : 0;
    if ((f.size()==4 && (f[3].empty() || *end)) || parsed<0 || parsed>(long)points.size()) { emitErr("badidx"); return; }
    const int off=static_cast<int>(parsed);
    int count=std::min(20,std::max(0,static_cast<int>(points.size())-off));
    emitPoints(track_->SessionName(),points,off,count,track_->SessionFingerprint(),track_->SessionDirty());return;
  }
  if (verb == "PHOTO_FLAG") {
    if (f.size()!=6 || (f[5]!="0" && f[5]!="1")) { emitErr("badcmd"); return; }
    char *end=nullptr; long idx=strtol(f[3].c_str(),&end,10);
    if (f[3].empty() || *end || idx<1 || idx>200) { emitErr("badidx"); return; }
    long long stamp=strtoll(f[4].c_str(),&end,10);
    if (f[4].empty() || *end || stamp<=0) { emitErr("badrequest"); return; }
    if (flight_->IsTrackRunning()) { emitErr("busy"); return; }
    int r=track_->SetSessionPhoto(idx,stamp,f[5]=="1");
    if (r) emitErr(r==-2 ? "stale_point" : "badidx");
    else { snprintf(buf,sizeof(buf),"OK,%ld,%s,%s",idx,f[5].c_str(),track_->SessionFingerprint().c_str()); emit(buf); }
    return;
  }
  auto parseSettings=[&](size_t at,TrackFlightSettings &settings)->bool {
    if(f.size()!=at+5)return false;
    float *values[]={&settings.horizontal,&settings.up,&settings.down,&settings.rtkTolerance,&settings.gpsTolerance};
    for(size_t i=0;i<5;++i){char *end=nullptr;*values[i]=strtof(f[at+i].c_str(),&end);
      if(f[at+i].empty() || *end || !std::isfinite(*values[i]))return false;}
    return settings.Valid();
  };
  if(verb=="TRACK_STOP") {
    if(f.size()!=3){emitErr("badcmd");return;}
    if(!flight_->IsTrackRunning()) {
      S_TrackRunStatus st;flight_->GetTrackStatus(st);
      if(st.mission.controlReleased){emit("OK,IDLE");return;}
    }
    if(!flight_->RequestTrackStop())emitErr("stop_pending");else emit("OK,QUEUED");
    return;
  }
  if (verb == "TRACK_RETURN") {
    TrackFlightSettings settings;
    if(f.size()!=9 || f[3].size()!=1 || f[3][0]<'1' || f[3][0]>'3' || !parseSettings(4,settings)){emitErr("badsettings");return;}
    const int aircraft=f[3][0]-'0';
    if (const char *error=flight_->RequestTrackReturn(aircraft,settings)) emitErr(error);
    else emit("OK,QUEUED,"+std::to_string(aircraft)+","+std::to_string(aircraft*10)+",GROUND");
    return;
  }
  if (verb == "BEGIN" || verb == "CLEAR") {
    track_->BeginSession();
    snprintf(buf, sizeof(buf), "OK,%d", track_->SessionPointCount());
    emit(buf);
    return;
  }

  // ==== 外部喂航迹(网页编排): PUT / PTP / PTE 三段式 ====
  // PUT,<name>,<total>       开导入缓冲(同名检查在 PTE 落盘时做)
  // PTP,<name>,<seq>,<lat>,<lon>,<relH>,<gPitch>  逐点喂入(1-based)
  // PTE,<name>[,FORCE]       校验完整性并落盘为导入航迹
  // 与机上采集会话完全独立, 不影响 BEGIN/CAPTURE/SAVE。
  // 状态只在命令处理线程读写; MOP 与网络两路并发时由静态互斥保护。
  if (verb == "PUT" || verb == "PTP" || verb == "PTE" || verb=="PUT_RTK" || verb=="PTP_RTK" || verb=="PTE_RTK") {
    const bool absolute=verb=="PUT_RTK" || verb=="PTP_RTK" || verb=="PTE_RTK";
    // 导入只写航迹文件: 能读取 RTK 状态就允许保存，解 0/GPS/Float/FIX 均可。
    // 不使用负载网络 RTK 回调作为连接判据: 遥控器/D-RTK 源可能没有该回调。
    // 执行由 PreCheckTrackRun/TrackMission 检查连接状态、位置与海拔/相对高度。
    uint8_t uploadRtkSolution = 0;
    if (!absolute && (!vehicle_ || vehicle_->QueryRtkSolution(uploadRtkSolution) != 0)) {
      MAICRO_WARN("TRACK_UPLOAD_BLOCKED verb=%s reason=rtk_status_unavailable",
                  verb.c_str());
      emitErr("rtk_status_unavailable");
      return;
    }
    if (verb == "PUT")
      MAICRO_INFO("TRACK_UPLOAD_RTK_STATUS_V1 solution=%u storage_only=1",
                  uploadRtkSolution);
    static std::mutex s_putMutex;
    static std::string s_putName;
    static int s_putTotal = 0;
    static bool s_putRtk=false,s_putSimulator=false,s_putApp=false;
    static std::vector<S_TrackPoint> s_putPts;
    std::lock_guard<std::mutex> plk(s_putMutex);
    if (verb == "PUT" || verb=="PUT_RTK") {
      if (f.size() < 5) { emitErr("badcmd"); return; }
      std::string name = TrackStore::DecodeName(f[3]);
      int total = atoi(f[4].c_str());
      if (!TrackStore::IsValidName(name)) { emitErr("badname"); return; }
      if (total < 1 || (size_t)total > TrackStore::kMaxPoints) {
        emitErr("range"); return;
      }
      if(absolute && (f.size()>6 || (f.size()==6 && f[5]!="SIM" && f[5]!="APP"))){emitErr("badcmd");return;}
      s_putName = name;s_putRtk=absolute;s_putSimulator=absolute && f.size()>5 && f[5]=="SIM";s_putApp=absolute && f.size()>5 && f[5]=="APP";
      s_putTotal = total;
      s_putPts.clear();
      s_putPts.reserve((size_t)total);
      snprintf(buf, sizeof(buf), "OK,%d", total);
      emit(buf);
      return;
    }
    if(!s_putName.empty() && s_putRtk!=absolute){emitErr("height_reference");return;}
    if (verb == "PTP" || verb=="PTP_RTK") {
      if (f.size() < 9) { emitErr("badcmd"); return; }
      std::string name = TrackStore::DecodeName(f[3]);
      if (s_putName.empty() || name != s_putName) { emitErr("noput"); return; }
      int seq = atoi(f[4].c_str());
      if (seq != (int)s_putPts.size() + 1 || seq > s_putTotal) {
        emitErr("seq"); return;
      }
      if(absolute) {
        for(size_t k=4;k<=8;++k) {
          char *end=nullptr;const auto value=strtod(f[k].c_str(),&end);
          if(f[k].empty() || end==f[k].c_str() || *end || !std::isfinite(value)){emitErr("point");return;}
        }
      }
      if(absolute) {
        if(f.size()>15){emitErr("badcmd");return;}
        for(size_t k=9;k<f.size();++k){
          if(f[k].empty() || ((k==10||k==13||k==14)&&f[k]=="-"))continue;
          char *end=nullptr;const double value=strtod(f[k].c_str(),&end);
          if(end==f[k].c_str()||*end||!std::isfinite(value)){emitErr("point");return;}
        }
      }
      S_TrackPoint p{};
      p.lat = atof(f[5].c_str());
      p.lon = atof(f[6].c_str());
      if(absolute) {
        p.absoluteHeight=atof(f[7].c_str());p.relH=0;p.heightReference=TrackHeightReference::RtkNative;
      } else p.relH = (float)atof(f[7].c_str());
      p.gPitch = (float)atof(f[8].c_str());
      // 可选到位动作(v14): f[9]=停留秒, f[10]=机头朝向(空/-=不转), f[11]=拍照0/1
      if (f.size() > 9 && !f[9].empty()) {
        p.dwellS = (float)atof(f[9].c_str());
        if (!(p.dwellS >= 0.0f && p.dwellS <= 600.0f)) { emitErr("point"); return; }
      }
      if (f.size() > 10 && !f[10].empty() && f[10] != "-") {
        p.dYaw = (float)atof(f[10].c_str());
        if (!(p.dYaw >= -360.0f && p.dYaw <= 720.0f)) { emitErr("point"); return; }
        p.yawAct = 1;
      }
      if (f.size() > 11 && f[11] == "1") {p.photo = 1;p.takePhoto = true;}
      // 可选飞行规格(v16): f[12]=飞往该点速度 m/s (空/0=用全局配置, 限 1~15)
      if (f.size() > 12 && !f[12].empty()) {
        p.speed = (float)atof(f[12].c_str());
        if (!(p.speed >= 0.0f && p.speed <= 15.0f)) { emitErr("point"); return; }
      }
      // f[13]=云台偏航(空/-=不动), f[14]=云台横滚(空/-=不动)
      if (f.size() > 13 && !f[13].empty() && f[13] != "-") {
        p.gYaw = (float)atof(f[13].c_str());
        if (!(p.gYaw >= -180.0f && p.gYaw <= 180.0f)) { emitErr("point"); return; }
        p.gYawAct = 1;
      }
      if (f.size() > 14 && !f[14].empty() && f[14] != "-") {
        p.gRoll = (float)atof(f[14].c_str());
        if (!(p.gRoll >= -45.0f && p.gRoll <= 45.0f)) { emitErr("point"); return; }
        p.gRollAct = 1;
      }
      // 合理性预检(与存储导入同一套闸), 坏点当场拒绝而不是攒到最后
      if (!(fabs(p.lat) <= 90.0 && fabs(p.lon) <= 180.0) ||
          (fabs(p.lat) < 1e-6 && fabs(p.lon) < 1e-6) ||
          (absolute ? (!std::isfinite(p.absoluteHeight) || p.absoluteHeight < -1000 || p.absoluteHeight > 12000) : !(p.relH >= 1.0f && p.relH <= 500.0f)) ||
          p.gPitch < -180.0f || p.gPitch > 180.0f) {
        emitErr("point"); return;
      }
      s_putPts.push_back(p);
      snprintf(buf, sizeof(buf), "OK,%d", seq);
      emit(buf);
      return;
    }
    // PTE
    if (f.size() < 4) { emitErr("badcmd"); return; }
    std::string name = TrackStore::DecodeName(f[3]);
    if (s_putName.empty() || name != s_putName) { emitErr("noput"); return; }
    if ((int)s_putPts.size() != s_putTotal) { emitErr("incomplete"); return; }
    bool force = (f.size() >= 5 && f[4] == "FORCE");
    int r = absolute ? track_->ImportRtkTrack(name,s_putPts,force,s_putSimulator,s_putApp):track_->ImportTrack(name, s_putPts, force);
    s_putName.clear();
    s_putTotal = 0;
    s_putPts.clear();
    if (r == 0) {
      emit("OK,IMPORTED");
    } else if (r == -1) {
      emitErr("badname");
    } else if (r == -3) {
      emitErr("exists");
    } else if (r == -6) {
      emitErr("point");
    } else {
      emitErr("io");
    }
    return;
  }

  if (verb == "CAPTURE") {
    S_TrackPoint pt{}; // 值初始化, 全零
    const char *errTok = "pos";
    if (flight_->RecordTrackPoint(pt, &errTok) != 0) {
      emitErr(errTok);
      return;
    }
    snprintf(buf,sizeof(buf),"OK,%u,%.9f,%.9f,%.3f,%.2f,%u,%.3f,%.2f,%.2f,%lld,%u,%s",
      pt.idx,pt.lat,pt.lon,(double)pt.relH,(double)pt.gPitch,pt.rtkSol,pt.absoluteHeight,
      (double)pt.gYaw,(double)pt.dYaw,(long long)pt.tsMs,pt.satNum,track_->SessionFingerprint().c_str());
    emit(buf);
    return;
  }

  if (verb == "SAVE") {
    if (f.size() < 4) {
      emitErr("badname");
      return;
    }
    std::string name = TrackStore::DecodeName(f[3]);
    bool force = (f.size() >= 5 && f[4] == "FORCE");
    int r = track_->SaveTrack(name, force);
    if (r == 0) {
      snprintf(buf, sizeof(buf), "OK,%d", track_->SessionPointCount());
      emit(buf);
    } else if (r == -1) {
      emitErr("badname");
    } else if (r == -2) {
      emitErr("empty");
    } else if (r == -3) {
      emitErr("exists");
    } else {
      emitErr("io");
    }
    return;
  }

  if (verb == "LIST") {
    int off = (f.size() > 3) ? atoi(f[3].c_str()) : 0;
    int cnt = (f.size() > 4) ? atoi(f[4].c_str()) : 20;
    if (off < 0)
      off = 0;
    if (cnt <= 0 || cnt > 20)
      cnt = 20; // 每页上限 20, 保证单行不超长
    std::vector<S_TrackItem> items;
    if (track_->ListTracks(items) != 0) {
      emitErr("io");
      return;
    }
    int total = (int)items.size();
    int ret = 0;
    for (int i = off; i < total && i < off + cnt; ++i)
      ret++;
    snprintf(buf, sizeof(buf), "LISTOK,%d,%d,%d", total, off, ret);
    emit(buf);
    for (int i = off; i < total && i < off + cnt; ++i) {
      snprintf(buf, sizeof(buf), "ITEM,%s,%d,%lld",
               TrackStore::EncodeName(items[i].name).c_str(),
               items[i].pointCount, (long long)items[i].createdAt);
      emit(buf);
    }
    emit("LISTEND");
    return;
  }

  if (verb == "GET") {
    if (f.size() < 4) {
      emitErr("badname");
      return;
    }
    std::string name = TrackStore::DecodeName(f[3]);
    int off = (f.size() > 4) ? atoi(f[4].c_str()) : 0;
    int cnt = (f.size() > 5) ? atoi(f[5].c_str()) : 20;
    if (off < 0)
      off = 0;
    if (cnt <= 0 || cnt > 20)
      cnt = 20;
    S_Track t;
    int lr = track_->LoadTrack(name, t);
    if (lr == -2) {
      emitErr("notfound");
      return;
    }
    if (lr != 0) {
      emitErr("corrupt"); // 校验和/字段损坏, 绝不返回部分数据
      return;
    }
    int total = (int)t.pts.size();
    int ret = 0;
    for (int i = off; i < total && i < off + cnt; ++i)
      ret++;
    emitPoints(t.name,t.pts,off,ret,TrackStore::Fingerprint(t));
    return;
  }

  if (verb == "DEL") {
    if (f.size() < 4) {
      emitErr("badname");
      return;
    }
    std::string name = TrackStore::DecodeName(f[3]);
    if (flight_->IsTrackRunning()) {
      emitErr("busy"); // 执行中不允许删除正在跑的航迹
      return;
    }
    int r = track_->DeleteTrack(name);
    if (r == 0) {
      emit("OK,1");
    } else if (r == -2) {
      emitErr("notfound");
    } else if (r == -1) {
      emitErr("badname");
    } else {
      emitErr("io");
    }
    return;
  }

  if (verb == "EXEC" || verb=="EXEC_V2" || verb=="EXEC_RTK") {
    if (f.size() < 4) {
      emitErr("badname");
      return;
    }
    // 默认 2m/s(原0.3过慢, 10m航迹要飞半分钟); 点速度/EXEC_V2 仍可覆盖。
    TrackFlightSettings settings;float speed=2.0f;
    if(verb=="EXEC_V2") {
      if(!parseSettings(5,settings)){emitErr("badsettings");return;}
      speed=settings.horizontal;
    }
    if((verb=="EXEC" || verb=="EXEC_RTK") && (f.size()>7 || (f.size()==7 && (f[6].size()!=18 || f[6].compare(0,10,"MOTION_V1:")!=0)))){emitErr("badcmd");return;}
    if((verb=="EXEC" || verb=="EXEC_RTK") && f.size()>=6) {
      char *end=nullptr;speed=strtof(f[5].c_str(),&end);
      if(f[5].empty() || *end || !std::isfinite(speed) || speed<0.3f || speed>3.0f){emitErr("badspeed");return;}
    }
    settings.motionSequence=(verb=="EXEC" || verb=="EXEC_RTK") && f.size()==7;
    if(settings.motionSequence)settings.motionFingerprint=f[6].substr(10);
    std::string name = TrackStore::DecodeName(f[3]);
    if(settings.motionSequence) {
      S_Track checked;
      if(track_->LoadTrack(name,checked) || (!MotionSequenceValid(checked,f.size()>4?atoi(f[4].c_str()):0) || TrackStore::Fingerprint(checked)!=settings.motionFingerprint)){emitErr("motion_track_required");return;}
    }
    if(verb=="EXEC_RTK") {
      S_Track checked;
      if(track_->LoadTrack(name,checked) || checked.pts.empty() ||
         std::any_of(checked.pts.begin(),checked.pts.end(),[](const S_TrackPoint &p){return p.heightReference!=TrackHeightReference::RtkNative && p.heightReference!=TrackHeightReference::Simulator;})) {
        emitErr("rtk_track_required");return;
      }
    }
    int startIdx = (f.size() > 4) ? atoi(f[4].c_str()) : 0; // <=0 自动取最近点
    S_TrackRunPlan plan;
    const char *errTok = "notfound";
    if (flight_->PreCheckTrackRun(name, startIdx, plan, &errTok) != 0) {
      emitErr(errTok);
      return;
    }
    flight_->PersistTrackTrace();
    if(verb=="EXEC" || verb=="EXEC_RTK")settings.horizontal=speed;
    if (!flight_->RequestTrackRun(plan.name, plan.startIdx,settings)) { emitErr("stop_pending"); return; }
    snprintf(buf,sizeof(buf),"OK,%d,%d,%.1f,%.3f,%.3f,%.3f,%.3f,%.3f",plan.startIdx,plan.total,
      plan.nearestDist,(double)speed,(double)settings.up,(double)settings.down,
      (double)settings.rtkTolerance,(double)settings.gpsTolerance);
    emit(buf);
    return;
  }

  if (verb == "ABORT") {
    if (!flight_->IsTrackRunning()) {
      emit("OK,0,idle");
      return;
    }
    flight_->AbortTrack("user");
    S_TrackRunStatus st;
    flight_->GetTrackStatus(st);
    snprintf(buf, sizeof(buf), "OK,%d,user", st.curIdx);
    emit(buf);
    return;
  }

  if (verb == "STAT") {
    S_TrackRunStatus st;
    flight_->GetTrackStatus(st);
    const auto &nav=st.navigation;const auto &v=nav.frame;
    snprintf(buf,sizeof(buf),"OK,%s,%s,%d,%d,%u,%s,%d,%d,%d,%u,%u,%d,%.3f,%.9f,%.9f,%.3f,%.2f,%u,%u,%u,%u,%u,%.3f,%s",
      TrackStateName(st.state),TrackStore::EncodeName(st.name).c_str(),st.curIdx,st.total,st.rtkSol,
      st.detail.c_str(),st.returnReady?1:0,nav.telemetryFresh?1:0,v.rtkSolutionFresh?1:0,
      v.position.satelliteNum,(unsigned)v.status,nav.relativeHeightValid?1:0,(double)nav.relativeHeight,
      // f[18] 保留旧版 POSITION_FUSED 含义；海拔及同帧相对高度在 ALTMSL1 扩展回传。
      v.position.latitude,v.position.longitude,(double)v.position.altitude,(double)v.yawDeg,v.displayMode,
      v.rtkAgeMs,v.positionAgeMs,v.attitudeAgeMs,nav.networkState,(double)st.replaySpeed,st.runId.c_str());
    const auto &m=st.mission;const auto &settings=m.settings;
    char more[384];
    snprintf(more,sizeof(more),",%.3f,%.3f,%.3f,%.3f,%d,%.9f,%.9f,%.3f,%.3f,%.3f,%d,%d,%.3f,%.3f",
      (double)settings.up,(double)settings.down,(double)settings.rtkTolerance,(double)settings.gpsTolerance,
      m.targetValid?1:0,m.targetLat,m.targetLon,m.targetRelativeHeight,m.distance,m.heightError,
      m.controlReleased?1:0,v.velocityFresh?1:0,(double)v.groundSpeed,(double)v.verticalSpeed);
    char gimbal[160];snprintf(gimbal,sizeof(gimbal),",GIMBAL1,%d,%.3f,%.3f,%.3f,%u",v.gimbalValid?1:0,(double)v.gimbalPitch,(double)v.gimbalRoll,(double)v.gimbalYaw,v.gimbalAgeMs);
    const std::string motion=",MOTION1,"+std::to_string(m.motionSequence?1:0)+","+std::to_string(m.motionCompleted)+","+std::to_string(m.total);
    emit(std::string(buf)+more+motion+gimbal+",TRKPOL1,status"+SeaLevelFields(v,nav.relativeHeightValid,nav.relativeHeight)+RtkAbsoluteFields(v)+AttitudeFields(v)+","+FleetNavigation(v,nav.relativeHeightValid,nav.relativeHeight));
    static std::atomic<int64_t> lastDiagnostic{0};
    const auto now=std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
    auto previous=lastDiagnostic.load();
    if(now-previous>2000 && lastDiagnostic.compare_exchange_strong(previous,now)) flight_->ReadTrackNavigation(true);
    return;
  }

  emitErr("unknown");
}

// ==================== 分片升级 ====================
namespace {

// Base64 解码(忽略非法字符与填充); 分片内容只来自 App 侧标准 Base64
bool B64Decode(const std::string &in, std::vector<uint8_t> *out) {
  out->clear();
  out->reserve(in.size() * 3 / 4 + 3);
  int val = 0;
  int bits = -8;
  for (char ch : in) {
    int d;
    if (ch >= 'A' && ch <= 'Z')
      d = ch - 'A';
    else if (ch >= 'a' && ch <= 'z')
      d = ch - 'a' + 26;
    else if (ch >= '0' && ch <= '9')
      d = ch - '0' + 52;
    else if (ch == '+')
      d = 62;
    else if (ch == '/')
      d = 63;
    else
      continue; // '=' 或空白
    val = (val << 6) + d;
    bits += 6;
    if (bits >= 0) {
      out->push_back((uint8_t)((val >> bits) & 0xFF));
      bits -= 8;
    }
  }
  return !out->empty();
}

std::string ToLowerHex(std::string s) {
  for (auto &c : s) {
    if (c >= 'A' && c <= 'F')
      c = (char)(c - 'A' + 'a');
  }
  return s;
}

} // namespace

/// 关闭升级暂存文件: 先 fsync 再 close, 保证已收分片落盘。幂等。
void MopCommandServer::CloseUpgradeFile() {
  if (upgFd_ >= 0) {
    fsync(upgFd_);
    close(upgFd_);
    upgFd_ = -1;
  }
}

/**
 * 处理分片自升级命令族。
 *   UPG,INFO           查询当前程序 md5 与大小
 *   UPG,BEGIN,size,md5,chunk  开暂存文件, 记录期望校验值与分片位图
 *   UPG,DATA,seq,<hex> 写入指定分片(按位图去重, 支持乱序与重传)
 *   UPG,END            校验完整文件 MD5, 通过则落成 pending, 下次启动生效
 *   UPG,ABORT          丢弃暂存
 * 只有 MD5 完全一致才落 pending, 避免半截文件把程序弄坏。
 */
void MopCommandServer::HandleUpgradeCommand(const std::string &cmd) {
  std::vector<std::string> f = SplitComma(cmd);
  std::string verb = f.size() > 1 ? f[1] : "";

  // 查询当前运行程序的信息: UPG,INFO -> UPG,I,OK,<md5>,<size>
  if (verb == "INFO") {
    std::string self = upgrade::SelfExePath();
    std::string md5;
    uint64_t size = 0;
    if (self.empty() || !upgrade::Md5File(self, &md5)) {
      QueueResponse("UPG,ERR,self\n");
      return;
    }
    struct stat st;
    if (stat(self.c_str(), &st) == 0) {
      size = (uint64_t)st.st_size;
    }
    QueueResponse("UPG,I,OK," + md5 + "," + std::to_string(size) + "\n");
    return;
  }

  // 开始: UPG,BEGIN,<size>,<md5>,<chunkBytes>
  if (verb == "BEGIN") {
    if (f.size() < 5) {
      QueueResponse("UPG,ERR,args\n");
      return;
    }
    uint64_t size = strtoull(f[2].c_str(), nullptr, 10);
    std::string md5 = ToLowerHex(f[3]);
    uint64_t chunk = strtoull(f[4].c_str(), nullptr, 10);
    if (size == 0 || size > 256ull * 1024 * 1024 || md5.size() != 32 ||
        chunk < 256 || chunk > 3000) {
      QueueResponse("UPG,ERR,range\n");
      return;
    }

    mkdir(upgrade::kUpgradeDir, 0755);
    CloseUpgradeFile();
    std::string staged = std::string(upgrade::kUpgradeDir) + "/staging.bin";
    int fd = open(staged.c_str(), O_CREAT | O_RDWR | O_TRUNC, 0644);
    if (fd < 0) {
      QueueResponse("UPG,ERR,open\n");
      return;
    }
    if (ftruncate(fd, (off_t)size) != 0) {
      close(fd);
      unlink(staged.c_str());
      QueueResponse("UPG,ERR,ftruncate\n");
      return;
    }
    upgFd_ = fd;
    upgSize_ = size;
    upgChunk_ = chunk;
    upgMd5_ = md5;
    upgSeqTotal_ = (size + chunk - 1) / chunk;
    upgSeen_.assign((size_t)((upgSeqTotal_ + 7) / 8), 0);
    upgSeenCount_ = 0;
    MAICRO_INFO("upgrade: begin size=%llu md5=%s chunk=%llu seq=%llu",
                (unsigned long long)size, md5.c_str(),
                (unsigned long long)chunk, (unsigned long long)upgSeqTotal_);
    QueueResponse("UPG,B,OK\n");
    return;
  }

  // 分片: UPG,DATA,<seq>,<base64> -> UPG,D,<seq>
  if (verb == "DATA") {
    if (upgFd_ < 0) {
      QueueResponse("UPG,ERR,nobegin\n");
      return;
    }
    if (f.size() < 4) {
      QueueResponse("UPG,ERR,args\n");
      return;
    }
    uint64_t seq = strtoull(f[2].c_str(), nullptr, 10);
    if (seq >= upgSeqTotal_) {
      QueueResponse("UPG,ERR,seq\n");
      return;
    }
    std::vector<uint8_t> bin;
    if (!B64Decode(f[3], &bin)) {
      QueueResponse("UPG,ERR,b64\n");
      return;
    }
    uint64_t off = seq * upgChunk_;
    if (off + bin.size() > upgSize_) {
      QueueResponse("UPG,ERR,len\n");
      return;
    }
    ssize_t w = pwrite(upgFd_, bin.data(), bin.size(), (off_t)off);
    if (w != (ssize_t)bin.size()) {
      QueueResponse("UPG,ERR,io\n");
      return;
    }
    size_t byteIdx = (size_t)(seq / 8);
    uint8_t mask = (uint8_t)(1u << (seq % 8));
    if ((upgSeen_[byteIdx] & mask) == 0) {
      upgSeen_[byteIdx] |= mask;
      ++upgSeenCount_;
    }
    QueueResponse("UPG,D," + std::to_string(seq) + "\n");
    return;
  }

  // 结束: 校验完整文件 MD5, 通过后落成待应用状态(重启生效)
  if (verb == "END") {
    if (upgFd_ < 0) {
      QueueResponse("UPG,ERR,nobegin\n");
      return;
    }
    CloseUpgradeFile();
    std::string staged = std::string(upgrade::kUpgradeDir) + "/staging.bin";
    std::string err = upgrade::CommitPending(staged, upgMd5_);
    bool complete = (upgSeenCount_ == upgSeqTotal_);
    MAICRO_INFO("upgrade: end seq=%llu/%llu err=%s",
                (unsigned long long)upgSeenCount_,
                (unsigned long long)upgSeqTotal_,
                err.empty() ? "none" : err.c_str());
    if (err.empty()) {
      QueueResponse("UPG,E,OK\n");
    } else {
      if (!complete) {
        QueueResponse("UPG,E,ERR,incomplete\n");
      } else {
        QueueResponse("UPG,E,ERR," + err + "\n");
      }
    }
    upgSeen_.clear();
    upgSeenCount_ = 0;
    upgSize_ = 0;
    upgChunk_ = 0;
    upgSeqTotal_ = 0;
    upgMd5_.clear();
    return;
  }

  if (verb == "ABORT") {
    CloseUpgradeFile();
    unlink((std::string(upgrade::kUpgradeDir) + "/staging.bin").c_str());
    upgSeen_.clear();
    upgSeenCount_ = 0;
    upgSize_ = 0;
    upgChunk_ = 0;
    upgSeqTotal_ = 0;
    upgMd5_.clear();
    QueueResponse("UPG,X,OK\n");
    return;
  }

  QueueResponse("UPG,ERR,verb\n");
}

/**
 * 视觉控制: VIS,<VERB>
 *   VIS,START[,pos[,source]]  开始拉流+检测+画框(pos 默认探测相机口, source 默认 0)
 *   VIS,STOP                  停流并释放模型
 *   VIS,PAUSE                 停流保留模型(取证等独占带宽时用)
 *   VIS,RESUME                从暂停恢复
 *   VIS,STAT                  查询状态与统计
 *
 * 响应统一 "VIS," 前缀, 与飞行指令的 OK/ERROR: 判定完全隔离。
 * 所有调用都是非阻塞或短耗时: Start/Pause 只改状态与订阅, 推理在工作线程。
 */
void MopCommandServer::HandleVisionCommand(const std::string &cmd) {
  if (!vision_) {
    QueueResponse("VIS,ERR,novision\n");
    return;
  }
  std::vector<std::string> f = SplitComma(cmd);
  if (f.size() < 2) {
    QueueResponse("VIS,ERR,args\n");
    return;
  }
  const std::string verb = f[1];

  if (verb == "START") {
    int pos = (f.size() > 2) ? atoi(f[2].c_str()) : (int)vision_->DefaultPosition();
    int src = (f.size() > 3) ? atoi(f[3].c_str()) : 0;
    if ((pos != 1 && pos != 2 && pos != 3 && pos != 7) ||
        (src != 0 && src != 1 && src != 2 && src != 3 && src != 7)) {
      QueueResponse("VIS,ERR,position_or_source\n");
      return;
    }
    MAICRO_INFO("vision: MOP start request pos=%d source=%d", pos, src);
    int rc = vision_->Start((E_DjiLiveViewCameraPosition)pos,
                            (E_DjiLiveViewCameraSource)src);
    if (rc != 0) {
      QueueResponse("VIS,ERR,start\n");
      return;
    }
    QueueResponse("VIS,OK,START\n");
    return;
  }
  if (verb == "STOP") {
    // App"检测开关"的关: 用 Pause(停流但保留模型/线程), 而非 Shutdown。
    // Shutdown 会销毁 TensorRT 检测器并置 UNINITIALIZED, 之后 Start 报
    // "Start before Init" —— 实测关一次就再也开不了。Pause 才能往返。
    // 已处于 PAUSED 时 Pause 返回 -1, 视为幂等成功。
    int rc = vision_->Pause();
    if (rc != 0 && vision_->State() != VisionState::PAUSED) {
      QueueResponse("VIS,ERR,stop\n");
      return;
    }
    QueueResponse("VIS,OK,STOP\n");
    return;
  }
  if (verb == "PAUSE") {
    if (vision_->Pause() != 0) {
      QueueResponse("VIS,ERR,pause\n");
      return;
    }
    QueueResponse("VIS,OK,PAUSE\n");
    return;
  }
  if (verb == "RESUME") {
    if (vision_->Resume() != 0) {
      QueueResponse("VIS,ERR,resume\n");
      return;
    }
    QueueResponse("VIS,OK,RESUME\n");
    return;
  }
  if (verb == "STAT") {
    // VIS,OK,STAT,<state>,<recv>,<detected>,<dropped>,<boxes>,<inference>
    const char *st = "unknown";
    switch (vision_->State()) {
      case VisionState::UNINITIALIZED: st = "uninit"; break;
      case VisionState::READY:         st = "ready"; break;
      case VisionState::RUNNING:       st = "running"; break;
      case VisionState::PAUSED:        st = "paused"; break;
      case VisionState::STOPPED:       st = "stopped"; break;
    }
    // Appends stream type and H264 receive counters while preserving old fields.
    QueueResponse(std::string("VIS,OK,STAT,") + st + "," +
                  std::to_string(vision_->FramesReceived()) + "," +
                  std::to_string(vision_->FramesDetected()) + "," +
                  std::to_string(vision_->FramesDropped()) + "," +
                  std::to_string(vision_->BoxesSent()) + "," +
                  (vision_->UsingH264() ? "h264" : "image") + "," +
                  std::to_string(vision_->H264Callbacks()) + "," +
                  std::to_string(vision_->H264Bytes()) + "\n");
    return;
  }
  QueueResponse("VIS,ERR,verb\n");
}

/**
 * 建图控制: MAP,<VERB>
 *   MAP,START[,config]  开启建图(config 默认 cfg/pm3d_m4e.yaml)
 *   MAP,STOP            关闭建图(保留已建地图, 可 SAVE)
 *   MAP,STAT            查询运行状态/已处理帧/地图点数
 *   MAP,SAVE[,path]     导出点云, 默认 track/map.pcd(局部米制);
 *                       路径以 .csv 结尾时导出 GPS 经纬度版本
 * 响应统一 "MAP," 前缀, 与飞行指令 ACK 判定隔离。
 */
void MopCommandServer::HandleMapCommand(const std::string &cmd) {
  if (!recon_) {
    QueueResponse("MAP,ERR,norecon\n");
    return;
  }
  std::vector<std::string> f = SplitComma(cmd);
  if (f.size() < 2) {
    QueueResponse("MAP,ERR,args\n");
    return;
  }
  const std::string verb = f[1];

  if (verb == "START") {
    std::string cfg = (f.size() > 2) ? f[2] : "cfg/pm3d_m4e.yaml";
    int rc = recon_->Start(cfg);
    if (rc != 0) {
      QueueResponse("MAP,ERR,start," + std::to_string(rc) + "\n");
      return;
    }
    QueueResponse("MAP,OK,START\n");
    return;
  }
  if (verb == "STOP") {
    // 关闭建图 = 先自动保存 PCD(带时间戳, 不覆盖历史) 再终止。
    // 保存失败不阻止停止; 点数随响应带回供 App 提示。
    char path[96];
    snprintf(path, sizeof(path), "track/map_%ld.pcd", (long)time(nullptr));
    int n = recon_->SaveMap(path);
    recon_->Stop();
    QueueResponse("MAP,OK,STOP," + std::to_string(n < 0 ? 0 : n) + "\n");
    return;
  }
  if (verb == "STAT") {
    QueueResponse(std::string("MAP,OK,STAT,") +
                  (recon_->IsRunning() ? "1" : "0") + "," +
                  std::to_string(recon_->FramesProcessed()) + "," +
                  std::to_string(recon_->MapPoints()) + "\n");
    return;
  }
  if (verb == "SAVE") {
    std::string path = (f.size() > 2) ? f[2] : "track/map.pcd";
    int n = recon_->SaveMap(path);
    if (n < 0) {
      QueueResponse("MAP,ERR,save," + std::to_string(n) + "\n");
      return;
    }
    QueueResponse("MAP,OK,SAVE," + std::to_string(n) + "\n");
    return;
  }
  QueueResponse("MAP,ERR,verb\n");
}

/**
 * REC,<VERB>[,args] 数据录制(IMU/RTK/姿态/云台/位置/原始雷达点云):
 *   REC,START[,baseDir]  开始录制, 默认 track/recordings; 点云=机身激光雷达
 *                        原始点(Perception 订阅), 不联动视觉建图
 *   REC,STOP             停止; 返回 <rows>,<lidar_points>
 *   REC,STAT             查询 <running>,<rows>,<elapsed_s>,<dir>
 * 响应统一 "REC," 前缀, 与飞行指令 ACK 判定隔离。
 */
void MopCommandServer::HandleRecordCommand(const std::string &cmd) {
  if (!recorder_) {
    QueueResponse("REC,ERR,norec\n");
    return;
  }
  std::vector<std::string> f = SplitComma(cmd);
  if (f.size() < 2) {
    QueueResponse("REC,ERR,args\n");
    return;
  }
  const std::string verb = f[1];

  if (verb == "START") {
    const std::string baseDir = (f.size() > 2 && !f[2].empty())
                                    ? f[2] : "track/recordings";
    int rc = recorder_->Start(baseDir);
    if (rc != 0) {
      QueueResponse("REC,ERR,start," + std::to_string(rc) + "\n");
      return;
    }
    QueueResponse("REC,OK,START," + recorder_->Dir() + "\n");
    return;
  }
  if (verb == "STOP") {
    const uint64_t rows = recorder_->RowCount();
    int n = recorder_->Stop();  // 返回本次雷达原始点数
    QueueResponse("REC,OK,STOP," + std::to_string(rows) + "," +
                  std::to_string(n < 0 ? 0 : n) + "\n");
    return;
  }
  if (verb == "STAT") {
    QueueResponse(std::string("REC,OK,STAT,") +
                  (recorder_->IsRunning() ? "1" : "0") + "," +
                  std::to_string(recorder_->RowCount()) + "," +
                  std::to_string(recorder_->ElapsedSec()) + "," +
                  recorder_->Dir() + "\n");
    return;
  }
  QueueResponse("REC,ERR,verb\n");
}

void MopCommandServer::DispatchNetLine(const std::string &line) {
  // 与 MOP 收包一行的处理完全一致(日志 + 同一分发)。
  if (line.compare(0, 9, "UPG,DATA,") != 0) {
    MAICRO_INFO("net [recv] cmd=%s", line.c_str());
  }
  DispatchCommand(line);
}

int MopCommandServer::StartNetBridge(uint16_t port,
                                     const std::string &tlsCert,
                                     const std::string &tlsKey,
                                     const std::string &token) {
  if (net_) return 0;
  net_ = std::make_unique<NetBridge>();
  int rc = net_->Start(port, [this](const std::string &line) {
    DispatchNetLine(line);
  }, tlsCert, tlsKey, token);
  if (rc != 0) {
    MAICRO_WARN("netbridge: start failed rc=%d (MOP unaffected)", rc);
    net_.reset();
    return rc;
  }
  // 飞控执行结果通知(如"飞机已在空中,忽略起飞"/"前进结束,实际0.0m")
  // 原本只进 Pilot 浮窗; widget 关闭后网页看不到, 用户会以为指令没生效。
  // 以 FLTMSG 前缀广播, 网页日志区直接显示。
  if (flight_) {
    NetBridge *nb = net_.get();
    flight_->SetNotifier([nb](const std::string &msg) {
      if (nb) nb->Broadcast("FLTMSG," + msg + "\n");
    });
  }
  netPushThread_ = std::thread(&MopCommandServer::NetPushLoop, this);
  return 0;
}

/**
 * 网络主动推送: HB 每 5s、RTK/POS 每 1s, 广播全部网页客户端。
 * POS 保留原字段，姿态有效时追加 ATT,<yaw>,<pitch>,<roll>,<ageMs>。
 * 数据全部来自现有订阅，
 * 无效定位(0,0)不推, 网页保持"等待定位"而不是跳到几内亚湾。
 */
void MopCommandServer::NetPushLoop() {
  auto lastHb = std::chrono::steady_clock::now();
  while (running_) {
    usleep(200 * 1000);
    if (!net_) continue;
    auto now = std::chrono::steady_clock::now();
    if (now - lastHb >= std::chrono::seconds(5)) {
      lastHb = now;
      net_->Broadcast("HB\n");
    }
    // 1Hz 状态(用静态节流点, 200ms 轮询下每秒触发一次)
    static thread_local auto lastPush = std::chrono::steady_clock::time_point{};
    if (now - lastPush < std::chrono::seconds(1)) continue;
    lastPush = now;
    char buf[160];
    if (flight_) {
      uint8_t sol = 0, netSt = 0;
      bool fixed = false;
      uint16_t sat = 0;
      flight_->QueryRtkStatus(sol, fixed, sat, netSt);
      snprintf(buf, sizeof(buf), "RTK,%u,%d,%u,%u\n", (unsigned)sol,
               fixed ? 1 : 0, (unsigned)sat, (unsigned)netSt);
      net_->Broadcast(buf);
      // 真实飞行状态: 0=地面电机停 1=地面电机转 2=空中。
      // "已在空中"常因未确认降落而残留(电机空转也报1), 网页据此提示。
      E_MaicroFlightStatus fs = flight_->Status();
      snprintf(buf, sizeof(buf), "FLT,%u\n", (unsigned)fs);
      net_->Broadcast(buf);
      if (vehicle_) {
        S_MaicroPosition pos;
        float32_t relH = 0, yaw = 0;
        const bool relativeValid = vehicle_->QueryDroneRelativeHeight(relH) == 0 && std::isfinite(relH);
        VehicleTelemetry sample;
        vehicle_->ReadTelemetry(sample);
        // Direct websocket clients receive the same explicit MSL tuple as relay clients.
        net_->Broadcast("ALTMSL"+SeaLevelFields(sample,relativeValid,relH).substr(8)+"\n");
        net_->Broadcast("RTKABS"+RtkAbsoluteFields(sample).substr(8)+"\n");
        net_->Broadcast(FleetNavigation(sample,relativeValid,relH)+"\n");
        if (relativeValid && vehicle_->QueryDronePosition(pos) == 0 &&
            (fabs(pos.latitude) > 1e-6 || fabs(pos.longitude) > 1e-6)) {
          vehicle_->QueryDroneYaw(yaw);
          const long long posMs =
              std::chrono::duration_cast<std::chrono::milliseconds>(
                  std::chrono::system_clock::now().time_since_epoch())
                  .count();
          if (sample.attitudeValid) yaw=sample.yawDeg;
          if (yaw < 0) yaw+=360;
          snprintf(buf, sizeof(buf), "POS,%.7f,%.7f,%.1f,%.0f,%u,%lld",
                   pos.latitude, pos.longitude, (double)relH, (double)yaw,
                   (unsigned)sol, posMs);
          net_->Broadcast(std::string(buf)+AttitudeFields(sample)+"\n");
        }
      }
    }
  }
}

} // namespace maicro
