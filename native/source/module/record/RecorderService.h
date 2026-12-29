#pragma once
#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "vehicle/VehicleBase.h"

namespace maicro {
class ReconService;
class McapWriter;

/// 录制通道编号。车辆层把每个遥测样本格式化成一行 CSV 后按通道写入。
enum RecChannel {
  REC_IMU = 0,   // HARD_SYNC: IMU + 400Hz 硬件同步时标 + 姿态四元数
  REC_QUAT,      // 机头姿态四元数 50Hz
  REC_GIMBAL,    // 云台角 50Hz
  REC_POS,       // 融合位置 10Hz(经纬度/椭球高/星数)
  REC_RTK_POS,   // RTK 位置 5Hz
  REC_RTK_INFO,  // RTK 解状态 5Hz(原始值, 不去抖)
  REC_GPS,       // GPS 精度/星数 10Hz
  REC_FRAMES,    // 视觉建图帧时间戳索引
  REC_CH_COUNT
};

/// 机载数据录制服务(纯落盘层, 不依赖 SDK/OpenCV, 交叉与原生编译均启用)。
///
/// 时间对齐约定(所有通道一致, 由车辆层格式化):
///  - pc_ms / pc_us: PSDK T_DjiDataTimestamp, 飞控同一时钟, 跨通道对齐主键;
///  - wall_us: 本机 CLOCK_MONOTONIC 微秒(采样时刻), 用于估计传输延迟并把
///    飞控时钟外推到墙钟(GPS 周), 外接雷达据此对齐自身时钟。
/// IMU 通道额外带 400Hz 硬件同步计数(sync_2p5ms*2.5ms + sync_ns), 这是 DJI
/// 专为外部传感器(激光雷达等)时间对齐设计的脉冲时标。
///
/// 落盘目录 <baseDir>/rec_<UTC时间戳>/, 每通道一个 CSV; 点云为机身激光雷达
/// 原始点(Perception 订阅, PointCloud2 进 bag + 二进制 lidar_points.bin 备份),
/// 不再联动视觉建图。STOP 时若建图恰在运行(用户手动开启), 仍导出其地图。
/// 同时并行输出 ROS2 bag(recording.mcap + metadata.yaml, MCAP/CDR 格式,
/// `ros2 bag play` 直接播放, 无需设备装 ROS); bag 失败自动降级为仅 CSV。
/// bag 内时间戳为 UTC(由墙钟锚点外推), 飞控钟精确对齐仍以 CSV 的 pc_ms/pc_us 为准。
class RecorderService {
 public:
  RecorderService();
  ~RecorderService();

  void SetVehicle(VehicleBase* v) { vehicle_ = v; }
  /// 建图服务(可选): 帧时间戳索引来源; REC,STOP 时自动导出点云。
  void SetRecon(ReconService* r) { recon_ = r; }

  /// 开始录制。baseDir 为录制根目录(如 track/recordings)。
  /// 返回 0 成功; -1 无硬件层; -2 目录/文件创建失败; 已在录制返回 0。
  int Start(const std::string& baseDir);
  /// 停止录制并关闭全部文件; 返回本次录到的雷达原始点数。
  int Stop();
  bool IsRunning() const { return active_.load(); }
  uint64_t RowCount() const { return rows_.load(); }
  uint32_t ElapsedSec() const;
  const std::string& Dir() const { return dir_; }

  /// 车辆层回调线程写入一行已格式化的 CSV(含换行)。未录制时零开销返回。
  void WriteLine(int channel, const char* line);

  /// 原始雷达帧入口(车辆层 Perception 回调线程调用)。
  /// buf = T_DjiLidarFrame 二进制; wallUs = 收到时刻单调钟微秒。
  void OnLidarFrame(const uint8_t* buf, uint32_t len, int64_t wallUs);

  /// 建图帧落盘索引(ReconService 每帧位姿采样后调用)。
  /// tRelSec=相对首帧秒(与点云内部时间一致)。未录制时直接返回。
  void OnMapFrame(uint32_t fid, int64_t frameWallUs, int64_t poseWallUs,
                  double tRelSec, uint64_t pointsTotal);

 private:
  void OpenBagLocked(const std::string& dir);
  void EmitBagLocked(int channel, const char* line);
  void AppendMapPointsToBagLocked(const std::string& pcdPath);
  void CloseBagLocked(const std::string& dir);
  void EmitLidarFrameLocked(const uint8_t* buf, uint32_t len, int64_t wallUs);

  VehicleBase* vehicle_ = nullptr;
  ReconService* recon_ = nullptr;
  std::atomic<bool> active_{false};
  std::atomic<uint64_t> rows_{0};
  std::mutex mtx_;  // 串行化 Start/Stop, 保护 dir_/startSteadyUs_
  std::string dir_;
  int64_t startSteadyUs_ = 0;
  // ROS2 bag(MCAP) 双输出: 与 ch[] 同受 recMtx 保护; 失败降级为仅 CSV。
  std::unique_ptr<McapWriter> bag_;
  uint16_t bagCh_[REC_CH_COUNT] = {0};  // 0 = 该通道未注册
  uint16_t mapPointsCh_ = 0;            // /m3/map_points(Stop 时写快照)
  uint16_t hardSyncCh_ = 0;             // /m3/hard_sync(400Hz 脉冲时标)
  uint16_t lidarCh_ = 0;                // /m3/lidar_points(机身原始雷达)
  FILE* lidarRaw_ = nullptr;            // lidar_points.bin(原始帧备份)
  uint64_t lidarFrames_ = 0;
  uint64_t lidarPoints_ = 0;
  bool lidarClkOffsetInit_ = false;     // 雷达钟->载荷钟偏移已标定(首帧)
  int64_t lidarClkOffsetUs_ = 0;        // frameWallUs = t0Ns/1000 + offset
  uint64_t bagUtcStartNs_ = 0;          // 墙钟锚点(Start 时 CLOCK_REALTIME)
  int64_t bagStartSteadyUs_ = 0;        // 单调钟锚点(与 recStartSteadyUs 同)
};

}  // namespace maicro