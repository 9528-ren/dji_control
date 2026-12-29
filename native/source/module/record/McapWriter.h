#pragma once
#include <cstdint>
#include <cstdio>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace maicro {

/// 纯 C++ MCAP 写入器(MCAP 规范 v1, profile=ros2)。
/// 产物 xxx.mcap 可被 ROS2 Humble 及以上 `ros2 bag play` 直接播放,
/// 也可被 Foxglove Studio / mcap CLI 读取; 无需在设备上安装 ROS。
///
/// 结构: magic + Header + Schema/Channel + [Chunk(Message...) + MessageIndex]...
///       + DataEnd + Summary(Schema/Channel/ChunkIndex/Statistics) + Footer + magic。
/// 不压缩(compression=""), CRC 置 0(规范允许, 读取方跳过校验)。
/// 非线程安全: 调用方(RecorderService)持 recMtx 串行调用。
class McapWriter {
 public:
  struct TopicInfo {
    uint16_t channelId;
    std::string name;
    std::string type;
    uint64_t count;
  };

  McapWriter();
  ~McapWriter();

  bool Open(const std::string& path);
  /// text 为 ROS2 .msg 定义原文(schema encoding=ros2msg), 可内嵌自定义消息。
  uint16_t AddSchema(const std::string& name, const std::string& text);
  uint16_t AddChannel(const std::string& topic, uint16_t schemaId);
  /// data = CDR 字节(含封装头); logTimeNs/publishTimeNs 为 UTC 纳秒。
  void WriteMessage(uint16_t channelId, uint64_t logTimeNs,
                    uint64_t publishTimeNs, const uint8_t* data, size_t len);
  /// 缓冲达约 1MiB 自动落 chunk; Close 会先刷残余。
  void FlushChunk();
  /// 写 DataEnd + Summary + Footer; 幂等, 析构兜底。
  void Close();
  bool IsOpen() const { return f_ != nullptr; }
  /// rosbag2 目录播放所需的 metadata.yaml 内容(Close 后有效)。
  std::string MetadataYaml(const std::string& mcapFileName) const;

 private:
  struct SchemaRec {
    uint16_t id;
    std::string name;
    std::string text;
    std::vector<uint8_t> bytes;
  };
  struct ChannelRec {
    uint16_t id;
    uint16_t schemaId;
    std::string topic;
    std::string type;
    std::vector<uint8_t> bytes;
    uint64_t count = 0;
  };
  struct ChunkIdx {
    uint64_t start, end, offset, length, indexLength;
    uint64_t uncompressed;
  };

  void WriteRecord(uint8_t opcode, const uint8_t* payload, uint64_t len);
  std::vector<uint8_t> BuildStatistics() const;

  FILE* f_ = nullptr;
  std::string path_;
  bool closed_ = true;
  uint64_t fileSize_ = 0;
  uint64_t dataEndOffset_ = 0;
  uint64_t messageCount_ = 0;
  uint64_t minTime_ = UINT64_MAX;
  uint64_t maxTime_ = 0;
  std::vector<SchemaRec> schemas_;
  std::vector<ChannelRec> channels_;
  std::vector<ChunkIdx> chunkIdx_;
  std::vector<std::vector<uint8_t>> chunkIndexOffsets_;
  // 当前缓冲 chunk
  std::vector<uint8_t> chunkBuf_;
  uint64_t chunkStart_ = UINT64_MAX;
  uint64_t chunkEnd_ = 0;
  std::map<uint16_t, std::vector<std::pair<uint64_t, uint64_t>>> pendingIdx_;
};

}  // namespace maicro
