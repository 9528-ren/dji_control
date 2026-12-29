#include "record/McapWriter.h"

#include <cstring>

namespace maicro {
namespace {

// MCAP 全部定长字段小端; string = u32 长度 + 字节; map = u32 字节长 + 键值对。
void PutU16(std::vector<uint8_t>& b, uint16_t v) {
  b.push_back((uint8_t)(v & 0xFF));
  b.push_back((uint8_t)(v >> 8));
}
void PutU32(std::vector<uint8_t>& b, uint32_t v) {
  for (int i = 0; i < 4; ++i) b.push_back((uint8_t)((v >> (8 * i)) & 0xFF));
}
void PutU64(std::vector<uint8_t>& b, uint64_t v) {
  for (int i = 0; i < 8; ++i) b.push_back((uint8_t)((v >> (8 * i)) & 0xFF));
}
void PutStr(std::vector<uint8_t>& b, const std::string& s) {
  PutU32(b, (uint32_t)s.size());
  b.insert(b.end(), s.begin(), s.end());
}
// map<string,string> 空表: u32 字节长 0
void PutEmptyStrMap(std::vector<uint8_t>& b) { PutU32(b, 0); }
// map<u16,u64>
void PutChannelCountMap(std::vector<uint8_t>& b,
                        const std::vector<McapWriter::TopicInfo>& topics) {
  std::vector<uint8_t> m;
  for (const auto& t : topics) {
    PutU16(m, t.channelId);
    PutU64(m, t.count);
  }
  PutU32(b, (uint32_t)m.size());
  b.insert(b.end(), m.begin(), m.end());
}

const uint8_t kMagic[8] = {0x89, 'M', 'C', 'A', 'P', '0', '\r', '\n'};

enum : uint8_t {
  OP_HEADER = 0x01,
  OP_FOOTER = 0x02,
  OP_SCHEMA = 0x03,
  OP_CHANNEL = 0x04,
  OP_MESSAGE = 0x05,
  OP_CHUNK = 0x06,
  OP_MESSAGE_INDEX = 0x07,
  OP_CHUNK_INDEX = 0x08,
  OP_STATISTICS = 0x0B,
  OP_DATA_END = 0x0F,
};

}  // namespace

McapWriter::McapWriter() = default;
McapWriter::~McapWriter() { Close(); }

bool McapWriter::Open(const std::string& path) {
  Close();
  f_ = fopen(path.c_str(), "wb");
  if (!f_) return false;
  path_ = path;
  schemas_.clear();
  channels_.clear();
  chunkIdx_.clear();
  chunkIndexOffsets_.clear();
  chunkBuf_.clear();
  pendingIdx_.clear();
  fileSize_ = 0;
  dataEndOffset_ = 0;
  messageCount_ = 0;
  minTime_ = UINT64_MAX;
  maxTime_ = 0;
  chunkStart_ = UINT64_MAX;
  chunkEnd_ = 0;
  closed_ = false;

  fwrite(kMagic, 1, sizeof(kMagic), f_);
  fileSize_ += sizeof(kMagic);
  std::vector<uint8_t> h;
  PutStr(h, "ros2");
  PutStr(h, "maicro-mcap/1.0");
  WriteRecord(OP_HEADER, h.data(), h.size());
  return true;
}

void McapWriter::WriteRecord(uint8_t opcode, const uint8_t* payload,
                             uint64_t len) {
  if (!f_) return;
  uint8_t head[9];
  head[0] = opcode;
  for (int i = 0; i < 8; ++i) head[1 + i] = (uint8_t)((len >> (8 * i)) & 0xFF);
  fwrite(head, 1, sizeof(head), f_);
  if (len && payload) fwrite(payload, 1, (size_t)len, f_);
  fileSize_ += sizeof(head) + len;
}

uint16_t McapWriter::AddSchema(const std::string& name,
                               const std::string& text) {
  if (!f_) return 0;
  SchemaRec s;
  s.id = (uint16_t)(schemas_.size() + 1);
  s.name = name;
  s.text = text;
  std::vector<uint8_t> b;
  PutU16(b, s.id);
  PutStr(b, name);
  PutStr(b, "ros2msg");
  // data: u32 字节长 + .msg 原文
  PutU32(b, (uint32_t)text.size());
  b.insert(b.end(), text.begin(), text.end());
  s.bytes = b;
  schemas_.push_back(s);
  WriteRecord(OP_SCHEMA, s.bytes.data(), s.bytes.size());
  return s.id;
}

uint16_t McapWriter::AddChannel(const std::string& topic, uint16_t schemaId) {
  if (!f_) return 0;
  ChannelRec c;
  c.id = (uint16_t)(channels_.size() + 1);
  c.schemaId = schemaId;
  c.topic = topic;
  for (const auto& s : schemas_)
    if (s.id == schemaId) c.type = s.name;
  std::vector<uint8_t> b;
  PutU16(b, c.id);
  PutU16(b, schemaId);
  PutStr(b, topic);
  PutStr(b, "cdr");
  PutEmptyStrMap(b);
  c.bytes = b;
  channels_.push_back(c);
  WriteRecord(OP_CHANNEL, c.bytes.data(), c.bytes.size());
  return c.id;
}

void McapWriter::WriteMessage(uint16_t channelId, uint64_t logTimeNs,
                              uint64_t publishTimeNs, const uint8_t* data,
                              size_t len) {
  if (!f_ || !data || !len) return;
  uint64_t offsetInChunk = chunkBuf_.size();
  uint32_t seq = 0;
  for (auto& c : channels_)
    if (c.id == channelId) { seq = (uint32_t)c.count; break; }
  std::vector<uint8_t> b;
  PutU16(b, channelId);
  PutU32(b, seq);  // 每通道递增序列号
  PutU64(b, logTimeNs);
  PutU64(b, publishTimeNs);
  b.insert(b.end(), data, data + len);
  // Message 记录头(op+len)也计入 chunk 内偏移
  uint8_t head[9];
  head[0] = OP_MESSAGE;
  uint64_t plen = b.size();
  for (int i = 0; i < 8; ++i) head[1 + i] = (uint8_t)((plen >> (8 * i)) & 0xFF);
  chunkBuf_.insert(chunkBuf_.end(), head, head + sizeof(head));
  chunkBuf_.insert(chunkBuf_.end(), b.begin(), b.end());
  if (chunkStart_ == UINT64_MAX) chunkStart_ = logTimeNs;
  if (logTimeNs < chunkStart_) chunkStart_ = logTimeNs;
  if (logTimeNs > chunkEnd_) chunkEnd_ = logTimeNs;
  if (logTimeNs < minTime_) minTime_ = logTimeNs;
  if (logTimeNs > maxTime_) maxTime_ = logTimeNs;
  pendingIdx_[channelId].push_back({logTimeNs, offsetInChunk});
  for (auto& c : channels_)
    if (c.id == channelId) { c.count++; break; }
  messageCount_++;
  if (chunkBuf_.size() >= 1024 * 1024) FlushChunk();
}

void McapWriter::FlushChunk() {
  if (!f_ || chunkBuf_.empty()) return;
  uint64_t chunkOffset = fileSize_;
  std::vector<uint8_t> c;
  PutU64(c, chunkStart_);
  PutU64(c, chunkEnd_);
  PutU64(c, chunkBuf_.size());  // uncompressed_size
  PutU32(c, 0);                 // uncompressed_crc32: 0=不校验
  PutStr(c, "");                // compression: 无压缩
  PutU64(c, chunkBuf_.size());  // records_len
  c.insert(c.end(), chunkBuf_.begin(), chunkBuf_.end());
  WriteRecord(OP_CHUNK, c.data(), c.size());
  uint64_t chunkLength = fileSize_ - chunkOffset;

  // MessageIndex(每通道): 时间 + chunk 内记录起始偏移
  std::vector<uint8_t> idx;
  for (const auto& kv : pendingIdx_) {
    std::vector<uint8_t> b;
    PutU16(b, kv.first);
    std::vector<uint8_t> entries;
    for (const auto& e : kv.second) {
      PutU64(entries, e.first);
      PutU64(entries, e.second);
    }
    PutU32(b, (uint32_t)entries.size());
    b.insert(b.end(), entries.begin(), entries.end());
    WriteRecord(OP_MESSAGE_INDEX, b.data(), b.size());
    // chunk_index.message_index_offsets: channel_id -> index 记录相对 chunk 起点偏移
    PutU16(idx, kv.first);
    PutU64(idx, fileSize_ - (9 + b.size()) - chunkOffset);
  }
  ChunkIdx ci;
  ci.start = chunkStart_;
  ci.end = chunkEnd_;
  ci.offset = chunkOffset;
  ci.length = chunkLength;
  ci.uncompressed = chunkBuf_.size();
  ci.indexLength = 0;  // 下面累加
  // 把 message_index_offsets map 序列化进 ChunkIndex 时统一组装
  chunkIdx_.push_back(ci);
  // 暂存本 chunk 的 offsets map 字节(复用 pendingIdx_ 结构): 直接生成记录字节
  std::vector<uint8_t> offMap;
  PutU32(offMap, (uint32_t)idx.size());
  offMap.insert(offMap.end(), idx.begin(), idx.end());
  // ChunkIndex 在 Close 时统一写 summary, 这里先缓存 offsets+长度
  // 用 channels_ 之外的容器: 借用 chunkIdx_ 扩展字段不可行, 单独存:
  chunkIndexOffsets_.push_back(offMap);
  uint64_t idxBytes = 0;
  for (const auto& kv : pendingIdx_) {
    idxBytes += 9 + 2 + 4 + kv.second.size() * 16;
  }
  chunkIdx_.back().indexLength = idxBytes;

  chunkBuf_.clear();
  pendingIdx_.clear();
  chunkStart_ = UINT64_MAX;
  chunkEnd_ = 0;
}

std::vector<uint8_t> McapWriter::BuildStatistics() const {
  std::vector<uint8_t> b;
  PutU64(b, messageCount_);
  PutU16(b, (uint16_t)schemas_.size());
  PutU32(b, (uint32_t)channels_.size());
  PutU32(b, 0);  // attachment_count
  PutU32(b, 0);  // metadata_count
  PutU32(b, (uint32_t)chunkIdx_.size());
  PutU64(b, messageCount_ ? minTime_ : 0);
  PutU64(b, maxTime_);
  std::vector<TopicInfo> topics;
  for (const auto& c : channels_) {
    TopicInfo t;
    t.channelId = c.id;
    t.name = c.topic;
    t.type = c.type;
    t.count = c.count;
    topics.push_back(t);
  }
  PutChannelCountMap(b, topics);
  return b;
}

void McapWriter::Close() {
  if (!f_) return;
  if (!closed_) {
    FlushChunk();
    // DataEnd
    std::vector<uint8_t> de;
    PutU32(de, 0);  // data_section_crc: 0=不校验
    WriteRecord(OP_DATA_END, de.data(), de.size());
    dataEndOffset_ = fileSize_;
    uint64_t summaryStart = fileSize_;
    // Summary: 重复 Schema/Channel + ChunkIndex + Statistics
    for (const auto& s : schemas_)
      WriteRecord(OP_SCHEMA, s.bytes.data(), s.bytes.size());
    for (const auto& c : channels_)
      WriteRecord(OP_CHANNEL, c.bytes.data(), c.bytes.size());
    for (size_t i = 0; i < chunkIdx_.size(); ++i) {
      const auto& ci = chunkIdx_[i];
      std::vector<uint8_t> b;
      PutU64(b, ci.start);
      PutU64(b, ci.end);
      PutU64(b, ci.offset);
      PutU64(b, ci.length);
      b.insert(b.end(), chunkIndexOffsets_[i].begin(),
               chunkIndexOffsets_[i].end());
      PutU64(b, ci.indexLength);
      PutStr(b, "");               // compression
      PutU64(b, ci.uncompressed);  // compressed_size(无压缩=原始大小)
      PutU64(b, ci.uncompressed);  // uncompressed_size
      WriteRecord(OP_CHUNK_INDEX, b.data(), b.size());
    }
    std::vector<uint8_t> st = BuildStatistics();
    WriteRecord(OP_STATISTICS, st.data(), st.size());
    // Footer: summary_offset_start=0 表示无 SummaryOffset 段
    std::vector<uint8_t> ft;
    PutU64(ft, summaryStart);
    PutU64(ft, 0);
    PutU32(ft, 0);  // summary_crc
    WriteRecord(OP_FOOTER, ft.data(), ft.size());
    fwrite(kMagic, 1, sizeof(kMagic), f_);
    fileSize_ += sizeof(kMagic);
    closed_ = true;
  }
  fclose(f_);
  f_ = nullptr;
}

std::string McapWriter::MetadataYaml(const std::string& mcapFileName) const {
  uint64_t start = messageCount_ ? minTime_ : 0;
  uint64_t duration = maxTime_ > start ? maxTime_ - start : 0;
  std::string y;
  y += "rosbag2_bagfile_information:\n";
  y += "  version: 4\n";
  y += "  storage_identifier: mcap\n";
  y += "  relative_file_paths:\n";
  y += "    - " + mcapFileName + "\n";
  y += "  duration:\n";
  y += "    nanoseconds: " + std::to_string(duration) + "\n";
  y += "  starting_time:\n";
  y += "    nanoseconds_since_epoch: " + std::to_string(start) + "\n";
  y += "  message_count: " + std::to_string(messageCount_) + "\n";
  y += "  topics_with_message_count:\n";
  for (const auto& c : channels_) {
    y += "    - topic_metadata:\n";
    y += "        name: " + c.topic + "\n";
    y += "        type: " + c.type + "\n";
    y += "        serialization_format: cdr\n";
    y += "        offered_qos_profiles: \"\"\n";
    y += "      message_count: " + std::to_string(c.count) + "\n";
  }
  y += "  compression_format: \"\"\n";
  y += "  compression_mode: \"\"\n";
  return y;
}

}  // namespace maicro
