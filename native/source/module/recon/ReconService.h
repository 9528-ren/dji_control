#pragma once
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <deque>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "vehicle/VehicleBase.h"
#include "vision/VisionTypes.h"

namespace maicro {

class VisionService;
class RecorderService;

/// 三维建图(视觉重建)服务, 整合自 PointMeasure3D。
/// 模块化边界: 帧源=VisionService 帧/结果回调; 位姿=VehicleBase 查询;
/// 算法=module/pm3d(修复后的 core); 协议=MOP MAP 分支; 落盘=本类。
/// 交叉编译(无 OpenCV)时本类退化为空壳, MAP 指令回 ERR,nomap;
/// 原生编译(-DMAICRO_ENABLE_RECON=ON)启用完整算法。
class ReconService {
 public:
  ReconService();
  ~ReconService();

  void SetVehicle(VehicleBase* v) { vehicle_ = v; }
  void SetVision(VisionService* v);
  /// 录制期把每处理帧的时间戳/点数写入 frames.csv(可选, 空则不录)。
  void SetRecorder(RecorderService* r) { recorder_ = r; }
  /// 由 Pipeline 的检测结果回调转发(保持 VisionService 单回调)。
  void FeedDetections(const std::vector<struct VisionDetection>& dets);

  int Start(const std::string& configPath);
  void Stop();
  bool IsRunning() const { return running_.load(); }
  uint64_t FramesProcessed() const { return processed_.load(); }
  uint64_t MapPoints() const { return points_.load(); }
  /// 导出当前地图点到文件, 每行 lon,lat,alt; 返回点数, <0 失败。
  int SaveMap(const std::string& path);

 private:
  void OnFrame(const uint8_t* bgr, int w, int h, uint32_t fid);
  void Loop();

  VehicleBase* vehicle_ = nullptr;
  VisionService* vision_ = nullptr;
  RecorderService* recorder_ = nullptr;
  std::atomic<bool> running_{false};
  std::thread worker_;
  std::mutex mtx_;
  std::condition_variable cv_;

  struct Impl;
  Impl* impl_ = nullptr;  // 隐藏 OpenCV/pm3d 类型, 保证头文件无 OpenCV 依赖

  std::atomic<uint64_t> processed_{0};
  std::atomic<uint64_t> points_{0};
  std::string configPath_;
};

}  // namespace maicro
