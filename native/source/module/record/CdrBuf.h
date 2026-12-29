#pragma once
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

namespace maicro {

/// ROS2 CDR(小端, XCDR1)序列化缓冲。
/// 封装头 4 字节 {00 01 00 00}; 之后每个字段按自然对齐补零
/// (u8→1, u16→2, u32/f32→4, u64/f64→8, 相对封装头之后起算)。
/// string = u32(含结尾 null 的长度) + 字节 + null; 定长数组无长度前缀;
/// 变长序列 = u32 元素数/字节数 + 内容。假定小端主机(aarch64/x86)。
class CdrBuf {
 public:
  CdrBuf() { b_.resize(4); b_[0] = 0; b_[1] = 1; b_[2] = 0; b_[3] = 0; }

  void U8(uint8_t v) { b_.push_back(v); }
  void U16(uint16_t v) { Align(2); Put(&v, 2); }
  void U32(uint32_t v) { Align(4); Put(&v, 4); }
  void I32(int32_t v) { Align(4); Put(&v, 4); }
  void F32(float v) { Align(4); Put(&v, 4); }
  void F64(double v) { Align(8); Put(&v, 8); }
  void Str(const std::string& s) {
    U32((uint32_t)s.size() + 1);
    b_.insert(b_.end(), s.begin(), s.end());
    b_.push_back(0);
  }
  /// builtin_interfaces/Time
  void Stamp(uint64_t ns) {
    I32((int32_t)(ns / 1000000000ULL));
    U32((uint32_t)(ns % 1000000000ULL));
  }
  /// std_msgs/Header(ROS2 无 seq 字段): stamp + frame_id
  void Header(uint64_t ns, const char* frameId) {
    Stamp(ns);
    Str(frameId);
  }
  /// uint8[]/byte 序列: u32 字节数 + 原始字节
  void ByteSeq(const void* p, uint32_t n) {
    U32(n);
    const uint8_t* q = static_cast<const uint8_t*>(p);
    b_.insert(b_.end(), q, q + n);
  }

  const uint8_t* data() const { return b_.data(); }
  size_t size() const { return b_.size(); }

 private:
  void Align(size_t a) {
    size_t off = b_.size() - 4;
    size_t pad = (a - off % a) % a;
    b_.insert(b_.end(), pad, 0);
  }
  void Put(const void* p, size_t n) {
    const uint8_t* q = static_cast<const uint8_t*>(p);
    b_.insert(b_.end(), q, q + n);
  }
  std::vector<uint8_t> b_;
};

}  // namespace maicro
