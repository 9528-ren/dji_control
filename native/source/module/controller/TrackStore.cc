#include "TrackStore.h"

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <time.h>
#include <unistd.h>

#include <algorithm>
#include <sstream>

#include "MaicroLogger.inl"

namespace maicro {

// static const 成员的类外定义: MAICRO_* 日志宏经 log_printf(..., const Args&...)
// 会绑定引用, 构成 ODR-use, 缺定义会链接失败(undefined reference)。
const size_t TrackStore::kNameMaxBytes;
const size_t TrackStore::kMaxPoints;
const uint8_t TrackStore::kRtkFixed;

namespace {

const char *kFileExt = ".trk";
const int kHeaderVersion = 5;

/** 每个 WP 行的字段数: WP + idx + lat + lon + absoluteHeight + relH + gPitch + gRoll + gYaw + dYaw + sat + rtkSol + tsMs */
const size_t kWpFieldCount = 13;

/** 相对高度合理区间(m)。低于 1m 会贴地撞障碍, 高于 500m 远超本机型作业范围 */
const float kRelHMin = 1.0f;
const float kRelHMax = 500.0f;

/** 按空格切分一行, 返回 token 列表 */
std::vector<std::string> SplitSpace(const std::string &line) {
  std::vector<std::string> out;
  std::istringstream iss(line);
  std::string tok;
  while (iss >> tok) out.push_back(tok);
  return out;
}

/** 严格解析浮点: 必须整串消费完, 否则视为损坏(防止 "12.3abc" 被静默截断) */
bool ParseDouble(const std::string &s, double &out) {
  if (s.empty()) return false;
  errno = 0;
  char *end = nullptr;
  double v = strtod(s.c_str(), &end);
  if (end != s.c_str() + s.size() || *end != '\0') return false;
  if (errno == ERANGE) return false;
  out = v;
  return true;
}

/** 严格解析无符号整数 */
bool ParseUint(const std::string &s, unsigned long &out) {
  if (s.empty()) return false;
  errno = 0;
  char *end = nullptr;
  unsigned long v = strtoul(s.c_str(), &end, 10);
  if (end != s.c_str() + s.size() || *end != '\0') return false;
  if (errno == ERANGE) return false;
  out = v;
  return true;
}

/** 严格解析有符号 64 位整数(时间戳) */
bool ParseInt64(const std::string &s, long long &out) {
  if (s.empty()) return false;
  errno = 0;
  char *end = nullptr;
  long long v = strtoll(s.c_str(), &end, 10);
  if (end != s.c_str() + s.size() || *end != '\0') return false;
  if (errno == ERANGE) return false;
  out = v;
  return true;
}

/** 从头部的 "key=value" 里取值 */
bool HeaderField(const std::vector<std::string> &toks, const char *key,
                 std::string &out) {
  size_t klen = strlen(key);
  for (size_t i = 1; i < toks.size(); ++i) {
    if (toks[i].size() > klen && toks[i].compare(0, klen, key) == 0 &&
        toks[i][klen] == '=') {
      out = toks[i].substr(klen + 1);
      return true;
    }
  }
  return false;
}

/** 只读文件第一行(用于 LIST 时取点数与创建时间, 避免加载整条航迹) */
bool ReadFirstLine(const std::string &path, std::string &line) {
  FILE *fp = fopen(path.c_str(), "r");
  if (!fp) return false;
  char buf[1024];
  bool ok = false;
  if (fgets(buf, sizeof(buf), fp) != nullptr) {
    line = buf;
    while (!line.empty() && (line[line.size() - 1] == '\n' ||
                              line[line.size() - 1] == '\r')) {
      line.erase(line.size() - 1);
    }
    ok = true;
  }
  fclose(fp);
  return ok;
}

}  // namespace

TrackStore::TrackStore() : dirReady_(false) {}

TrackStore::~TrackStore() {}

/**
 * 初始化存储目录并校验可用性: 建目录(已存在不算错) -> 确认是目录 ->
 * 确认可写可进入。任一不满足则 dirReady_ 保持 false, 后续所有文件
 * 操作都会拒绝执行而不是静默丢数据。
 */
int TrackStore::Init(const std::string &dir) {
  dir_ = dir;
  dirReady_ = false;
  if (dir_.empty()) {
    MAICRO_ERROR("track dir is empty");
    return -1;
  }

  if (::mkdir(dir_.c_str(), 0755) != 0 && errno != EEXIST) {
    MAICRO_ERROR("create track dir '%s' failed: %s", dir_.c_str(),
                 strerror(errno));
    return -1;
  }

  struct stat st;
  if (::stat(dir_.c_str(), &st) != 0 || !S_ISDIR(st.st_mode)) {
    MAICRO_ERROR("track path '%s' is not a directory", dir_.c_str());
    return -1;
  }
  if (::access(dir_.c_str(), W_OK | X_OK) != 0) {
    MAICRO_ERROR("track dir '%s' not writable: %s", dir_.c_str(),
                 strerror(errno));
    return -1;
  }

  dirReady_ = true;
  MAICRO_INFO("track store ready, dir=%s maxPoints=%zu", dir_.c_str(),
              kMaxPoints);
  return 0;
}

// ==================== 采集会话 ====================

int TrackStore::BeginSession() {
  std::lock_guard<std::mutex> lk(sessionMutex_);
  size_t old = session_.size();
  session_.clear();
  sessionName_.clear();sessionDirty_=false;
  if (old > 0) {
    MAICRO_WARN("track session cleared, %zu unsaved points discarded", old);
  }
  return 0;
}

/**
 * 采集一个航点进会话缓冲(内存, 不落盘)。四道准入门槛, 任一不过即拒绝:
 *   -1 会话已满(kMaxPoints)
 *   -2 位置无效: 越界或经纬度双近零(未定位时飞控会给 0.0000005 这类值,
 *      存下来回放会让飞机飞向赤道原点)
 *   -4 相对高度越界
 * 通过则按当前会话长度分配 1-based 序号并返回该序号。
 */
int TrackStore::AddPoint(const S_TrackPoint &pt) {
  std::lock_guard<std::mutex> lk(sessionMutex_);

  if (session_.size() >= kMaxPoints) {
    MAICRO_ERROR("track session full (%zu), reject new point", kMaxPoints);
    return -1;
  }
  // 位置无效: 经纬度全零说明飞控还没定位(实测过 lat 0.00000050 这种未定位值),
  // 存下来回放时会让飞机飞向赤道原点, 必须拒绝
  if (!(fabs(pt.lat) <= 90.0 && fabs(pt.lon) <= 180.0) ||
      (fabs(pt.lat) < 1e-6 && fabs(pt.lon) < 1e-6)) {
    MAICRO_ERROR("invalid position lat %.8f lon %.8f, reject point", pt.lat,
                 pt.lon);
    return -2;
  }
  // FlightController validates the live PREPARE/GPS policy before capture.
  // Storage records satellite and RTK quality without adding a second gate.
  if (!(pt.relH >= kRelHMin && pt.relH <= kRelHMax)) {
    MAICRO_ERROR("relative height %.2f out of [%.0f,%.0f], reject point",
                 pt.relH, kRelHMin, kRelHMax);
    return -4;
  }

  S_TrackPoint p = pt;
  p.idx = (uint16_t)(session_.size() + 1);
  session_.push_back(p);
  sessionDirty_=true;
  MAICRO_INFO("track point #%u recorded: lat %.7f lon %.7f absoluteHeight %.3f "
              "relH %.2f gPitch %.2f sat %u rtk %u",
              p.idx, p.lat, p.lon, p.absoluteHeight, p.relH, p.gPitch, p.satNum,
              p.rtkSol);
  return (int)p.idx;
}

/// 当前会话已采集的点数(线程安全)。
int TrackStore::SessionPointCount() {
  std::lock_guard<std::mutex> lk(sessionMutex_);
  return (int)session_.size();
}

std::vector<S_TrackPoint> TrackStore::SessionPoints() {
  std::lock_guard<std::mutex> lock(sessionMutex_);
  return session_;
}

int TrackStore::SetSessionPhoto(uint16_t idx, int64_t expectedTimestamp, bool enabled) {
  std::lock_guard<std::mutex> lock(sessionMutex_);
  if (idx == 0 || idx > session_.size()) return -1;
  auto &point = session_[idx-1];
  if (point.tsMs != expectedTimestamp) return -2;
  if (point.takePhoto!=enabled) sessionDirty_=true;
  point.takePhoto = enabled;
  return 0;
}

int TrackStore::LoadSession(const std::string &name) {
  S_Track value;
  const int result=LoadTrack(name,value);
  if (result) return result;
  std::lock_guard<std::mutex> lock(sessionMutex_);
  session_=value.pts;
  sessionName_=name;sessionDirty_=false;
  return 0;
}
std::string TrackStore::SessionName() { std::lock_guard<std::mutex> lock(sessionMutex_);return sessionName_; }
bool TrackStore::SessionDirty() { std::lock_guard<std::mutex> lock(sessionMutex_);return sessionDirty_; }
std::string TrackStore::SessionFingerprint() {
  S_Track value{};value.pts=SessionPoints();return Fingerprint(value);
}
std::string TrackStore::Fingerprint(const S_Track &value) {
  const auto content=Serialize(value);
  const auto newline=content.find('\n');
  char result[16];snprintf(result,sizeof(result),"%08x",Fnv1a((value.pts.empty()?std::string("empty"):std::to_string(static_cast<unsigned>(value.pts.front().heightReference)))+"\n"+content.substr(newline+1)));
  return result;
}

// ==================== 文件操作 ====================

std::string TrackStore::FilePath(const std::string &name) const {
  return dir_ + "/" + name + kFileExt;
}

/**
 * 航迹名合法性校验。拒绝空名、超长名、控制字符, 以及会破坏协议或
 * 造成路径穿越的字符: CR/LF(单行协议) 逗号与竖线(字段分隔)
 * %(转义引导) 空格(文件头分隔) / \ .(路径穿越与扩展名伪造)。
 */
bool TrackStore::IsValidName(const std::string &name) {
  if (name.empty() || name.size() > kNameMaxBytes) return false;
  for (size_t i = 0; i < name.size(); ++i) {
    unsigned char c = (unsigned char)name[i];
    // 控制字符与 DEL
    if (c < 0x20 || c == 0x7F) return false;
    switch (c) {
      case '\r':
      case '\n':  // 破坏单行协议
      case ',':   // 字段分隔符
      case '|':   // 备用分隔符
      case '%':   // 转义引导符
      case ' ':   // 文件头是空格分隔字段
      case '/':   // 路径穿越
      case '\\':
      case '.':   // 路径穿越与扩展名伪造
        return false;
      default:
        break;
    }
  }
  return true;
}

/**
 * 把航迹名转义成可安全写入单行协议与文件头的形式(%XX)。
 * 与 DecodeName 互逆。中文等非 ASCII 字节原样保留 —— 只转义
 * 会破坏结构的字符, 不做全量 URL 编码, 以保持文件名可读。
 */
std::string TrackStore::EncodeName(const std::string &raw) {
  std::string out;
  out.reserve(raw.size() + 8);
  for (size_t i = 0; i < raw.size(); ++i) {
    char c = raw[i];
    switch (c) {
      case '%': out += "%25"; break;
      case ',': out += "%2C"; break;
      case '\n': out += "%0A"; break;
      case '\r': out += "%0D"; break;
      case '|': out += "%7C"; break;
      case ' ': out += "%20"; break;
      case '/': out += "%2F"; break;
      case '.': out += "%2E"; break;
      default: out += c; break;
    }
  }
  return out;
}

/**
 * 还原 EncodeName 的转义。遇到非法 %XX 序列时原样输出该字符,
 * 不报错 —— 解析器对损坏文件另有校验和与字段检查把关。
 */
std::string TrackStore::DecodeName(const std::string &enc) {
  std::string out;
  out.reserve(enc.size());
  for (size_t i = 0; i < enc.size(); ++i) {
    if (enc[i] == '%' && i + 2 < enc.size()) {
      std::string hex = enc.substr(i + 1, 2);
      char *end = nullptr;
      unsigned long v = strtoul(hex.c_str(), &end, 16);
      if (end == hex.c_str() + 2) {
        out += (char)(unsigned char)v;
        i += 2;
        continue;
      }
    }
    out += enc[i];
  }
  return out;
}

/**
 * 单个航点的合理性校验(用于解析已存文件)。比 AddPoint 宽松:
 * 不查 RTK 解状态(历史文件可能由旧版写入), 但位置与高度必须可信,
 * 云台俯仰需在 [-180,180] 内。任一不过则整个文件判为损坏。
 */
bool TrackStore::IsPointSane(const S_TrackPoint &p) {
  if(!std::isfinite(p.dwellS)||p.dwellS<0||p.dwellS>600||!std::isfinite(p.speed)||p.speed<0||p.speed>15||p.yawAct>1||p.gYawAct>1||p.gRollAct>1||
     (p.yawAct&&(!std::isfinite(p.dYaw)||p.dYaw < -360||p.dYaw>720))||
     (p.gYawAct&&(!std::isfinite(p.gYaw)||std::abs(p.gYaw)>180))||
     (p.gRollAct&&(!std::isfinite(p.gRoll)||std::abs(p.gRoll)>45)))return false;

  if (!(fabs(p.lat) <= 90.0 && fabs(p.lon) <= 180.0)) return false;
  if (fabs(p.lat) < 1e-6 && fabs(p.lon) < 1e-6) return false;  // 未定位
  if((p.heightReference==TrackHeightReference::RtkNative || p.heightReference==TrackHeightReference::Simulator || p.heightReference==TrackHeightReference::AppReported)) {
    if(!std::isfinite(p.absoluteHeight) || p.absoluteHeight < -1000 || p.absoluteHeight > 12000 || p.relH!=0) return false;
  } else if (!(p.relH >= kRelHMin && p.relH <= kRelHMax)) return false;
  if (p.gPitch < -180.0f || p.gPitch > 180.0f) return false;
  return true;
}

/// FNV-1a 32 位哈希, 用作航点块校验和。非密码学用途, 只防意外损坏。
uint32_t TrackStore::Fnv1a(const std::string &s) {
  uint32_t h = 2166136261u;
  for (size_t i = 0; i < s.size(); ++i) {
    h ^= (uint8_t)s[i];
    h *= 16777619u;
  }
  return h;
}

/**
 * 把航迹序列化为文本文件内容。
 * **校验和只覆盖 WP 航点块**, 不含文件头 —— 这样重命名航迹不必
 * 重算点数据校验和。航迹名以 EncodeName 转义后写入头部。
 */
std::string TrackStore::Serialize(const S_Track &t) {
  const auto ref=t.pts.empty() ? TrackHeightReference::RelativeOnly:t.pts.front().heightReference;
  for(const auto &point:t.pts)if(point.heightReference!=ref)return {};
  const char *datum=ref==TrackHeightReference::SeaLevel ? "msl":
      ref==TrackHeightReference::RelativeOnly ? "relative":
      ref==TrackHeightReference::RtkNative ? "rtk_native":ref==TrackHeightReference::Simulator ? "simulator":ref==TrackHeightReference::AppReported ? "app_fused":"legacy";
  // 先拼 WP 块, 校验和只覆盖它 —— 重命名航迹不需要改点数据校验和
  std::string wpBlock;
  char line[512];
  for (size_t i = 0; i < t.pts.size(); ++i) {
    const S_TrackPoint &p = t.pts[i];
    int n = snprintf(line, sizeof(line),
                     "WP %u %.7f %.7f %.3f %.3f %.2f %.2f %.2f %.2f %u %u "
                     "%lld %u %.3f %u %.3f %u %u\n",
                     (unsigned)p.idx, p.lat, p.lon, p.absoluteHeight, (double)p.relH,
                     (double)p.gPitch, (double)p.gRoll, (double)p.gYaw,
                     (double)p.dYaw, (unsigned)p.satNum, (unsigned)p.rtkSol,
                     (long long)p.tsMs, p.takePhoto ? 1u : 0u,(double)p.dwellS,(unsigned)p.yawAct,(double)p.speed,(unsigned)p.gYawAct,(unsigned)p.gRollAct);
    if (n <= 0 || (size_t)n >= sizeof(line)) {
      MAICRO_ERROR("serialize WP line overflow at idx %u", (unsigned)p.idx);
      return std::string();
    }
    wpBlock += line;
  }

  char header[512];
  int hn = snprintf(header, sizeof(header),
                    "M3TRACK v=%d n=%zu ts=%lld sum=%08x imported=%u altref=%s name=%s\n",
                    kHeaderVersion, t.pts.size(), (long long)t.createdAt,
                    Fnv1a(std::string(datum)+"\n"+wpBlock), t.imported ? 1u : 0u, datum, EncodeName(t.name).c_str());
  if (hn <= 0 || (size_t)hn >= sizeof(header)) {
    MAICRO_ERROR("serialize header overflow, name='%s'", t.name.c_str());
    return std::string();
  }
  return std::string(header) + wpBlock;
}

/**
 * 解析航迹文件内容。校验文件头、字段数、逐点合理性与 WP 块校验和。
 * 任一处不符即返回非 0 并给出原因, **绝不返回部分数据** ——
 * 坐标可疑的航迹不能拿去飞。
 */
int TrackStore::Parse(const std::string &content, S_Track &out,
                      std::string &reason) {
  // 按 '\n' 切行
  std::vector<std::string> lines;
  size_t start = 0;
  while (start <= content.size()) {
    size_t pos = content.find('\n', start);
    if (pos == std::string::npos) {
      if (start < content.size()) lines.push_back(content.substr(start));
      break;
    }
    lines.push_back(content.substr(start, pos - start));
    start = pos + 1;
  }
  if (lines.empty()) {
    reason = "empty file";
    return -3;
  }
  // 去掉行尾 '\r'(兼容被工具改过的文件)
  for (size_t i = 0; i < lines.size(); ++i) {
    while (!lines[i].empty() && lines[i][lines[i].size() - 1] == '\r') {
      lines[i].erase(lines[i].size() - 1);
    }
  }

  std::vector<std::string> h = SplitSpace(lines[0]);
  if (h.empty() || h[0] != "M3TRACK") {
    reason = "bad magic";
    return -3;
  }
  std::string sv, sn, sts, ssum, sname;
  if (!HeaderField(h, "v", sv) || !HeaderField(h, "n", sn) ||
      !HeaderField(h, "ts", sts) || !HeaderField(h, "sum", ssum)) {
    reason = "header field missing";
    return -3;
  }
  long long ver = 0, nPts = 0, ts = 0;
  if (!ParseInt64(sv, ver) || (ver < 1 || ver > kHeaderVersion)) {
    reason = "unsupported version";
    return -3;
  }
  if (!ParseInt64(sn, nPts) || nPts < 0 || (size_t)nPts > kMaxPoints) {
    reason = "bad point count";
    return -3;
  }
  if (!ParseInt64(sts, ts)) {
    reason = "bad timestamp";
    return -3;
  }
  unsigned long sumFile = 0;
  // sum 是 8 位十六进制, **必须直接按 16 进制解析**。
  // 不可先用十进制试探: 校验和恰好全为数字时(如 12345678)十进制会解析"成功"
  // 但得到错误值, 导致合法航迹被误判为 corrupt 而拒绝起飞。
  if (ssum.size() != 8) {
    reason = "bad checksum field";
    return -3;
  }
  {
    char *end = nullptr;
    errno = 0;
    unsigned long v = strtoul(ssum.c_str(), &end, 16);
    if (end != ssum.c_str() + ssum.size() || errno == ERANGE) {
      reason = "bad checksum field";
      return -3;
    }
    sumFile = v;
  }
  // name= 放在头部最后, 允许值里含 '='(编码后不会出现, 但取最后一个更稳)
  if (!HeaderField(h, "name", sname)) {
    reason = "name missing";
    return -3;
  }

  // 重建 WP 块并校验校验和: 按文件里的原始行 + '\n' 拼接, 与序列化时逐字节一致
  std::string wpBlock;
  std::vector<S_TrackPoint> pts;
  for (size_t i = 1; i < lines.size(); ++i) {
    if (lines[i].empty()) continue;  // 忽略空行
    wpBlock += lines[i];
    wpBlock += "\n";

    std::vector<std::string> f = SplitSpace(lines[i]);
    if (f.size() != kWpFieldCount + (ver >= 2 ? 1 : 0) + (ver >= 5 ? 5 : 0) || f[0] != "WP") {
      reason = "wp field count";
      return -3;
    }
    S_TrackPoint p{};
    unsigned long idx = 0, sat = 0, sol = 0;
    long long tsms = 0;
    double lat = 0, lon = 0, absoluteHeight = 0, relH = 0, gp = 0, gr = 0, gy = 0,
           dy = 0;
    if (!ParseUint(f[1], idx) || !ParseDouble(f[2], lat) ||
        !ParseDouble(f[3], lon) || !ParseDouble(f[4], absoluteHeight) ||
        !ParseDouble(f[5], relH) || !ParseDouble(f[6], gp) ||
        !ParseDouble(f[7], gr) || !ParseDouble(f[8], gy) ||
        !ParseDouble(f[9], dy) || !ParseUint(f[10], sat) ||
        !ParseUint(f[11], sol) || !ParseInt64(f[12], tsms)) {
      reason = "wp parse";
      return -3;
    }
    p.idx = (uint16_t)idx;
    p.lat = lat;
    p.lon = lon;
    p.absoluteHeight = absoluteHeight;
    p.relH = (float)relH;
    p.gPitch = (float)gp;
    p.gRoll = (float)gr;
    p.gYaw = (float)gy;
    p.dYaw = (float)dy;
    p.satNum = (uint16_t)sat;
    p.rtkSol = (uint8_t)sol;
    p.tsMs = (int64_t)tsms;
    if (ver >= 2) {
      if (f[13] != "0" && f[13] != "1") { reason = "bad photo flag"; return -3; }
      p.takePhoto = f[13] == "1";
    }
    if(ver>=5) {
      double dwell=0,speed=0;unsigned long yawAct=0,gYawAct=0,gRollAct=0;
      if(!ParseDouble(f[14],dwell)||!ParseUint(f[15],yawAct)||!ParseDouble(f[16],speed)||
         !ParseUint(f[17],gYawAct)||!ParseUint(f[18],gRollAct)||dwell<0||dwell>600||
         speed<0||speed>15||yawAct>1||gYawAct>1||gRollAct>1 ||
         (yawAct&&(dy < -360 || dy>720)) || (gYawAct&&std::abs(gy)>180) || (gRollAct&&std::abs(gr)>45)) {
        reason="invalid waypoint actions";return -3;
      }
      p.dwellS=dwell;p.yawAct=yawAct;p.speed=speed;p.gYawAct=gYawAct;p.gRollAct=gRollAct;
    }
    pts.push_back(p);
  }

  std::string datum;
  if(ver>=3 && (!HeaderField(h,"altref",datum) ||
      (datum!="msl" && datum!="relative" && datum!="legacy" && !(ver>=4 && (datum=="rtk_native" || datum=="simulator" || datum=="app_fused"))))) {
    reason="invalid height reference";return -3;
  }
  if (Fnv1a(ver>=3 ? datum+"\n"+wpBlock:wpBlock) != (uint32_t)sumFile) {
    reason = "checksum mismatch";
    return -3;
  }
  if ((long long)pts.size() != nPts) {
    reason = "point count mismatch";
    return -3;
  }
  if(datum=="rtk_native" || datum=="simulator" || datum=="app_fused")for(auto &point:pts)point.heightReference=datum=="app_fused"?TrackHeightReference::AppReported:datum=="simulator"?TrackHeightReference::Simulator:TrackHeightReference::RtkNative;
  for (size_t i = 0; i < pts.size(); ++i) {
    // idx 必须从 1 连续递增, 乱序会导致回放顺序错误
    if (pts[i].idx != (uint16_t)(i + 1)) {
      reason = "idx not sequential";
      return -3;
    }
    if (!IsPointSane(pts[i])) {
      reason = "point out of range";
      return -3;
    }
  }

  // Legacy imports used a deliberately exact sentinel tuple in every point.
  // Restore that type only after all point/count/checksum validation succeeds.
  const bool importSentinel = ts > 0 && ts <= INT64_MAX/1000 && !pts.empty() &&
      std::all_of(pts.begin(),pts.end(),[&](const S_TrackPoint &point) {
        return point.absoluteHeight==0.0 && point.satNum==0 && point.rtkSol==kRtkFixed &&
               point.tsMs==ts*1000;
      });
  std::string importedFlag;
  const bool hasImportedFlag=HeaderField(h,"imported",importedFlag);
  if(hasImportedFlag && importedFlag!="0" && importedFlag!="1") {
    reason="bad import flag";return -3;
  }
  if(hasImportedFlag && importedFlag=="1" && !importSentinel) {
    reason="import metadata mismatch";return -3;
  }
  out.imported=hasImportedFlag ? importedFlag=="1" : importSentinel;
  if(ver>=3 && (out.imported!=(datum=="relative"))) {
    reason="height reference/import mismatch";return -3;
  }
  const auto heightRef=datum=="app_fused" ? TrackHeightReference::AppReported:datum=="simulator" ? TrackHeightReference::Simulator:datum=="rtk_native" ? TrackHeightReference::RtkNative:
      out.imported ? TrackHeightReference::RelativeOnly:
      datum=="msl" ? TrackHeightReference::SeaLevel:TrackHeightReference::LegacyEllipsoid;
  for(auto &point:pts)point.heightReference=heightRef;
  out.name = DecodeName(sname);
  out.createdAt = (int64_t)ts;
  out.pts.swap(pts);
  return 0;
}

/**
 * 把当前会话保存为具名航迹文件。
 * 落盘用"写临时文件 -> fsync -> rename"三步: rename 在同一文件系统内
 * 原子, 掉电只会留下完整旧文件或完整新文件, 不会出现半截文件。
 * 返回 0 成功; -1 名字非法; -2 会话为空; -3 已存在且未指定 force;
 * -4 存储不可用或 IO 失败; -5 序列化失败。
 */
int TrackStore::WriteTrackLocked(const S_Track &t, bool force) {
  if (!dirReady_) {
    MAICRO_ERROR("save track: store not ready, refuse to lose data");
    return -4;
  }
  std::string path = FilePath(t.name);
  if (!force) {
    struct stat st;
    if (::stat(path.c_str(), &st) == 0) {
      MAICRO_WARN("save track '%s': already exists, use FORCE to overwrite",
                  t.name.c_str());
      return -3;
    }
  }

  std::string content = Serialize(t);
  if (content.empty()) {
    MAICRO_ERROR("save track '%s': serialize failed", t.name.c_str());
    return -5;
  }

  // 写临时文件 → fsync → rename: rename 在同一文件系统内原子,
  // 掉电只会留下完整旧文件或完整新文件
  std::string tmpPath = path + ".tmp";
  int fd = ::open(tmpPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
  if (fd < 0) {
    MAICRO_ERROR("save track '%s': open tmp failed: %s", t.name.c_str(),
                 strerror(errno));
    return -4;
  }
  size_t off = 0;
  while (off < content.size()) {
    ssize_t w = ::write(fd, content.data() + off, content.size() - off);
    if (w < 0) {
      if (errno == EINTR) continue;
      MAICRO_ERROR("save track '%s': write failed: %s", t.name.c_str(),
                   strerror(errno));
      ::close(fd);
      ::unlink(tmpPath.c_str());
      return -4;
    }
    off += (size_t)w;
  }
  if (::fsync(fd) != 0) {
    MAICRO_WARN("save track '%s': fsync failed: %s", t.name.c_str(),
                strerror(errno));
  }
  ::close(fd);

  if (::rename(tmpPath.c_str(), path.c_str()) != 0) {
    MAICRO_ERROR("save track '%s': rename failed: %s", t.name.c_str(),
                 strerror(errno));
    ::unlink(tmpPath.c_str());
    return -4;
  }
  // 尽力把目录项也落盘, 失败不致命(文件已就位)
  int dfd = ::open(dir_.c_str(), O_RDONLY);
  if (dfd >= 0) {
    ::fsync(dfd);
    ::close(dfd);
  }

  MAICRO_INFO("track saved: '%s' points=%zu path=%s force=%d imported=%d",
              t.name.c_str(), t.pts.size(), path.c_str(), force ? 1 : 0,
              t.imported ? 1 : 0);
  {
    // 保存的正是当前会话内容时, 记录会话名并清脏标记(对方 LOAD_SESSION 语义)
    std::lock_guard<std::mutex> lock(sessionMutex_);
    S_Track current{};current.pts=session_;
    if (Fingerprint(current)==Fingerprint(t)) {sessionName_=t.name;sessionDirty_=false;}
  }
  return 0;
}
int TrackStore::ImportRtkTrack(const std::string &name,const std::vector<S_TrackPoint> &pts,bool force,bool simulator,bool appReported) {
  if(!IsValidName(name))return -1;
  if(pts.empty() || pts.size()>kMaxPoints)return -2;
  S_Track track;track.name=name;track.createdAt=time(nullptr);track.pts=pts;
  for(size_t i=0;i<track.pts.size();++i) {
    auto &point=track.pts[i];point.idx=i+1;point.heightReference=appReported?TrackHeightReference::AppReported:simulator?TrackHeightReference::Simulator:TrackHeightReference::RtkNative;
    point.relH=0;point.tsMs=track.createdAt*1000;
    if(!IsPointSane(point))return -6;
  }
  std::lock_guard<std::mutex> lock(fileMutex_);
  return WriteTrackLocked(track,force);
}
int TrackStore::ImportTrack(const std::string &name,
                            const std::vector<S_TrackPoint> &pts, bool force) {
  if (!IsValidName(name)) {
    MAICRO_ERROR("import track: invalid name '%s'", name.c_str());
    return -1;
  }
  if (pts.empty() || pts.size() > kMaxPoints) {
    MAICRO_ERROR("import track: bad point count %zu", pts.size());
    return -2;
  }
  S_Track t;
  t.name = name;
  t.createdAt = (int64_t)time(nullptr);
  t.imported = true;
  t.pts = pts;
  for (size_t i = 0; i < t.pts.size(); ++i) {
    S_TrackPoint &p = t.pts[i];
    p.idx = (uint16_t)(i + 1);
    p.absoluteHeight = 0.0;             // 导入点只用相对高度
    p.heightReference = TrackHeightReference::RelativeOnly;
    p.rtkSol = kRtkFixed;       // 哨兵: 执行侧按 imported 豁免历史点检查
    p.satNum = 0;
    p.tsMs = (int64_t)t.createdAt * 1000;
    if (!IsPointSane(p)) {
      MAICRO_ERROR("import track: point %zu out of range (lat %.7f lon %.7f "
                   "relH %.2f)", i + 1, p.lat, p.lon, (double)p.relH);
      return -6;
    }
  }
  std::lock_guard<std::mutex> lk(fileMutex_);
  return WriteTrackLocked(t, force);
}

int TrackStore::SaveTrack(const std::string &name, bool force) {
  if (!IsValidName(name)) {
    MAICRO_ERROR("save track: invalid name '%s'", name.c_str());
    return -1;
  }

  S_Track t;
  {
    std::lock_guard<std::mutex> lk(sessionMutex_);
    if (session_.empty()) {
      MAICRO_WARN("save track: session empty");
      return -2;
    }
    t.name = name;
    t.pts = session_;
  }
  t.createdAt = (int64_t)time(nullptr);
  t.imported=!t.pts.empty() && t.pts.front().heightReference==TrackHeightReference::RelativeOnly;
  if(t.imported)t.createdAt=t.pts.front().tsMs/1000;

  std::lock_guard<std::mutex> lk(fileMutex_);
  if (!dirReady_) {
    MAICRO_ERROR("save track: store not ready, refuse to lose data");
    return -4;
  }
  std::string path = FilePath(name);
  if (!force) {
    struct stat st;
    if (::stat(path.c_str(), &st) == 0) {
      MAICRO_WARN("save track '%s': already exists, use FORCE to overwrite",
                  name.c_str());
      return -3;
    }
  }

  std::string content = Serialize(t);
  if (content.empty()) {
    MAICRO_ERROR("save track '%s': serialize failed", name.c_str());
    return -5;
  }

  // 写临时文件 → fsync → rename: rename 在同一文件系统内原子,
  // 掉电只会留下完整旧文件或完整新文件
  std::string tmpPath = path + ".tmp";
  int fd = ::open(tmpPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
  if (fd < 0) {
    MAICRO_ERROR("save track '%s': open tmp failed: %s", name.c_str(),
                 strerror(errno));
    return -4;
  }
  size_t off = 0;
  while (off < content.size()) {
    ssize_t w = ::write(fd, content.data() + off, content.size() - off);
    if (w < 0) {
      if (errno == EINTR) continue;
      MAICRO_ERROR("save track '%s': write failed: %s", name.c_str(),
                   strerror(errno));
      ::close(fd);
      ::unlink(tmpPath.c_str());
      return -4;
    }
    off += (size_t)w;
  }
  if (::fsync(fd) != 0) {
    MAICRO_WARN("save track '%s': fsync failed: %s", name.c_str(),
                strerror(errno));
  }
  ::close(fd);

  if (::rename(tmpPath.c_str(), path.c_str()) != 0) {
    MAICRO_ERROR("save track '%s': rename failed: %s", name.c_str(),
                 strerror(errno));
    ::unlink(tmpPath.c_str());
    return -4;
  }
  // 尽力把目录项也落盘, 失败不致命(文件已就位)
  int dfd = ::open(dir_.c_str(), O_RDONLY);
  if (dfd >= 0) {
    ::fsync(dfd);
    ::close(dfd);
  }

  MAICRO_INFO("track saved: '%s' points=%zu path=%s force=%d", name.c_str(),
              t.pts.size(), path.c_str(), force ? 1 : 0);
  {
    std::lock_guard<std::mutex> lock(sessionMutex_);
    S_Track current{};current.pts=session_;
    if (Fingerprint(current)==Fingerprint(t)) {sessionName_=name;sessionDirty_=false;}
  }
  return 0;
}

/**
 * 读取并解析具名航迹。
 * 返回 0 成功; -1 名字非法; -2 文件不存在; -3 文件损坏。
 * **损坏时不回填 out**: 宁可查不到, 也不能让可疑坐标进入执行路径。
 */
int TrackStore::LoadTrack(const std::string &name, S_Track &out) {
  if (!IsValidName(name)) {
    MAICRO_ERROR("load track: invalid name '%s'", name.c_str());
    return -1;
  }
  std::lock_guard<std::mutex> lk(fileMutex_);
  std::string path = FilePath(name);

  FILE *fp = fopen(path.c_str(), "rb");
  if (!fp) {
    MAICRO_WARN("load track '%s': not found (%s)", name.c_str(), path.c_str());
    return -2;
  }
  std::string content;
  char buf[4096];
  size_t n;
  while ((n = fread(buf, 1, sizeof(buf), fp)) > 0) content.append(buf, n);
  fclose(fp);

  std::string reason;
  S_Track parsed;
  int ret = Parse(content, parsed, reason);
  if (ret != 0) {
    // 损坏文件绝不返回部分数据: 坐标可疑就不能拿去飞
    MAICRO_ERROR("load track '%s': CORRUPT (%s), refuse to use", name.c_str(),
                 reason.c_str());
    return -3;
  }
  out = parsed;
  MAICRO_INFO("track loaded: '%s' points=%zu createdAt=%lld imported=%d", name.c_str(),
              out.pts.size(), (long long)out.createdAt, out.imported ? 1 : 0);
  return 0;
}

/**
 * 列出目录下所有航迹(名称/点数/创建时间)。
 * 逐个读取并解析以取得点数, 损坏文件跳过并记日志, 不影响其余条目。
 */
int TrackStore::ListTracks(std::vector<S_TrackItem> &out) {
  out.clear();
  std::lock_guard<std::mutex> lk(fileMutex_);
  if (!dirReady_) {
    MAICRO_ERROR("list tracks: store not ready");
    return -4;
  }
  DIR *d = ::opendir(dir_.c_str());
  if (!d) {
    MAICRO_ERROR("list tracks: opendir '%s' failed: %s", dir_.c_str(),
                 strerror(errno));
    return -4;
  }
  size_t extLen = strlen(kFileExt);
  struct dirent *ent;
  while ((ent = ::readdir(d)) != nullptr) {
    std::string fn = ent->d_name;
    if (fn.size() <= extLen) continue;
    if (fn.compare(fn.size() - extLen, extLen, kFileExt) != 0) continue;
    std::string name = fn.substr(0, fn.size() - extLen);
    if (!IsValidName(name)) {
      // 目录里可能有手工放入的怪名字文件, 跳过而不是崩
      MAICRO_WARN("list tracks: skip invalid filename '%s'", fn.c_str());
      continue;
    }

    S_TrackItem item;
    item.name = name;
    item.pointCount = -1;  // -1 表示头部不可读/损坏, 仍列出以便用户删除
    item.createdAt = 0;

    std::string firstLine;
    if (ReadFirstLine(FilePath(name), firstLine)) {
      std::vector<std::string> h = SplitSpace(firstLine);
      std::string sn, sts;
      if (!h.empty() && h[0] == "M3TRACK" && HeaderField(h, "n", sn) &&
          HeaderField(h, "ts", sts)) {
        long long nPts = -1, ts = 0;
        if (ParseInt64(sn, nPts) && ParseInt64(sts, ts)) {
          item.pointCount = (int)nPts;
          item.createdAt = (int64_t)ts;
        }
      }
    }
    if (item.pointCount < 0) {
      MAICRO_WARN("list tracks: '%s' header unreadable/corrupt", name.c_str());
    }
    out.push_back(item);
  }
  closedir(d);

  // 按名称排序, 保证分页结果稳定(否则 readdir 顺序随文件系统变化)
  std::sort(out.begin(), out.end(),
            [](const S_TrackItem &a, const S_TrackItem &b) {
              return a.name < b.name;
            });
  MAICRO_INFO("list tracks: %zu entries in %s", out.size(), dir_.c_str());
  return 0;
}

/**
 * 删除具名航迹文件。名字先过合法性校验, 避免路径穿越删到目录外的文件。
 */
int TrackStore::DeleteTrack(const std::string &name) {
  if (!IsValidName(name)) {
    MAICRO_ERROR("delete track: invalid name '%s'", name.c_str());
    return -1;
  }
  std::lock_guard<std::mutex> lk(fileMutex_);
  std::string path = FilePath(name);
  struct stat st;
  if (::stat(path.c_str(), &st) != 0) {
    MAICRO_WARN("delete track '%s': not found", name.c_str());
    return -2;
  }
  if (::unlink(path.c_str()) != 0) {
    MAICRO_ERROR("delete track '%s': unlink failed: %s", name.c_str(),
                 strerror(errno));
    return -4;
  }
  // 同名临时文件若存在(上次写入被打断)一并清掉, 避免残留
  std::string tmpPath = path + ".tmp";
  ::unlink(tmpPath.c_str());

  MAICRO_INFO("track deleted: '%s'", name.c_str());
  return 0;
}

/// 具名航迹是否存在(名字先过合法性校验)。
bool TrackStore::Exists(const std::string &name) {
  if (!IsValidName(name)) return false;
  std::lock_guard<std::mutex> lk(fileMutex_);
  struct stat st;
  return ::stat(FilePath(name).c_str(), &st) == 0;
}

/**
 * 航迹中是否含 RTK 非固定解的点。执行前用它做门控:
 * 含非固定解点的航迹回放精度不可控, 应拒绝执行或提示风险。
 */
bool TrackStore::HasNonFixedRtkPoint(const S_Track &t) {
  for (size_t i = 0; i < t.pts.size(); ++i) {
    if (t.pts[i].rtkSol != kRtkFixed) return true;
  }
  return false;
}

}  // namespace maicro
