#include "recon/ReconService.h"

#include "MaicroLogger.inl"
#include "vision/VisionService.h"
#include "vision/VisionTypes.h"

#ifdef MAICRO_HAS_RECON
#include <opencv2/core.hpp>
#include <opencv2/imgproc.hpp>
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
  // 最近一次检测框中心, 作为建图关键点
  std::vector<cv::Point2f> points;
  std::mutex ptsMtx;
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
  if (!running_.load() || !bgr || w <= 0 || h <= 0) return;
  std::lock_guard<std::mutex> lk(mtx_);
  // 收包线程: 只拷贝入槽, 立即返回
  impl_->frame = cv::Mat(h, w, CV_8UC3, const_cast<uint8_t*>(bgr)).clone();
  impl_->frameId = fid;
  impl_->frameFresh = true;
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
  configPath_ = configPath;
  running_.store(true);
  worker_ = std::thread(&ReconService::Loop, this);
  MAICRO_INFO("recon: started, config=%s", configPath.c_str());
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
  MAICRO_INFO("recon: stopped, frames=%llu points=%llu",
              (unsigned long long)processed_.load(),
              (unsigned long long)points_.load());
}

void ReconService::Loop() {
#ifdef MAICRO_HAS_RECON
  while (running_.load()) {
    cv::Mat img;
    std::vector<cv::Point2f> pts;
    {
      std::unique_lock<std::mutex> lk(mtx_);
      cv_.wait_for(lk, std::chrono::milliseconds(200),
                   [this] { return impl_->frameFresh || !running_.load(); });
      if (!running_.load()) break;
      if (!impl_->frameFresh) continue;
      img = impl_->frame;
      impl_->frameFresh = false;
    }
    {
      std::lock_guard<std::mutex> lk(impl_->ptsMtx);
      pts = impl_->points;
    }
    if (pts.empty()) continue;  // 无关键点不建图

    S_MaicroPosition pos{};
    S_MaicroGimbalAngles ang{};
    if (vehicle_->QueryDronePosition(pos) != 0) continue;
    if (vehicle_->QueryGimbalAngles(ang) != 0) continue;

    pm3d::GPSData gps{pos.longitude, pos.latitude, pos.altitude};
    pm3d::GimbalData gim{(double)ang.yaw, (double)ang.roll, (double)ang.pitch};
    const double t = (double)impl_->frameId / 30.0;
    impl_->tracking->AddNewFrame(img, pts, gps, gim, t);
    processed_.fetch_add(1);
    points_.store(impl_->tracking->GetNumMapPoints());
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
