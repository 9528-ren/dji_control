#include "record/RecorderService.h"

#include <errno.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <unistd.h>

#include <chrono>
#include <cstdio>
#include <cstring>
#include <ctime>

#include "MaicroLogger.inl"
#include "dji_perception.h"
#include "recon/ReconService.h"
#include "record/CdrBuf.h"
#include "record/McapWriter.h"

namespace maicro {
namespace {

int64_t SteadyUs() {
  return std::chrono::duration_cast<std::chrono::microseconds>(
             std::chrono::steady_clock::now().time_since_epoch())
      .count();
}

bool EnsureDirRecursive(const std::string& path) {
  if (path.empty()) return false;
  std::string cur;
  size_t i = 0;
  if (path[0] == '/') { cur = "/"; i = 1; }
  while (i <= path.size()) {
    size_t p = path.find('/', i);
    if (p == std::string::npos) p = path.size();
    if (p > i) {
      cur += path.substr(i, p - i);
      if (mkdir(cur.c_str(), 0755) != 0 && errno != EEXIST) return false;
      cur += "/";
    }
    i = p + 1;
  }
  struct stat st {};
  return stat(path.c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}

struct Channel {
  FILE* f = nullptr;
  uint64_t rows = 0;
};

// 文件级状态: 车辆层回调线程(WriteLine)与建图线程(OnMapFrame)并发写入,
// recMtx 只保护文件指针与计数, 与 telemetryMutex 无嵌套(先放锁再进来)。
Channel ch[REC_CH_COUNT];
std::mutex recMtx;
std::atomic<bool> recActive{false};
std::atomic<uint64_t> recRows{0};
int64_t recStartSteadyUs = 0;

const char* kFileNames[REC_CH_COUNT] = {
    "imu.csv", "quat.csv", "gimbal.csv", "pos_fused.csv",
    "rtk_pos.csv", "rtk_info.csv", "gps_details.csv", "frames.csv"};

const char* kHeaders[REC_CH_COUNT] = {
    "# pc_ms,pc_us,wall_us,sync_2p5ms,sync_ns,sync_reset_2p5ms,sync_index,"
    "sync_flag,q0,q1,q2,q3,ax_g,ay_g,az_g,gx_rads,gy_rads,gz_rads\n"
    "# sync_2p5ms=-1: no HARD_SYNC (M400 etc). Row = ACCELERATION_RAW +"
    " ANGULAR_RATE_RAW @50Hz paired by PSDK ts (FRD body frame, accel g,"
    " gyro rad/s); quat from QUATERNION 50Hz latest sample.\n",
    "# pc_ms,pc_us,wall_us,q0,q1,q2,q3\n",
    "# pc_ms,pc_us,wall_us,pitch_deg,roll_deg,yaw_deg\n",
    "# pc_ms,pc_us,wall_us,lon_deg,lat_deg,alt_wgs84_m,sats\n",
    "# pc_ms,pc_us,wall_us,lon_deg,lat_deg,hfsl_m\n",
    "# pc_ms,pc_us,wall_us,solution_raw\n",
    "# pc_ms,pc_us,wall_us,hdop,pdop,fix,vacc_mm,hacc_mm,sacc_cmps,"
    "gps_used,glonass_used,total_used\n",
    "# frame_id,frame_wall_us,pose_wall_us,t_rel_sec,points_total\n"};

void CloseChannelsLocked() {
  for (auto& c : ch) {
    if (c.f) { fclose(c.f); c.f = nullptr; }
  }
}

// ---- ROS2 bag(MCAP) 辅助 ----
// ROS2 .msg 定义原文内嵌为 schema(encoding=ros2msg), 读取端无需预装消息包。
// 依赖定义用 "MSG: pkg/msg/Type" 分隔串接(rosbag2 动态类型解析要求自包含)。
const char kTimeDef[] =
    "MSG: builtin_interfaces/msg/Time\n"
    "int32 sec\n"
    "uint32 nanosec\n";
const char kHeaderDef[] =
    "MSG: std_msgs/msg/Header\n"
    "builtin_interfaces/Time stamp\n"
    "string frame_id\n";
const char kQuatDef[] =
    "MSG: geometry_msgs/msg/Quaternion\n"
    "float64 x\n"
    "float64 y\n"
    "float64 z\n"
    "float64 w\n";
const char kVec3Def[] =
    "MSG: geometry_msgs/msg/Vector3\n"
    "float64 x\n"
    "float64 y\n"
    "float64 z\n";

std::string ConcatDefs(const char* main, const char* a, const char* b = nullptr,
                       const char* c = nullptr, const char* d = nullptr) {
  // rosbag2 标准格式: 依赖块前加恰好 80 个 '=' 分隔线, 解析器据此拆分 MSG: 块。
  const std::string sep = "\n" + std::string(80, '=') + "\n";
  std::string s = main;
  if (a) { s += sep; s += a; }
  if (b) { s += sep; s += b; }
  if (c) { s += sep; s += c; }
  if (d) { s += sep; s += d; }
  return s;
}

const char kImuMain[] =
    "# HARD_SYNC 400Hz, or M400 fallback: ACCELERATION_RAW+ANGULAR_RATE_RAW"
    " 50Hz paired (no /m3/hard_sync then).\n"
    "# orientation: q0=w,q1=x,q2=y,q3=z (FRD->NED, Hamilton).\n"
    "# angular_velocity rad/s; linear_acceleration m/s^2 SPECIFIC FORCE.\n"
    "# M400 fallback: ACCELERATION_RAW is gravity-removed linear accel;\n"
    "# gravity restored here via attitude quat: f = a_lin - R(q)^T*(0,0,g).\n"
    "# FRD z-down: at rest f ~= (0,0,-9.81). FAST-LIO2 gravity init handles\n"
    "# the sign. CSV keeps the raw gravity-removed values.\n"
    "std_msgs/Header header\n"
    "geometry_msgs/Quaternion orientation\n"
    "float64[9] orientation_covariance\n"
    "geometry_msgs/Vector3 angular_velocity\n"
    "float64[9] angular_velocity_covariance\n"
    "geometry_msgs/Vector3 linear_acceleration\n"
    "float64[9] linear_acceleration_covariance\n";
const char kQuatStampedMain[] =
    "std_msgs/Header header\n"
    "geometry_msgs/Quaternion quaternion\n";
const char kVec3StampedMain[] =
    "std_msgs/Header header\n"
    "geometry_msgs/Vector3 vector\n";
const char kNavSatFixMain[] =
    "uint8 COVARIANCE_TYPE_UNKNOWN=0\n"
    "uint8 COVARIANCE_TYPE_APPROXIMATED=1\n"
    "uint8 COVARIANCE_TYPE_DIAGONAL_KNOWN=2\n"
    "uint8 COVARIANCE_TYPE_KNOWN=3\n"
    "std_msgs/Header header\n"
    "sensor_msgs/NavSatStatus status\n"
    "float64 latitude\n"
    "float64 longitude\n"
    "float64 altitude\n"
    "float64[9] position_covariance\n"
    "uint8 position_covariance_type\n";
const char kNavSatStatusDef[] =
    "MSG: sensor_msgs/msg/NavSatStatus\n"
    "int8 STATUS_NO_FIX=-1\n"
    "int8 STATUS_FIX=0\n"
    "int8 STATUS_SBAS_FIX=1\n"
    "int8 STATUS_GBAS_FIX=2\n"
    "uint16 SERVICE_GPS=1\n"
    "uint16 SERVICE_GLONASS=2\n"
    "uint16 SERVICE_COMPASS=4\n"
    "uint16 SERVICE_GALILEO=8\n"
    "int8 status\n"
    "uint16 service\n";
const char kUInt8Main[] = "uint8 data\n";
const char kHardSyncMain[] =
    "# DJI 400Hz hardware sync pulse time for external sensor alignment.\n"
    "# pulse_time = time2p5ms * 2.5ms + time1ns * 1e-9 (FC clock).\n"
    "std_msgs/Header header\n"
    "uint32 time2p5ms\n"
    "uint32 time1ns\n"
    "uint32 reset_time2p5ms\n"
    "uint32 index\n"
    "uint32 flag\n";
const char kGpsDetailsMain[] =
    "# DJI GPS_DETAILS raw. fix: 0=no,1=2D,2=3D,3=SBAS,4=DGPS,5=RTK float,"
    "6=RTK fix.\n"
    "# vacc/hacc in mm, sacc in cm/s.\n"
    "std_msgs/Header header\n"
    "float64 hdop\n"
    "float64 pdop\n"
    "float64 fix\n"
    "float64 vacc_mm\n"
    "float64 hacc_mm\n"
    "float64 sacc_cmps\n"
    "uint32 gps_used\n"
    "uint32 glonass_used\n"
    "uint32 total_used\n";
const char kPointCloud2Main[] =
    "std_msgs/Header header\n"
    "uint32 height\n"
    "uint32 width\n"
    "sensor_msgs/PointField[] fields\n"
    "bool is_bigendian\n"
    "uint32 point_step\n"
    "uint32 row_step\n"
    "uint8[] data\n"
    "bool is_dense\n";
const char kPointFieldDef[] =
    "MSG: sensor_msgs/msg/PointField\n"
    "uint8 INT8=1\n"
    "uint8 UINT8=2\n"
    "uint8 INT16=3\n"
    "uint8 UINT16=4\n"
    "uint8 INT32=5\n"
    "uint8 UINT32=6\n"
    "uint8 FLOAT32=7\n"
    "uint8 FLOAT64=8\n"
    "string name\n"
    "uint32 offset\n"
    "uint8 datatype\n"
    "uint32 count\n";

const char* kBagTopics[REC_CH_COUNT] = {
    "/m3/imu", "/m3/attitude", "/m3/gimbal", "/m3/pos_fused",
    "/m3/rtk_pos", "/m3/rtk_info", "/m3/gps_details", nullptr};

void Cov9(CdrBuf& b, double first) {
  b.F64(first);
  for (int i = 1; i < 9; ++i) b.F64(0.0);
}

/// 读回 SaveMap 生成的 ascii PCD(x y z), 转 float32 点数组。
bool ReadPcdXyz(const std::string& path, std::vector<float>& xyz) {
  FILE* f = fopen(path.c_str(), "r");
  if (!f) return false;
  char line[256];
  bool data = false;
  while (fgets(line, sizeof(line), f)) {
    if (!data) {
      if (strncmp(line, "DATA ascii", 10) == 0) data = true;
      continue;
    }
    float x, y, z;
    if (sscanf(line, "%f %f %f", &x, &y, &z) == 3) {
      xyz.push_back(x);
      xyz.push_back(y);
      xyz.push_back(z);
    }
  }
  fclose(f);
  return true;
}

}  // namespace

RecorderService::RecorderService() = default;
RecorderService::~RecorderService() { Stop(); }

// ---- ROS2 bag(MCAP) 双输出 ----
// bag 失败只降级(仅 CSV), 不影响录制主流程。调用方持 recMtx。

void RecorderService::OpenBagLocked(const std::string& dir) {
  bag_.reset(new McapWriter());
  for (int i = 0; i < REC_CH_COUNT; ++i) bagCh_[i] = 0;
  if (!bag_->Open(dir + "/recording.mcap")) {
    MAICRO_WARN("rec: mcap open failed, csv only");
    bag_.reset();
    return;
  }
  // schema id: 1 imu, 2 quatStamped, 3 vec3Stamped, 4 navsatfix,
  //            5 uint8, 6 gpsdetails, 7 pointcloud2
  bag_->AddSchema("sensor_msgs/msg/Imu",
                  ConcatDefs(kImuMain, kHeaderDef, kQuatDef, kVec3Def, kTimeDef));
  bag_->AddSchema("geometry_msgs/msg/QuaternionStamped",
                  ConcatDefs(kQuatStampedMain, kHeaderDef, kQuatDef, kTimeDef));
  bag_->AddSchema("geometry_msgs/msg/Vector3Stamped",
                  ConcatDefs(kVec3StampedMain, kHeaderDef, kVec3Def, kTimeDef));
  bag_->AddSchema("sensor_msgs/msg/NavSatFix",
                  ConcatDefs(kNavSatFixMain, kNavSatStatusDef, kHeaderDef, kTimeDef));
  bag_->AddSchema("std_msgs/msg/UInt8", kUInt8Main);
  bag_->AddSchema("m3_msgs/msg/GpsDetails",
                  ConcatDefs(kGpsDetailsMain, kHeaderDef, kTimeDef));
  bag_->AddSchema("sensor_msgs/msg/PointCloud2",
                  ConcatDefs(kPointCloud2Main, kPointFieldDef, kHeaderDef, kTimeDef));
  bag_->AddSchema("m3_msgs/msg/HardSync",
                  ConcatDefs(kHardSyncMain, kHeaderDef, kTimeDef));
  const uint16_t schemaOf[REC_CH_COUNT] = {1, 2, 3, 4, 4, 5, 6, 0};
  for (int i = 0; i < REC_CH_COUNT; ++i) {
    if (!kBagTopics[i]) continue;  // frames 通道不进 bag
    bagCh_[i] = bag_->AddChannel(kBagTopics[i], schemaOf[i]);
  }
  // IMU 行同时发一条硬件同步时标(雷达对齐关键), 点云通道 Stop 时写快照。
  hardSyncCh_ = bag_->AddChannel("/m3/hard_sync", 8);
  mapPointsCh_ = bag_->AddChannel("/m3/map_points", 7);
  // 机身激光雷达原始点云(Perception 订阅, 非视觉重建)。
  lidarCh_ = bag_->AddChannel("/m3/lidar_points", 7);
}

void RecorderService::EmitBagLocked(int channel, const char* line) {
  if (!bag_ || channel < 0 || channel >= REC_CH_COUNT) return;
  uint16_t cid = bagCh_[channel];
  if (!cid) return;
  unsigned pcMs, pcUs;
  long long wallUs;
  if (sscanf(line, "%u,%u,%lld,", &pcMs, &pcUs, &wallUs) != 3) return;
  const char* body = line;
  for (int i = 0; i < 3; ++i) {
    body = strchr(body, ',');
    if (!body) return;
    ++body;
  }
  // 墙钟锚点外推: bag 时间戳 = UTC ns(与 meta.json 锚点一致)。
  int64_t dUs = wallUs - bagStartSteadyUs_;
  if (dUs < 0) dUs = 0;
  uint64_t ns = bagUtcStartNs_ + (uint64_t)dUs * 1000ULL;
  CdrBuf b;
  switch (channel) {
    case REC_IMU: {
      int s2;  // -1 = M400 降级行(raw accel+gyro 50Hz), 无硬件同步时标
      unsigned sns, srst, sidx, sflag;
      float q0, q1, q2, q3, ax, ay, az, gx, gy, gz;
      if (sscanf(body, "%d,%u,%u,%u,%u,%f,%f,%f,%f,%f,%f,%f,%f,%f,%f",
                 &s2, &sns, &srst, &sidx, &sflag, &q0, &q1, &q2, &q3, &ax,
                 &ay, &az, &gx, &gy, &gz) != 15)
        return;
      b.Header(ns, "imu_link");
      b.F64(q1); b.F64(q2); b.F64(q3); b.F64(q0);  // x y z w
      Cov9(b, -1.0);  // covariance[0]=-1: ROS 约定"无估计"
      b.F64(gx); b.F64(gy); b.F64(gz);
      Cov9(b, -1.0);
      const double g = 9.80665;
      double fax = ax * g, fay = ay * g, faz = az * g;
      if (s2 < 0) {
        // M400 降级行: ACCELERATION_RAW 已去重力(静止时≈0, 10:20 实录证实)。
        // FAST-LIO2 需比力: f = a_lin - R(q)^T * g_ned, g_ned=(0,0,+g)(NED z下)。
        // q: Hamilton wxyz, FRD->NED(官方注释); 静止时 f≈(0,0,-g)。
        const double qw = q0, qx = q1, qy = q2, qz = q3;
        const double r02 = 2.0 * (qx * qz + qw * qy);
        const double r12 = 2.0 * (qy * qz - qw * qx);
        const double r22 = qw * qw - qx * qx - qy * qy + qz * qz;
        fax -= r02 * g;
        fay -= r12 * g;
        faz -= r22 * g;
      }
      b.F64(fax); b.F64(fay); b.F64(faz);
      Cov9(b, -1.0);
      if (hardSyncCh_ && s2 >= 0) {
        CdrBuf h;
        h.Header(ns, "fc_sync");
        h.U32((unsigned)s2); h.U32(sns); h.U32(srst); h.U32(sidx); h.U32(sflag);
        bag_->WriteMessage(hardSyncCh_, ns, ns, h.data(), h.size());
      }
      break;
    }
    case REC_QUAT: {
      float q0, q1, q2, q3;
      if (sscanf(body, "%f,%f,%f,%f", &q0, &q1, &q2, &q3) != 4) return;
      b.Header(ns, "base_link");
      b.F64(q1); b.F64(q2); b.F64(q3); b.F64(q0);
      break;
    }
    case REC_GIMBAL: {
      float p, r, y;
      if (sscanf(body, "%f,%f,%f", &p, &r, &y) != 3) return;
      b.Header(ns, "gimbal_link");
      b.F64(p); b.F64(r); b.F64(y);  // 原始角值(度), 语义见 CSV 头
      break;
    }
    case REC_POS: {
      double lon, lat, alt;
      unsigned sats;
      if (sscanf(body, "%lf,%lf,%lf,%u", &lon, &lat, &alt, &sats) != 4) return;
      b.Header(ns, "gps");
      b.U8(0);   // NavSatStatus.status(int8): STATUS_FIX(有融合解)
      b.U16(1);  // NavSatStatus.service(uint16): SERVICE_GPS
      b.F64(lat); b.F64(lon); b.F64(alt);
      Cov9(b, 0.0);
      b.U8(0);  // covariance_type UNKNOWN
      break;
    }
    case REC_RTK_POS: {
      double lon, lat, hfsl;
      if (sscanf(body, "%lf,%lf,%lf", &lon, &lat, &hfsl) != 3) return;
      b.Header(ns, "gps");
      b.U8(0);   // status: STATUS_FIX
      b.U16(1);  // service: SERVICE_GPS
      b.F64(lat); b.F64(lon); b.F64(hfsl);
      Cov9(b, 0.0);
      b.U8(0);
      break;
    }
    case REC_RTK_INFO: {
      unsigned sol;
      if (sscanf(body, "%u", &sol) != 1) return;
      b.U8((uint8_t)sol);  // std_msgs/UInt8 无 header
      break;
    }
    case REC_GPS: {
      double hdop, pdop, fix, vacc, hacc, sacc;
      unsigned gu, glu, tu;
      if (sscanf(body, "%lf,%lf,%lf,%lf,%lf,%lf,%u,%u,%u", &hdop, &pdop,
                 &fix, &vacc, &hacc, &sacc, &gu, &glu, &tu) != 9)
        return;
      b.Header(ns, "gps");
      b.F64(hdop); b.F64(pdop); b.F64(fix);
      b.F64(vacc); b.F64(hacc); b.F64(sacc);
      b.U32(gu); b.U32(glu); b.U32(tu);
      break;
    }
    default:
      return;
  }
  bag_->WriteMessage(cid, ns, ns, b.data(), b.size());
}

void RecorderService::AppendMapPointsToBagLocked(const std::string& pcdPath) {
  if (!bag_ || !mapPointsCh_) return;
  std::vector<float> xyz;
  if (!ReadPcdXyz(pcdPath, xyz) || xyz.empty()) return;
  uint32_t n = (uint32_t)(xyz.size() / 3);
  uint64_t ns = bagUtcStartNs_ +
                (uint64_t)(SteadyUs() - bagStartSteadyUs_) * 1000ULL;
  CdrBuf b;
  b.Header(ns, "map");
  b.U32(1);   // height
  b.U32(n);   // width
  b.U32(3);   // fields 数
  const char* names[3] = {"x", "y", "z"};
  for (int i = 0; i < 3; ++i) {
    b.Str(names[i]);
    b.U32((uint32_t)(i * 4));  // offset
    b.U8(7);                   // datatype FLOAT32
    b.U32(1);                  // count
  }
  b.U8(0);          // is_bigendian
  b.U32(12);        // point_step
  b.U32(n * 12);    // row_step
  b.ByteSeq(xyz.data(), (uint32_t)(xyz.size() * sizeof(float)));
  b.U8(1);          // is_dense
  bag_->WriteMessage(mapPointsCh_, ns, ns, b.data(), b.size());
}

// ---- 机身原始激光雷达(Perception T_DjiLidarFrame) ----
// 原始帧整帧备份到 lidar_points.bin([wall_us u64][len u32][帧字节]), 供精确
// 逐包时标/位姿后处理; bag 内转 FAST-LIO2 可直接消费的 PointCloud2:
//   字段 x y z(f32) intensity(f32) ring(u16) time(f32), step=24,
//   对应 FAST-LIO2 velodyne_ros::Point(lidar_type=VELO16, time_unit=SEC)。
//   time=相对帧首点秒偏移(逐包 ns 时戳, 供 FAST-LIO2 自身运动补偿/去畸变);
//   仅保留 label==0 物体点且坐标有限、距离>0.1m(is_dense=true);
//   跳过 dataType=40 的 IMU 包(非点云); header.stamp=帧首点时刻。
void RecorderService::OnLidarFrame(const uint8_t* buf, uint32_t len,
                                   int64_t wallUs) {
  if (!recActive.load() || !buf || len < sizeof(T_DjiLidarFrame)) return;
  std::lock_guard<std::mutex> lock(recMtx);
  if (!recActive.load()) return;
  if (lidarRaw_) {
    const uint64_t w = (uint64_t)wallUs;
    fwrite(&w, sizeof(w), 1, lidarRaw_);
    fwrite(&len, sizeof(len), 1, lidarRaw_);
    fwrite(buf, 1, len, lidarRaw_);
    if ((lidarFrames_ & 0x1F) == 0) fflush(lidarRaw_);
  }
  EmitLidarFrameLocked(buf, len, wallUs);
}

void RecorderService::EmitLidarFrameLocked(const uint8_t* buf, uint32_t len,
                                           int64_t wallUs) {
  (void)len;  // 调用方已校验 >= sizeof(T_DjiLidarFrame)
  if (!bag_ || !lidarCh_) return;
  // packed 结构直接按指针读, 避免 ~850KB 栈拷贝。
  const T_DjiLidarFrame* fr = reinterpret_cast<const T_DjiLidarFrame*>(buf);
  const uint16_t pkgNum =
      fr->pkgNum > DJI_LIDAR_PKG_BUFFER_NUM ? DJI_LIDAR_PKG_BUFFER_NUM
                                            : fr->pkgNum;
  // 点布局(FAST-LIO2 velodyne_ros::Point, EIGEN_ALIGN16 前 24 字节):
  //   x0 y4 z8 intensity12 (f32) pad16-17 ring18 (u16) time20 (f32 秒偏移)。
  const uint32_t kStep = 24;
  const float kBlind2 = 0.01f;  // 0.1m 盲区平方, 滤近距无效点
  std::vector<uint8_t> data;
  data.reserve((size_t)pkgNum * DJI_PTS_NUM_PER_PKG * kStep);
  uint32_t n = 0;
  // 帧首点时基: 首个点云包的 ns 时戳(timeType 0=雷达开机钟 1/2/3=同步钟,
  // 均单调可比); 无效时退回帧头 timeStampNs。逐点偏移=包时戳差+包内均匀插值。
  uint64_t t0Ns = fr->timeStampNs;
  bool haveT0 = false;
  double tBase = 0.0;
  for (uint16_t p = 0; p < pkgNum; ++p) {
    const auto& pkg = fr->pkgs[p];
    // dataType 低4位: 1/2/3/4=点云, 40(0x28,低4位8)=IMU 包, 跳过。
    const uint8_t dtype = pkg.header.dataType & 0x0F;
    if (dtype == 8) continue;
    uint16_t dot = pkg.header.dotNum;
    if (dot > DJI_PTS_NUM_PER_PKG) dot = DJI_PTS_NUM_PER_PKG;
    // timeInterval[0.1us] 实测≈整包采样周期(1822->182.2us, 与相邻包 ns
    // 时戳差 184us 一致), 逐点步长须除以点数(96 点≈1.9us/点)。
    const double dt =
        dot > 0 ? (double)pkg.header.timeInterval * 1e-7 / (double)dot : 0.0;
    double tPkg = tBase;
    if (pkg.header.timeStamp != 0) {
      if (!haveT0) { t0Ns = pkg.header.timeStamp; haveT0 = true; }
      if (pkg.header.timeStamp >= t0Ns)
        tPkg = (double)(pkg.header.timeStamp - t0Ns) * 1e-9;
    }
    for (uint16_t i = 0; i < dot; ++i) {
      const auto& pt = pkg.points[i];
      if (pt.label != 0) continue;  // 只留物体点(滤 noise/unknown/no_return)
      const float r2 = pt.x * pt.x + pt.y * pt.y + pt.z * pt.z;
      if (!(r2 > kBlind2) || !(r2 < 1e8f)) continue;  // 含 NaN/Inf 剔除
      size_t off = data.size();
      data.resize(off + kStep, 0);
      uint8_t* d = data.data() + off;
      memcpy(d + 0, &pt.x, 4);
      memcpy(d + 4, &pt.y, 4);
      memcpy(d + 8, &pt.z, 4);
      const float inten = (float)pt.intensity;
      memcpy(d + 12, &inten, 4);
      const uint16_t ringU = (uint16_t)(p % 64);
      memcpy(d + 18, &ringU, 2);
      const float t = (float)(tPkg + (double)i * dt);
      memcpy(d + 20, &t, 4);
      ++n;
    }
    tBase = tPkg + (double)dot * dt;  // 无包时戳时的递推兜底
  }
  if (n == 0) return;
  // header.stamp = 帧首点时刻(与逐点 time 偏移同基准)。雷达钟与载荷钟差
  // 未知: 首帧到达≈末点采集完成, 用 wallUs-帧时长 标定帧首墙钟(消整帧延迟),
  // 之后帧间相对时序保持雷达原生 ns 精度。
  if (!lidarClkOffsetInit_) {
    lidarClkOffsetUs_ =
        wallUs - (int64_t)(tBase * 1e6) - (int64_t)(t0Ns / 1000ULL);
    lidarClkOffsetInit_ = true;
  }
  int64_t frameWallUs = (int64_t)(t0Ns / 1000ULL) + lidarClkOffsetUs_;
  int64_t dUs = frameWallUs - bagStartSteadyUs_;
  if (dUs < 0) dUs = 0;
  const uint64_t ns = bagUtcStartNs_ + (uint64_t)dUs * 1000ULL;
  CdrBuf b;
  b.Header(ns, "lidar_link");  // 雷达坐标系原始点(米), 未做位姿变换
  b.U32(1);   // height
  b.U32(n);   // width
  b.U32(6);   // fields 数
  const char* names[6] = {"x", "y", "z", "intensity", "ring", "time"};
  const uint32_t offsets[6] = {0, 4, 8, 12, 18, 20};
  const uint8_t types[6] = {7, 7, 7, 7, 4, 7};  // FLOAT32 / UINT16
  for (int i = 0; i < 6; ++i) {
    b.Str(names[i]);
    b.U32(offsets[i]);
    b.U8(types[i]);
    b.U32(1);
  }
  b.U8(0);              // is_bigendian
  b.U32(kStep);         // point_step
  b.U32(n * kStep);     // row_step
  b.ByteSeq(data.data(), (uint32_t)data.size());
  b.U8(1);              // is_dense=true: 已滤无效点
  bag_->WriteMessage(lidarCh_, ns, ns, b.data(), b.size());
  ++lidarFrames_;
  lidarPoints_ += n;
}

void RecorderService::CloseBagLocked(const std::string& dir) {
  if (!bag_) return;
  bag_->Close();
  std::string yaml = bag_->MetadataYaml("recording.mcap");
  FILE* yf = fopen((dir + "/metadata.yaml").c_str(), "w");
  if (yf) {
    fputs(yaml.c_str(), yf);
    fclose(yf);
  }
  MAICRO_INFO("rec: mcap closed dir=%s", dir.c_str());
  bag_.reset();
}

int RecorderService::Start(const std::string& baseDir) {
  std::lock_guard<std::mutex> mtx(mtx_);
  if (active_.load()) return 0;
  if (!vehicle_) {
    MAICRO_ERROR("rec: no vehicle");
    return -1;
  }
  char stamp[32];
  time_t now = time(nullptr);
  struct tm tmv {};
  gmtime_r(&now, &tmv);
  strftime(stamp, sizeof(stamp), "%Y%m%d_%H%M%S", &tmv);
  std::string dir = baseDir + "/rec_" + stamp;
  if (!EnsureDirRecursive(dir)) {
    MAICRO_ERROR("rec: mkdir %s failed", dir.c_str());
    return -2;
  }
  {
    std::lock_guard<std::mutex> lock(recMtx);
    recStartSteadyUs = SteadyUs();
    recRows.store(0);
    bool ok = true;
    for (int i = 0; i < REC_CH_COUNT; ++i) {
      ch[i].rows = 0;
      std::string p = dir + "/" + kFileNames[i];
      ch[i].f = fopen(p.c_str(), "w");
      if (!ch[i].f) {
        MAICRO_ERROR("rec: open %s failed", p.c_str());
        ok = false;
        break;
      }
      fputs(kHeaders[i], ch[i].f);
    }
    if (!ok) {
      CloseChannelsLocked();
      return -2;
    }
    // meta: 墙钟起点 + 单调钟起点, 供后处理把 pc 时钟外推到 GPS 周/UTC。
    struct timespec rt {};
    clock_gettime(CLOCK_REALTIME, &rt);
    bagUtcStartNs_ = (uint64_t)rt.tv_sec * 1000000000ULL + (uint64_t)rt.tv_nsec;
    bagStartSteadyUs_ = recStartSteadyUs;
    OpenBagLocked(dir);  // ROS2 bag 双输出(失败自动降级仅 CSV)
    lidarFrames_ = 0;
    lidarPoints_ = 0;
    lidarClkOffsetInit_ = false;
    lidarClkOffsetUs_ = 0;
    lidarRaw_ = fopen((dir + "/lidar_points.bin").c_str(), "wb");
    if (!lidarRaw_) MAICRO_WARN("rec: lidar raw backup open failed");
    FILE* mf = fopen((dir + "/meta.json").c_str(), "w");
    if (mf) {
      fprintf(mf,
              "{\n \"start_utc_epoch\": %lld,\n \"start_utc\": \"%s\",\n"
              " \"start_steady_us\": %lld,\n"
              " \"timebase\": \"pc_ms/pc_us = PSDK T_DjiDataTimestamp (FC"
              " clock); wall_us = payload CLOCK_MONOTONIC us\",\n"
              " \"imu_sync\": \"sync_2p5ms*2.5ms + sync_ns*1e-9 = 400Hz"
              " hardware sync pulse time; sync_2p5ms=-1 means no HARD_SYNC"
              " (M400): ACCELERATION_RAW+ANGULAR_RATE_RAW 50Hz paired by"
              " pc_ms/pc_us\",\n"
              " \"fastlio2\": \"/m3/imu = specific force m/s^2 (gravity"
              " restored from quat for M400 fallback; CSV keeps raw"
              " gravity-removed accel). /m3/lidar_points = PointCloud2"
              " x,y,z,intensity(f32) ring(u16) time(f32,s rel. frame"
              " start), step 24, label==0 only, is_dense; use lidar_type"
              " VELO16, time_unit SEC, scan_line 64, timestamp_unit 0."
              " Extrinsics lidar->bodyIMU: quat wxyz"
              " [0.0124277,-0.7083339,-0.70558153,0.01622773], xyz"
              " [0.12922,0,-0.234352]\",\n \"version\": 1\n}\n",
              (long long)rt.tv_sec, stamp, (long long)recStartSteadyUs);
      fclose(mf);
    }
    recActive.store(true);
  }
  dir_ = dir;
  startSteadyUs_ = recStartSteadyUs;
  rows_.store(0);
  active_.store(true);
  int rc = vehicle_->StartRecordTap(
      [](void* ctx, int channel, const char* line) {
        static_cast<RecorderService*>(ctx)->WriteLine(channel, line);
      },
      this);
  // 原始雷达点云: 机型不支持只丢雷达通道, 其余照常录。
  const int64_t lrc = vehicle_->StartLidarTap(
      [](void* ctx, const uint8_t* buf, uint32_t len, int64_t wallUs) {
        static_cast<RecorderService*>(ctx)->OnLidarFrame(buf, len, wallUs);
      },
      this);
  if (lrc != 0)
    MAICRO_WARN("rec: lidar tap unavailable rc=%lld (other channels still "
                "record)", (long long)lrc);
  if (rc != 0) {
    MAICRO_ERROR("rec: record tap unavailable rc=%d", rc);
    active_.store(false);
    recActive.store(false);
    vehicle_->StopLidarTap();
    std::lock_guard<std::mutex> lock(recMtx);
    CloseChannelsLocked();
    if (lidarRaw_) { fclose(lidarRaw_); lidarRaw_ = nullptr; }
    CloseBagLocked(dir);
    return -1;
  }
  MAICRO_INFO("rec: started dir=%s", dir.c_str());
  return 0;
}

int RecorderService::Stop() {
  std::lock_guard<std::mutex> mtx(mtx_);
  if (!active_.load()) return 0;
  active_.store(false);
  recActive.store(false);
  if (vehicle_) vehicle_->StopRecordTap();
  if (vehicle_) vehicle_->StopLidarTap();
  // 建图在运行: 先把点云与 GPS 版点云存进同一录制目录, 再停建图。
  int saved = 0;
  if (recon_ && recon_->IsRunning()) {
    int n = recon_->SaveMap(dir_ + "/map_points.pcd");
    recon_->SaveMap(dir_ + "/map_points_gps.csv");
    recon_->Stop();
    saved = n > 0 ? n : 0;
  }
  uint64_t total = 0;
  {
    std::lock_guard<std::mutex> lock(recMtx);
    for (const auto& c : ch) total += c.rows;
    MAICRO_INFO("rec: rows imu=%llu quat=%llu gimbal=%llu pos=%llu rtk=%llu "
                "rtkinfo=%llu gps=%llu frames=%llu",
                (unsigned long long)ch[REC_IMU].rows,
                (unsigned long long)ch[REC_QUAT].rows,
                (unsigned long long)ch[REC_GIMBAL].rows,
                (unsigned long long)ch[REC_POS].rows,
                (unsigned long long)ch[REC_RTK_POS].rows,
                (unsigned long long)ch[REC_RTK_INFO].rows,
                (unsigned long long)ch[REC_GPS].rows,
                (unsigned long long)ch[REC_FRAMES].rows);
    CloseChannelsLocked();
    if (lidarRaw_) { fclose(lidarRaw_); lidarRaw_ = nullptr; }
    // bag 收尾: 点云最终快照入 bag → DataEnd/Summary/Footer → metadata.yaml。
    if (bag_) {
      if (saved > 0) AppendMapPointsToBagLocked(dir_ + "/map_points.pcd");
      CloseBagLocked(dir_);
    }
  }
  rows_.store(total);
  MAICRO_INFO("rec: stopped dir=%s rows=%llu lidar_frames=%llu lidar_points=%llu"
              " map_points=%d", dir_.c_str(), (unsigned long long)total,
              (unsigned long long)lidarFrames_,
              (unsigned long long)lidarPoints_, saved);
  return (int)lidarPoints_;
}

uint32_t RecorderService::ElapsedSec() const {
  if (!active_.load() || startSteadyUs_ == 0) return 0;
  return (uint32_t)((SteadyUs() - startSteadyUs_) / 1000000);
}

void RecorderService::WriteLine(int channel, const char* line) {
  if (!recActive.load() || channel < 0 || channel >= REC_CH_COUNT || !line)
    return;
  std::lock_guard<std::mutex> lock(recMtx);
  if (!ch[channel].f) return;
  fputs(line, ch[channel].f);
  ch[channel].rows++;
  recRows.fetch_add(1, std::memory_order_relaxed);
  // 每 256 行冲刷一次: 断电/崩溃最多丢最近一小段, 又不拖慢高频回调。
  if ((ch[channel].rows & 0xFF) == 0) fflush(ch[channel].f);
  EmitBagLocked(channel, line);  // ROS2 bag 并行输出(同锁内, 失败不影响 CSV)
}

void RecorderService::OnMapFrame(uint32_t fid, int64_t frameWallUs,
                                 int64_t poseWallUs, double tRelSec,
                                 uint64_t pointsTotal) {
  if (!recActive.load()) return;
  char line[160];
  snprintf(line, sizeof(line), "%u,%lld,%lld,%.6f,%llu\n", fid,
           (long long)frameWallUs, (long long)poseWallUs, tRelSec,
           (unsigned long long)pointsTotal);
  WriteLine(REC_FRAMES, line);
}

}  // namespace maicro