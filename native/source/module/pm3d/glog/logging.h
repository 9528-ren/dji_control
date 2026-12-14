#pragma once
// glog 兼容层: PointMeasure3D 核心原用 glog, 载荷工程统一用 MaicroLogger(spdlog)。
// 这里把 LOG()/CHECK() 映射到现有日志宏, 避免引入 glog 依赖。
// 注意: CHECK 失败只告警不 abort —— 嵌入式载荷不能因算法断言整机退出。
#include <sstream>
#include "MaicroLogger.inl"

namespace pm3d_log {
class Stream {
 public:
  Stream(int level) : level_(level) {}
  ~Stream() {
    const std::string s = ss_.str();
    if (level_ == 0) MAICRO_INFO("pm3d: %s", s.c_str());
    else if (level_ == 1) MAICRO_WARN("pm3d: %s", s.c_str());
    else MAICRO_ERROR("pm3d: %s", s.c_str());
  }
  template <typename T>
  Stream& operator<<(const T& v) { ss_ << v; return *this; }
 private:
  int level_;
  std::ostringstream ss_;
};
}  // namespace pm3d_log

// glog 严重级常量(核心代码用 LOG(INFO)/LOG(WARNING)/LOG(ERROR))
enum { INFO = 0, WARNING = 1, ERROR = 2, FATAL = 3 };

#define LOG(sev) ::pm3d_log::Stream(sev == INFO ? 0 : (sev == WARNING ? 1 : 2))
#define CHECK(cond) \
  if (!(cond)) ::pm3d_log::Stream(2) << "CHECK failed: " #cond " "
