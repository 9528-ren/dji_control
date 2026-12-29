#include "Pipeline_M3Gimbal.h"

#include <cstdlib>

#include "MaicroLogger.inl"
#include "mop/RosFlightBridge.h"
#include "vision/YoloTrtDetector.h"

namespace maicro {
PipelineM3Gimbal::PipelineM3Gimbal(const std::string &cfgPath)
    : cfgPath_(cfgPath) {}

PipelineM3Gimbal::~PipelineM3Gimbal() { DeInit(); }

/**
 * 按依赖顺序装配整条链路: 配置 -> 硬件 -> 云台 -> 飞控(含航迹存储) ->
 * 控件 -> 启动 PSDK 应用 -> MOP 服务端。
 *
 * 顺序不可调换: 控件回调会投递命令, 必须在云台与飞控就绪后注册;
 * PSDK 应用必须在所有模块(含控件)注册完成后才能启动。
 * MOP 初始化失败不阻止启动 —— Pilot 控件仍可用。
 */
int64_t PipelineM3Gimbal::Init(void) {
  const char *socketPath = std::getenv("M4E_ROS_BRIDGE_SOCKET");
  const bool bridgeMode = socketPath && *socketPath;
  if (InitConf()) {
    MAICRO_ERROR("init conf error");
    return -1;
  }
  if (InitVehicle()) {
    MAICRO_ERROR("init vehicle error");
    return -2;
  }
  if (!bridgeMode && InitGimbal()) {
    MAICRO_ERROR("init gimbal error");
    return -3;
  }
  if (InitFlight()) {
    MAICRO_ERROR("init flight error");
    return -4;
  }
  // 控件回调会投递云台/飞行命令, 必须在两者就绪之后注册
  if (!bridgeMode && InitWidget()) {
    MAICRO_ERROR("init widget error");
    return -5;
  }

  if (vehicle_->StartApplication()) {
    MAICRO_ERROR("start application error");
    return -6;
  }
  // M400 桥模式: 起控制台 socket 服务, 与 MOP 并存。
  if (bridgeMode) {
    const char *mode = std::getenv("M4E_ROS_BRIDGE_READ_ONLY");
    rosBridge_ = new RosFlightBridge(*flight_, *vehicle_, mode && std::string(mode) == "1");
    if (!rosBridge_->Start(socketPath)) {
      MAICRO_ERROR("start local ROS flight bridge failed at %s", socketPath);
      delete rosBridge_;
      rosBridge_ = nullptr;
      return -7;
    }
    MAICRO_INFO("ROS flight bridge listening at %s", socketPath);
  }
  // 初始化 MOP 命令服务端 (接收 App 端指令)
  mopCmd_ = std::make_unique<MopCommandServer>();
  if (mopCmd_->Init(gimbal_.get(), flight_.get(), track_.get())) {
    MAICRO_ERROR("mop cmd server init error");
    // 不阻止启动, widget 仍可用
  }

  // 视觉(拉流+检测+画框): 必须在 StartApplication 之后, 且失败不阻止启动。
  // 只加载模型不自动拉流 —— 拉流会占图传带宽, 由 MOP 指令按需开启。
  InitVision();

  // 把视觉服务交给 MOP, 否则 VIS 指令找不到对象会回 ERR,novision。
  if (mopCmd_ && vision_) mopCmd_->SetVision(vision_.get());

  // 失联保护接线 + 网络口(网页平台直连), 默认关闭, cfg [Net Info] enable=1 开启。
  if (flight_ && mopCmd_) flight_->SetLinkSource(mopCmd_.get());
  if (mopCmd_) {
    mopCmd_->SetVehicle(vehicle_.get());
    if (conf_->GetIntPara("Net Info", "enable", 0) != 0) {
      int port = conf_->GetIntPara("Net Info", "port", 8766);
      std::string cert = conf_->GetStringPara("Net Info", "tls_cert", "");
      std::string key = conf_->GetStringPara("Net Info", "tls_key", "");
      std::string token = conf_->GetStringPara("Net Info", "token", "");
      mopCmd_->StartNetBridge((uint16_t)port, cert, key, token);
    }
  }

  // 建图服务: 帧源=视觉取帧回调, 位姿=vehicle, 协议=MOP MAP。
  // 失败不阻止启动(交叉编译无 OpenCV 时为空壳, MAP 回 ERR)。
  recon_ = std::make_unique<ReconService>();
  recon_->SetVehicle(vehicle_.get());
  if (vision_) recon_->SetVision(vision_.get());
  if (mopCmd_) mopCmd_->SetRecon(recon_.get());

  // 数据录制: 车辆层格式化 CSV 行 -> 本服务落盘; 建图帧时标经 recon 转发。
  // 纯 C++ 无 SDK/OpenCV 依赖, 交叉与原生编译均可用; REC 指令经 MOP 触发。
  recorder_ = std::make_unique<RecorderService>();
  recorder_->SetVehicle(vehicle_.get());
  recorder_->SetRecon(recon_.get());
  recon_->SetRecorder(recorder_.get());
  if (mopCmd_) mopCmd_->SetRecorder(recorder_.get());

  // Optional diagnostic mode: start the stream at boot to verify the camera path
  // without requiring an external MOP client. It is disabled by default.
  if (vision_ && conf_->GetIntPara("Vision Info", "auto_start_stream", 0) != 0) {
    // 尝试顺序的依据(全部来自设备实测日志, 非猜测):
    //  a) 11/24 我们成功那次: image stream started pos=1 source=0
    //     回调里 SDK 报 pos=3 -> 说明 SDK 内部口号与传入值不同名。
    //  b) 11/5 官方 DPK demo 成功那次, 飞机下发的源清单 6 条, pos 只有 **0 和 2**:
    //       major_type:0 minor_type:88 idx:0 pos:0
    //       major_type:0 minor_type:88 idx:1 pos:2
    //       major_type:3 minor_type:0  idx:1 pos:0
    //       major_type:5 minor_type:1  idx:0 pos:2
    //     枚举里 0 = DJI_MOUNT_POSITION_UNKNOWN, 但清单确实这么报,
    //     故把 0 与 2 也纳入尝试(用户要求优先验证 0)。
    //  c) 报错 "not mounted on position 2" 在我们传 1 时出现, 传 7 时报 7,
    //     说明 SDK 存在内部映射, 不能只按枚举字面值推断。
    // 顺序: 0/DEFAULT -> 2/DEFAULT -> 探测位/DEFAULT -> 探测位/1 -> 3/DEFAULT -> FPV/DEFAULT
    const int detected = (int)vision_->DefaultPosition();
    const int cfgSrc = conf_->GetIntPara("Vision Info", "stream_source", 0);
    struct Try { int pos; int src; };
    const Try tries[6] = {{0, cfgSrc}, {2, cfgSrc}, {detected, cfgSrc},
                          {detected, 1}, {3, cfgSrc}, {7, cfgSrc}};
    bool started = false;
    int seenPos[8], seenSrc[8], nSeen = 0;
    for (int k = 0; k < 6; ++k) {
      const int p = tries[k].pos, s = tries[k].src;
      bool dup = false;
      for (int i = 0; i < nSeen; ++i) {
        if (seenPos[i] == p && seenSrc[i] == s) { dup = true; break; }
      }
      if (dup) continue;
      seenPos[nSeen] = p; seenSrc[nSeen] = s; ++nSeen;
      MAICRO_INFO("vision: auto-start try pos=%d source=%d", p, s);
      if (vision_->Start((E_DjiLiveViewCameraPosition)p,
                         (E_DjiLiveViewCameraSource)s) == 0) {
        MAICRO_INFO("vision: auto-start OK pos=%d source=%d", p, s);
        started = true;
        break;
      }
      MAICRO_WARN("vision: auto-start failed pos=%d source=%d", p, s);
    }
    if (!started) {
      MAICRO_ERROR("vision: diagnostic auto-start failed on all positions");
    }
  }

  // 把检测结果经 MOP 送到 App 自绘叠加层。
  // 走 DET 前缀的独立事件行, 与 TRK/UPG/VIS 互不干扰。
  // 格式: DET,<frameId>,<w>,<h>,<n>[,<type>,<cx>,<cy>,<bw>,<bh>,<conf>]...
  // 坐标一律归一化到 0~10000(与 PSDK 约定一致), App 侧再按控件尺寸换算,
  // 这样载荷不需要知道 App 的显示分辨率。
  //
  // **发送策略: 覆盖式单槽 + 空闲让行**(替代早期的每 N 帧抽样)。
  // 早期问题: 检测 30fps 每帧一条, 而单条 SendData 实测 20~76ms(约 13~50 条/秒),
  // 产出快于发送 -> 公共队列(1024)堆满 -> 连 TRK/UPG 回包一起被丢,
  // 日志刷 "mop send queue full"(累计 38550 次)。
  // 现在每帧都写 P2 单槽(QueueDetection), 新帧覆盖旧帧;
  // 发送侧只在飞行 ACK 与可靠业务都空闲(kIdleGapMs=120ms)时才取一条,
  // 链路忙则自动降速让行 —— 既不丢控制指令, 也不需要人为抽样。
  // 空结果同样写槽, 让 App 能清掉旧框。
  if (vision_ && mopCmd_) {
    MopCommandServer *mop = mopCmd_.get();
    ReconService *recon = recon_.get();
    MAICRO_INFO("vision: DET via idle-gated slot (P2)");
    vision_->SetResultCallback([this, mop, recon](const VisionFrameResult &r) {
      // 建图关键点 = 检测框中心, 与推框共用同一次检测结果。
      if (recon) recon->FeedDetections(r.detections);
      // 跟踪模式开启时由 VisionFollowBridge 输出带跨帧目标 ID 的 VDET,
      // 避免旧 DET 写同一个 P2 单槽覆盖掉 VDET。
      if (followBridge_ && followBridge_->IsDesired()) return;
      if (r.imageWidth <= 0 || r.imageHeight <= 0) return;
      auto norm = [](float v, int span) -> int {
        if (span <= 0) return 0;
        int t = (int)(v / (float)span * 10000.0f);
        if (t < 0) t = 0;
        if (t > 10000) t = 10000;
        return t;
      };
      std::string s = "DET," + std::to_string(r.frameId) + "," +
                      std::to_string(r.imageWidth) + "," +
                      std::to_string(r.imageHeight) + "," +
                      std::to_string(r.detections.size());
      for (const auto &d : r.detections) {
        char buf[96];
        snprintf(buf, sizeof(buf), ",%u,%d,%d,%d,%d,%d",
                 (unsigned)d.djiType, norm(d.cx, r.imageWidth),
                 norm(d.cy, r.imageHeight), norm(d.width, r.imageWidth),
                 norm(d.height, r.imageHeight), (int)(d.confidence * 100));
        s += buf;
      }
      s += "\n";
      mop->QueueDetection(s);  // P2 覆盖槽, 不占公共队列
    });
  }

  MAICRO_INFO(
      "pipeline init ok, waiting for Pilot widget input / MOP commands");
  if (vision_ && mopCmd_) {
    followBridge_=std::make_unique<VisionFollowBridge>();
    auto *mop=mopCmd_.get();
    followBridge_->Configure(vision_.get(),flight_.get(),
        [mop](const std::string&s){mop->QueueEvent(s);},
        [mop](const std::string&s){mop->QueueDetection(s);});
    mop->SetFollowBridge(followBridge_.get());
    MAICRO_INFO("PERSON_FOLLOW_MERGED_V1 ready; existing voice/route/widget paths retained");
  }
  return 0;
}

/**
 * 初始化视觉服务。
 *
 * 只 Init(加载模型/注册 Pilot 标签), **不自动 Start**:
 * 拉流会持续占用图传带宽与 CPU, 应由上位机按需开启(MOP VIS 指令),
 * 避免在地面待机或取证阶段无谓消耗。
 *
 * 任何失败都只告警: 视觉是增量能力, 不得影响飞行/云台/控件。
 */
int64_t PipelineM3Gimbal::InitVision(void) {
  vision_ = std::make_unique<VisionService>();
  auto yolo = std::unique_ptr<YoloTrtDetector>(new YoloTrtDetector());

  VisionConfig vc;
  switch (vehicle_->QueryGimbalMountPos()) {
    case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO1:
      vc.defaultCameraPosition = DJI_LIVEVIEW_CAMERA_POSITION_NO_1;
      break;
    case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO2:
      vc.defaultCameraPosition = DJI_LIVEVIEW_CAMERA_POSITION_NO_2;
      break;
    case MAICRO_MOUNT_POSITION_PAYLOAD_PORT_NO3:
      vc.defaultCameraPosition = DJI_LIVEVIEW_CAMERA_POSITION_NO_3;
      break;
    default:
      vc.defaultCameraPosition = DJI_LIVEVIEW_CAMERA_POSITION_FPV;
      break;
  }
  // 默认用**本机重建的 COCO 引擎**(80 类, person=0)。
  // 原 visdrone.engine 是别处构建的, 且类别号与 COCO 完全不同;
  // 换模型必须同步改 YoloTrtDetector.cc 的 kClassMap。
  vc.enginePath = conf_->GetStringPara(
      "Follow Info", "engine_path", "/home/dji/m3_follow_runtime/current/yolov5s.engine");
  vc.labelsPath = conf_->GetStringPara(
      "Follow Info", "labels_path", "/home/dji/m3_follow_runtime/current/coco.names");
  // GetFloatPara 的默认值形参是 int, 小数会被截断, 故传 0 后再兜底。
  // 自升级不覆盖设备既有 m3_gimbal.cfg: 缺省或沿用旧高阈值时兜底到 kMinBoxConfidence(0.15f),
  // 避免 15%~25% 的人员检出框在推理层被提前丢弃。
  vc.confThreshold =
      (float)conf_->GetFloatPara("Follow Info", "conf_threshold", 0);
  if (vc.confThreshold <= 0.0f) {
    vc.confThreshold =
        (float)conf_->GetFloatPara("Vision Info", "conf_threshold", 0);
  }
  if (vc.confThreshold <= 0.0f) vc.confThreshold = kMinBoxConfidence;
  vc.nmsThreshold =
      (float)conf_->GetFloatPara("Vision Info", "nms_threshold", 0);
  if (vc.nmsThreshold <= 0.0f) vc.nmsThreshold = 0.45f;
  vc.metaEveryNFrames = conf_->GetIntPara("Vision Info", "meta_every_n", 1);
  vc.perfLogEveryNFrames =
      conf_->GetIntPara("Vision Info", "perf_log_every_n", 60);

  // 官方 Pilot 渲染通道默认关闭: 需 DPK 方式启动, 且实测相关 Liveview 调用
  // 会阻塞初始化。改由 MOP 把框坐标送到 App 自绘(见下面的结果回调)。
  vc.sendPilotMeta =
      conf_->GetIntPara("Vision Info", "send_pilot_meta", 0) != 0;
  vc.registerPilotLabels =
      conf_->GetIntPara("Vision Info", "register_pilot_labels", 0) != 0;
  yolo->SetRegisterPilotLabels(vc.registerPilotLabels);

  vision_->SetDetector(std::unique_ptr<VisionDetectorBase>(yolo.release()));

  int rc = vision_->Init(vc);
  if (rc != 0) {
    MAICRO_WARN(
        "vision init failed(%d), detection unavailable; flight/gimbal unaffected",
        rc);
    return -1;
  }
  MAICRO_INFO("vision ready (stream not started; use MOP VIS,START to begin)");
  return 0;
}

/**
 * 释放整条链路。内存由 unique_ptr 按声明逆序自动回收, 本函数只负责
 * **必须在析构前显式完成**的事: 停掉会回调进这些对象的线程。
 * 顺序: 切断命令来源(控件/MOP) -> 停飞控与云台执行线程 -> 释放航迹存储
 * -> 反初始化硬件。详见函数体内的分步说明与头文件的声明顺序注释。
 */
void PipelineM3Gimbal::DeInit(void) {
  delete rosBridge_;
  rosBridge_ = nullptr;
  if (followBridge_) followBridge_->Stop();
  // Drain MOP callbacks while the bridge/vision/flight objects still exist.
  if (mopCmd_) mopCmd_->DeInit();
  // 内存释放已由 unique_ptr 按声明逆序自动完成(见头文件注释)。
  // 这里只做**必须在析构前显式完成**的事: 停掉会回调进这些对象的线程。
  // 顺序仍是先切断命令来源, 再停被引用的执行器 —— 否则工作线程可能在
  // 对象析构后仍调用 PostCmd(悬空指针)。
  // 视觉最先停: 它的图传回调由 PSDK 线程触发并依赖 vehicle 仍存活,
  // 必须先停流+join 推理线程, 再往下释放硬件层, 否则回调会访问已析构对象。
  if (vision_) {
    vision_->Shutdown();
  }
  // 录制先停: Stop 内部会把运行中的建图点云存进录制目录并停建图,
  // 保证进程退出前数据落盘; 之后的 recon_->Stop() 幂等。
  if (recorder_) recorder_->Stop();
  if (recon_) recon_->Stop();
  if (widget_) {
    // WidgetHandler 无独立线程, 其回调由 SDK 收发线程触发;
    // 置空即可断开后续投递(实际注销随 PSDK 反初始化完成)。
    widget_.reset();
  }
  if (mopCmd_) {
    mopCmd_->DeInit();   // 停 accept/收包/发送线程
  }
  // Stop the manual gimbal writer before destroying the flight guard it reads.
  if(gimbal_)gimbal_->DeInit();
  if (flight_) {
    flight_->DeInit();   // 停飞行执行线程
    flight_.reset();
  }
  followBridge_.reset();
  mopCmd_.reset();
  recorder_.reset();
  recon_.reset();
  vision_.reset();
  if (gimbal_) {
    gimbal_->DeInit();   // 停云台执行线程
    gimbal_.reset();
  }
  // track_ 被 flight_ 与 mopCmd_ 引用, 此刻两者均已释放, 可安全销毁
  track_.reset();
  if (vehicle_) {
    vehicle_->DeInitVehicleObject();
    vehicle_.reset();
  }
  conf_.reset();
}

/// 解析配置文件到 ConfM3Gimbal。失败即中止启动(凭据缺失无法注册 PSDK)。
int64_t PipelineM3Gimbal::InitConf(void) {
  conf_ = std::make_unique<ConfM3Gimbal>();
  if (conf_->ParseConfFile(cfgPath_)) {
    return -1;
  }
  MAICRO_INFO("load conf ok: %s", cfgPath_.c_str());
  MAICRO_INFO("  app name: %s, app id: %s", conf_->userAppName.c_str(),
              conf_->userAppID.c_str());
  MAICRO_INFO("  widget cfg dir: %s", conf_->widgetCfgDir.c_str());
  return 0;
}

/// 创建并初始化硬件抽象层(PSDK 环境/核心/云台/订阅/飞控)。
int64_t PipelineM3Gimbal::InitVehicle(void) {
  vehicle_ = std::make_unique<VehicleDjiPsdk>();
  return vehicle_->InitVehicleObject(conf_.get());
}

/**
 * 创建云台控制器。挂载口取**硬件层的探测结果**而非配置原值:
 * 配置为 0 表示自动探测, 该原值对云台操作没有意义。
 */
int64_t PipelineM3Gimbal::InitGimbal(void) {
  gimbal_ = std::make_unique<GimbalController>();
  // 挂载口取自 vehicle_ 的探测结果而非直接照抄 conf_->gimbalMountPos:
  // 配置为 0 时代表"自动探测", 该原始值对云台控制器没有意义
  return gimbal_->Init(vehicle_.get(), vehicle_->QueryGimbalMountPos(),
                       conf_->pitchStep, conf_->rotateTime);
}

/**
 * 创建航迹存储与飞控, 并把配置映射为 S_FlightConf。
 *
 * 存储先于飞控创建: 飞控与 MOP 服务端都持有它的指针。
 * 存储初始化失败(目录不可建)不阻止启动 —— 按键仍可用, 航迹命令回 ERROR:io,
 * 不静默丢数据。云台挂载口同样注入探测结果。
 */
int64_t PipelineM3Gimbal::InitFlight(void) {
  S_FlightConf flightConf;
  flightConf.latitude = conf_->targetLatitude;
  flightConf.longitude = conf_->targetLongitude;
  flightConf.height = conf_->targetHeight;
  flightConf.minEnrouteHeight = conf_->minEnrouteHeight;
  flightConf.speed = (uint8_t)conf_->flySpeed;
  flightConf.maxDistance = conf_->maxFlyDistance;
  flightConf.moveDistance = conf_->moveDistance;
  flightConf.autoConfirmLanding = conf_->autoConfirmLanding;

  // 航迹执行参数
  flightConf.trackMinSatellites = (uint16_t)conf_->trackMinSatellites;
  flightConf.trackPointTimeoutS = (uint32_t)conf_->trackPointTimeoutS;
  flightConf.trackArriveTolerance = conf_->trackArriveTolerance;
  flightConf.trackGimbalSettleMs = (uint32_t)conf_->trackGimbalSettleMs;
  flightConf.trackAltCrossCheckM = conf_->trackAltCrossCheckM;
  flightConf.trackRequireNetworkRtk = conf_->trackRequireNetworkRtk;
  flightConf.trackStopOnRtkLoss = conf_->trackStopOnRtkLoss;
  flightConf.simMode = conf_->simMode;
  flightConf.trackLinklossAbort = conf_->trackLinklossAbort;

  // 航迹存储: 先于 flight_ 创建, 因为 flight_ 与 mopCmd_ 都持有它的指针。
  // Init 失败(目录不可建)不阻止服务启动 —— 云台/飞行按键仍可用,
  // 只是航迹命令会回 ERROR:io, 不静默丢数据。
  track_ = std::make_unique<TrackStore>();
  if (track_->Init(conf_->trackDir) != 0) {
    MAICRO_ERROR("track store init failed (dir=%s), track feature disabled",
                 conf_->trackDir.c_str());
  }

  flight_ = std::make_unique<FlightController>();
  int64_t ret = flight_->Init(vehicle_.get(), flightConf);
  // 注入航迹存储与主云台挂载位置(航迹回放转云台用; mountPos 是 VehicleBase
  // 的 protected 成员, FlightController 无法经指针访问, 故在此显式注入)。
  // 注入探测结果而非配置原值: 配置为 0 表示自动探测, 原值不可直接使用
  flight_->SetTrackStore(track_.get());
  flight_->SetGimbalMountPos(vehicle_->QueryGimbalMountPos());
  if(gimbal_)gimbal_->SetRouteGuard([this]{return flight_->IsGimbalTaskRunning();},
                                  [this]{return flight_->TrackGimbalEpoch();});
  return ret;
}

/// 创建控件处理器并注册按钮回调。必须在云台与飞控就绪之后调用。
///
/// **可用 cfg [Widget Info] enable 关闭**(默认 0=关闭)。
/// 关闭原因: DjiWidget 注册会在 DJI Pilot 里多出我们的 12 按钮面板,
/// 且 ShowMessage 浮窗提示会遮挡 Pilot 图传画面, 干扰原生机长操作。
/// 我们自己的 App 走 MOP 独立协议控制飞行/云台, 不依赖 Pilot 控件,
/// 因此关掉 widget 不影响 App 任何功能。
/// 需要在 Pilot 里用按钮时, 把 enable 改 1 即可恢复(代码未删)。
int64_t PipelineM3Gimbal::InitWidget(void) {
  if (conf_->GetIntPara("Widget Info", "enable", 0) == 0) {
    MAICRO_INFO("widget: disabled by cfg (Pilot 面板与浮窗均不注册)");
    return 0;
  }
  widget_ = std::make_unique<WidgetHandler>();
  return widget_->Init(conf_->widgetCfgDir, gimbal_.get(), flight_.get());
}
} // namespace maicro
