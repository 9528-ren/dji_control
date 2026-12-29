#include "recon/ReconService.h"

#include "MaicroLogger.inl"
#include "record/RecorderService.h"
#include "vision/VisionService.h"
#include "vision/VisionTypes.h"

#ifdef MAICRO_HAS_RECON
#include <opencv2/core.hpp>
#include <opencv2/imgproc.hpp>
#include <opencv2/core/persistence.hpp>
#include <chrono>
#include <cmath>
#include <fstream>
#include <pm3d/core/tracking.hpp>
#endif

namespace maicro {

#ifdef MAICRO_HAS_RECON
struct ReconService::Impl {
  std::unique_ptr<pm3d::Tracking> tracking;
  // 单槽帧(覆盖式, 宁可丢帧不积压)
  cv::Mat frame;
  uint32_t frameId = 0;
  bool frameFresh = false;
  // 最近一次检测框中心(仅留作可选补充; 默认不用: 目标会动, 无法三角化)
  std::vector<cv::Point2f> points;
  std::mutex ptsMtx;
  // 每帧角点上限。数百点足够; 过多会拖慢匹配(代价矩阵 O(n^2))。
  int maxCorners = 400;
  // 抽帧间隔: 每 N 帧建一次图。相邻帧基线太小三角化不了, 抽帧既增基线又降负载。
  int frameStride = 3;
  uint64_t frameTick = 0;

  // ---- 各阶段计数(诊断"点少"卡在哪一环) ----
  uint64_t cbFrames = 0;      // 收到图传帧回调次数
  uint64_t skipStride = 0;    // 抽帧丢弃
  uint64_t skipCorners = 0;   // 角点不足丢弃
  uint64_t skipPos = 0;       // 位姿查询失败丢弃
  uint64_t skipGps = 0;       // GPS 无效(0,0)丢弃
  uint64_t lastPtsBefore = 0; // 上帧地图点数, 用于算增量
  double lastBaseline = 0;    // 与上一建图帧的位移(米), 判断基线是否够
  bool hasLastPos = false;
  double lastX = 0, lastY = 0, lastZ = 0;
  // ---- 时间对齐(录制/雷达重建用) ----
  // frameWallUs: 图传帧到达时刻(单调钟微秒), OnFrame 锁内采样;
  // t0WallUs:    本轮首个建图帧的位姿采样时刻, t=相对首帧秒(替代 fid/30 假时标)。
  int64_t frameWallUs = 0;
  int64_t t0WallUs = 0;
};
#else
struct ReconService::Impl {};
#endif

ReconService::ReconService() : impl_(new Impl()) {}
ReconService::~ReconService() {
  Stop();
  delete impl_;
}

void ReconService::SetVision(VisionService* v) {
  vision_ = v;
#ifdef MAICRO_HAS_RECON
  MAICRO_INFO("recon: [wire] SetVision v=%p (frame callback %s)",
              (void*)v, v ? "registered" : "SKIPPED(null)");
  if (v) {
    v->SetFrameCallback([this](const uint8_t* bgr, int w, int h, uint32_t fid) {
      OnFrame(bgr, w, h, fid);
    });
  }
#endif
}

void ReconService::FeedDetections(const std::vector<VisionDetection>& dets) {
#ifdef MAICRO_HAS_RECON
  if (!running_.load()) return;
  std::lock_guard<std::mutex> lk(impl_->ptsMtx);
  impl_->points.clear();
  for (const auto& d : dets) impl_->points.emplace_back(d.cx, d.cy);
#else
  (void)dets;
#endif
}

void ReconService::OnFrame(const uint8_t* bgr, int w, int h, uint32_t fid) {
#ifdef MAICRO_HAS_RECON
  // [diag] 无条件计数: 区分"回调根本没被调用"与"调用了但 running_=false"。
  static uint64_t s_calls = 0, s_notRunning = 0;
  s_calls++;
  if (!running_.load()) {
    s_notRunning++;
    if (s_notRunning <= 3 || s_notRunning % 300 == 0) {
      MAICRO_INFO("recon: [in] cb called but not running (calls=%llu notRunning=%llu)",
                  (unsigned long long)s_calls, (unsigned long long)s_notRunning);
    }
    return;
  }
  if (s_calls <= 3) {
    MAICRO_INFO("recon: [in] first cb calls=%llu (was notRunning=%llu)",
                (unsigned long long)s_calls, (unsigned long long)s_notRunning);
  }
  if (!bgr || w <= 0 || h <= 0) {
    MAICRO_WARN("recon: [in] bad frame buf=%p %dx%d, dropped", (const void*)bgr, w, h);
    return;
  }
  std::lock_guard<std::mutex> lk(mtx_);
  // 收包线程: 只拷贝入槽, 立即返回
  impl_->frame = cv::Mat(h, w, CV_8UC3, const_cast<uint8_t*>(bgr)).clone();
  impl_->frameId = fid;
  impl_->frameWallUs = std::chrono::duration_cast<std::chrono::microseconds>(
                           std::chrono::steady_clock::now().time_since_epoch())
                           .count();
  impl_->frameFresh = true;
  impl_->cbFrames++;
  if (impl_->cbFrames <= 3 || impl_->cbFrames % 150 == 0) {
    MAICRO_INFO("recon: [in] frame cb #%llu fid=%u %dx%d",
                (unsigned long long)impl_->cbFrames, fid, w, h);
  }
  cv_.notify_one();
#else
  (void)bgr; (void)w; (void)h; (void)fid;
#endif
}

int ReconService::Start(const std::string& configPath) {
#ifdef MAICRO_HAS_RECON
  if (running_.load()) return 0;
  if (!vehicle_) { MAICRO_ERROR("recon: no vehicle"); return -1; }
  impl_->tracking = std::make_unique<pm3d::Tracking>(configPath);
  if (!impl_->tracking->IsValid()) {
    MAICRO_ERROR("recon: bad config %s", configPath.c_str());
    impl_->tracking.reset();
    return -2;
  }
  // 角点数与抽帧间隔可配(同一 yaml)。默认 400 点 / 每 3 帧。
  {
    cv::FileStorage fs(configPath, cv::FileStorage::READ);
    if (fs.isOpened()) {
      int mc = 0, st = 0;
      fs["Recon.MaxCorners"] >> mc;
      fs["Recon.FrameStride"] >> st;
      if (mc >= 50 && mc <= 2000) impl_->maxCorners = mc;
      if (st >= 1 && st <= 30) impl_->frameStride = st;
    }
  }
  // **每次开启都是全新一轮建图**(上面重建了 Tracking, 地图为空),
  // 因此本轮所有统计必须归零, 否则日志会串上一轮的数:
  //  - processed_ 不清 => [map] #N 从上次结尾续算, 不是从 1 开始;
  //  - lastPtsBefore 不清 => 新地图从 0 点起, points(+N) 出现负增量;
  //  - hasLastPos/last* 不清 => 首帧基线拿上一轮旧位置算, 基线虚高误判"飞机在动";
  //  - cbFrames/skip* 不清 => 看不出本轮各环节丢弃情况。
  {
    std::lock_guard<std::mutex> lk(mtx_);
    impl_->frameTick = 0;
    impl_->frameFresh = false;   // 丢掉停止期间可能残留的旧帧
    impl_->cbFrames = 0;
    impl_->skipStride = 0;
    impl_->skipCorners = 0;
    impl_->skipPos = 0;
    impl_->skipGps = 0;
    impl_->lastPtsBefore = 0;
    impl_->lastBaseline = 0;
    impl_->hasLastPos = false;
    impl_->lastX = impl_->lastY = impl_->lastZ = 0;
    impl_->frameWallUs = 0;
    impl_->t0WallUs = 0;
  }
  processed_.store(0);
  points_.store(0);
  configPath_ = configPath;
  running_.store(true);
  worker_ = std::thread(&ReconService::Loop, this);
  MAICRO_INFO("recon: started (new map), config=%s corners=%d stride=%d",
              configPath.c_str(), impl_->maxCorners, impl_->frameStride);
  return 0;
#else
  (void)configPath;
  MAICRO_WARN("recon: not built (native -DMAICRO_ENABLE_RECON=ON required)");
  return -3;
#endif
}

void ReconService::Stop() {
  if (!running_.load()) return;
  running_.store(false);
  cv_.notify_all();
  if (worker_.joinable()) worker_.join();
#ifdef MAICRO_HAS_RECON
  if (impl_->tracking) impl_->tracking->Clear();
#endif
#ifdef MAICRO_HAS_RECON
  MAICRO_INFO("recon: stopped, frames=%llu points=%llu | in=%llu "
              "skip(stride=%llu feat=%llu pose=%llu gps=%llu)",
              (unsigned long long)processed_.load(),
              (unsigned long long)points_.load(),
              (unsigned long long)impl_->cbFrames,
              (unsigned long long)impl_->skipStride,
              (unsigned long long)impl_->skipCorners,
              (unsigned long long)impl_->skipPos,
              (unsigned long long)impl_->skipGps);
#else
  MAICRO_INFO("recon: stopped, frames=%llu points=%llu",
              (unsigned long long)processed_.load(),
              (unsigned long long)points_.load());
#endif
}

void ReconService::Loop() {
#ifdef MAICRO_HAS_RECON
  while (running_.load()) {
    cv::Mat img;
    std::vector<cv::Point2f> pts;
    int64_t frameWallUs = 0;
    uint32_t frameId = 0;
    {
      std::unique_lock<std::mutex> lk(mtx_);
      cv_.wait_for(lk, std::chrono::milliseconds(200),
                   [this] { return impl_->frameFresh || !running_.load(); });
      if (!running_.load()) break;
      if (!impl_->frameFresh) continue;
      img = impl_->frame;
      frameWallUs = impl_->frameWallUs;
      frameId = impl_->frameId;
      impl_->frameFresh = false;
      // 抽帧: 相邻帧基线过小反而三角化失败, 且角点匹配开销大。
      const bool use = (impl_->frameTick++ % (uint64_t)impl_->frameStride) == 0;
      if (!use) { impl_->skipStride++; continue; }
    }
    // **关键点来源: 图像角点, 不用检测框中心。**
    // 实测教训: 用检测框中心时每帧只有 1~2 个点, 且人/车自身在动、框中心随
    // 框尺寸抖动, 不是稳定图像特征。日志 540 次 "Cannot triangulate ...
    // parallax 0.999"(视差≈1.4° < 3° 门槛), 116 帧只出 2 点。
    // 视觉重建需要**静止背景上的大量角点**: goodFeaturesToTrack 每帧取数百点,
    // 分布在整幅画面, 三角化成功率与点云密度都完全不同。
    // 检测框仍照常推给 App 画框, 两条用途分开。
    cv::Mat gray;
    if (img.channels() == 3) cv::cvtColor(img, gray, cv::COLOR_BGR2GRAY);
    else gray = img;
    cv::goodFeaturesToTrack(gray, pts, impl_->maxCorners, 0.01, 8.0,
                            cv::Mat(), 3, false, 0.04);
    if (pts.size() < 8) {  // 特征太少(纯色/过曝画面)不建图
      impl_->skipCorners++;
      MAICRO_WARN("recon: [feat] too few corners=%zu (<8), frame skipped", pts.size());
      continue;
    }

    S_MaicroPosition pos{};
    S_MaicroGimbalAngles ang{};
    if (vehicle_->QueryDronePosition(pos) != 0) {
      impl_->skipPos++;
      MAICRO_WARN("recon: [pose] QueryDronePosition failed, frame skipped");
      continue;
    }
    if (vehicle_->QueryGimbalAngles(ang) != 0) {
      impl_->skipPos++;
      MAICRO_WARN("recon: [pose] QueryGimbalAngles failed, frame skipped");
      continue;
    }
    // GPS 无效会被 pm3d 内部拒收(不报错), 这里显式记录避免"静默丢帧"。
    if (std::abs(pos.latitude) < 1e-9 && std::abs(pos.longitude) < 1e-9) {
      impl_->skipGps++;
      MAICRO_WARN("recon: [pose] GPS invalid (0,0), frame skipped");
      continue;
    }
    // 基线: 与上一建图帧的位移。三角化需 >= GeometricMatcher.MinBaseline(0.5m),
    // 悬停不动时基线≈0, 无论多少角点都出不了点 —— 这是最常见的"点少"原因。
    if (impl_->hasLastPos) {
      // 经纬度是度, 必须换算成米: 1°纬度≈111320m, 1°经度≈111320*cos(lat)。
      const double dNorth = (pos.latitude - impl_->lastX) * 111320.0;
      const double dEast = (pos.longitude - impl_->lastY) * 111320.0 *
                           std::cos(pos.latitude * M_PI / 180.0);
      const double dz = pos.altitude - impl_->lastZ;
      impl_->lastBaseline = std::sqrt(dNorth * dNorth + dEast * dEast + dz * dz);
    }
    impl_->lastX = pos.latitude;
    impl_->lastY = pos.longitude;
    impl_->lastZ = pos.altitude;
    impl_->hasLastPos = true;

    pm3d::GPSData gps{pos.longitude, pos.latitude, pos.altitude};
    pm3d::GimbalData gim{(double)ang.yaw, (double)ang.roll, (double)ang.pitch};
    // 时标 = 相对本轮首帧的真实秒数(单调钟)。旧版 fid/30 假设恒定 30fps,
    // 图传丢帧/抽帧后与真实时间脱节, 雷达/IMU 对齐会漂移, 故弃用。
    const int64_t poseWallUs =
        std::chrono::duration_cast<std::chrono::microseconds>(
            std::chrono::steady_clock::now().time_since_epoch())
            .count();
    if (impl_->t0WallUs == 0) impl_->t0WallUs = poseWallUs;
    const double t = (double)(poseWallUs - impl_->t0WallUs) / 1e6;
    const auto t0 = std::chrono::steady_clock::now();
    impl_->tracking->AddNewFrame(img, pts, gps, gim, t);
    const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(
                        std::chrono::steady_clock::now() - t0).count();
    const uint64_t n = processed_.fetch_add(1) + 1;
    const uint64_t ptsNow = impl_->tracking->GetNumMapPoints();
    // 录制期: frames.csv 记录帧到达/位姿采样两个时标与相对秒, 供外接雷达对齐。
    if (recorder_ && recorder_->IsRunning())
      recorder_->OnMapFrame(frameId, frameWallUs, poseWallUs, t, ptsNow);
    const int64_t gained = (int64_t)ptsNow - (int64_t)impl_->lastPtsBefore;
    impl_->lastPtsBefore = ptsNow;
    points_.store(ptsNow);
    // 每帧汇总(前10帧逐帧, 之后每10帧): 一行看清输入->算法->产出全链路。
    // gained=0 且 baseline 小 => 飞机没动; gained=0 但 baseline 够 => 匹配/三角化问题。
    if (n <= 10 || n % 10 == 0) {
      MAICRO_INFO("recon: [map] #%llu corners=%zu baseline=%.2fm cost=%lldms "
                  "points=%llu(+%lld) state=%s | in=%llu skip(stride=%llu "
                  "feat=%llu pose=%llu gps=%llu)",
                  (unsigned long long)n, pts.size(), impl_->lastBaseline,
                  (long long)ms, (unsigned long long)ptsNow, (long long)gained,
                  pm3d::Tracking::StateNames[impl_->tracking->GetState()],
                  (unsigned long long)impl_->cbFrames,
                  (unsigned long long)impl_->skipStride,
                  (unsigned long long)impl_->skipCorners,
                  (unsigned long long)impl_->skipPos,
                  (unsigned long long)impl_->skipGps);
    }
    // 基线不足单独告警(限频): 这是"点云出不来"最常见的物理原因。
    if (impl_->hasLastPos && impl_->lastBaseline < 0.1 && n % 30 == 0) {
      MAICRO_WARN("recon: [map] baseline %.3fm too small (<0.1m) — 飞机需平移才能三角化",
                  impl_->lastBaseline);
    }
  }
#endif
}

int ReconService::SaveMap(const std::string& path) {
#ifdef MAICRO_HAS_RECON
  if (!impl_->tracking) return -1;
  std::ofstream ofs(path);
  if (!ofs.is_open()) return -2;
  // 默认 PCD 点云(局部米制坐标, CloudCompare/pcl_viewer 可直接打开);
  // 显式 .csv 后缀才输出 GPS 经纬度版本(供 GIS)。
  const bool csv = path.size() >= 4 &&
                   path.compare(path.size() - 4, 4, ".csv") == 0;
  if (csv) {
    std::vector<pm3d::GPSData> data;
    impl_->tracking->GetAllMapPoints(data);
    ofs << "# lon,lat,alt\n";
    for (const auto& g : data) {
      ofs << g.lon << "," << g.lat << "," << g.alt << "\n";
    }
    MAICRO_INFO("recon: saved %zu gps points to %s", data.size(), path.c_str());
    return (int)data.size();
  }
  std::vector<Eigen::Vector3d> pts;
  impl_->tracking->GetAllMapPointsSLAM(pts);
  ofs << "# .PCD v0.7 - Point Cloud Data file format\n"
      << "VERSION 0.7\n"
      << "FIELDS x y z\n"
      << "SIZE 4 4 4\n"
      << "TYPE F F F\n"
      << "COUNT 1 1 1\n"
      << "WIDTH " << pts.size() << "\n"
      << "HEIGHT 1\n"
      << "VIEWPOINT 0 0 0 1 0 0 0\n"
      << "POINTS " << pts.size() << "\n"
      << "DATA ascii\n";
  ofs.precision(6);
  for (const auto& p : pts) {
    ofs << p.x() << " " << p.y() << " " << p.z() << "\n";
  }
  MAICRO_INFO("recon: saved %zu points (pcd) to %s", pts.size(), path.c_str());
  return (int)pts.size();
#else
  (void)path;
  return -3;
#endif
}

}  // namespace maicro
