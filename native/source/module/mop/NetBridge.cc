#include "NetBridge.h"
#include "MaicroLogger.inl"

#include <arpa/inet.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <sys/socket.h>
#include <unistd.h>

#include <algorithm>
#include <cerrno>
#include <chrono>
#include <cstring>

// SHA1 与 Base64 仅用于 WebSocket 握手, 自带实现避免引入 openssl 依赖。
namespace {

struct Sha1 {
  uint32_t h[5] = {0x67452301u, 0xEFCDAB89u, 0x98BADCFEu, 0x10325476u,
                   0xC3D2E1F0u};
  uint64_t len = 0;
  uint8_t buf[64];
  size_t bufLen = 0;

  static uint32_t rol(uint32_t v, int b) { return (v << b) | (v >> (32 - b)); }
  void block(const uint8_t *p) {
    uint32_t w[80];
    for (int i = 0; i < 16; ++i)
      w[i] = (uint32_t(p[i * 4]) << 24) | (uint32_t(p[i * 4 + 1]) << 16) |
             (uint32_t(p[i * 4 + 2]) << 8) | p[i * 4 + 3];
    for (int i = 16; i < 80; ++i)
      w[i] = rol(w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16], 1);
    uint32_t a = h[0], b = h[1], c = h[2], d = h[3], e = h[4];
    for (int i = 0; i < 80; ++i) {
      uint32_t f, k;
      if (i < 20) { f = (b & c) | (~b & d); k = 0x5A827999u; }
      else if (i < 40) { f = b ^ c ^ d; k = 0x6ED9EBA1u; }
      else if (i < 60) { f = (b & c) | (b & d) | (c & d); k = 0x8F1BBCDCu; }
      else { f = b ^ c ^ d; k = 0xCA62C1D6u; }
      uint32_t t = rol(a, 5) + f + e + k + w[i];
      e = d; d = c; c = rol(b, 30); b = a; a = t;
    }
    h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e;
  }
  void update(const uint8_t *p, size_t n) {
    len += n;
    while (n) {
      size_t take = std::min(n, sizeof(buf) - bufLen);
      memcpy(buf + bufLen, p, take);
      bufLen += take; p += take; n -= take;
      if (bufLen == sizeof(buf)) { block(buf); bufLen = 0; }
    }
  }
  void finish(uint8_t out[20]) {
    uint64_t bits = len * 8;
    uint8_t pad = 0x80;
    update(&pad, 1);
    uint8_t zero = 0;
    while (bufLen != 56) update(&zero, 1);
    uint8_t tail[8];
    for (int i = 0; i < 8; ++i) tail[i] = (uint8_t)(bits >> (56 - i * 8));
    update(tail, 8);
    for (int i = 0; i < 5; ++i) {
      out[i * 4] = (uint8_t)(h[i] >> 24);
      out[i * 4 + 1] = (uint8_t)(h[i] >> 16);
      out[i * 4 + 2] = (uint8_t)(h[i] >> 8);
      out[i * 4 + 3] = (uint8_t)h[i];
    }
  }
};

std::string B64(const uint8_t *p, size_t n) {
  static const char CH[] =
      "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
  std::string s;
  for (size_t i = 0; i < n; i += 3) {
    uint32_t a = p[i], b = i + 1 < n ? p[i + 1] : 0, c = i + 2 < n ? p[i + 2] : 0;
    s += CH[a >> 2];
    s += CH[((a & 3) << 4) | (b >> 4)];
    s += i + 1 < n ? CH[((b & 15) << 2) | (c >> 6)] : '=';
    s += i + 2 < n ? CH[c & 63] : '=';
  }
  return s;
}

std::string AcceptKey(const std::string &key) {
  std::string s = key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
  Sha1 sha;
  sha.update((const uint8_t *)s.data(), s.size());
  uint8_t dig[20];
  sha.finish(dig);
  return B64(dig, 20);
}

// ---- TLS(可选): dlopen 系统 libssl, 无则退回纯明文, 不增加链接依赖 ----
// 函数指针签名按 OpenSSL 1.1/3.x ABI(设备实测 1.1.1)。
struct TlsApi {
  void *(*TLS_server_method)();
  void *(*SSL_CTX_new)(const void *);
  int (*SSL_CTX_use_certificate_file)(void *, const char *, int);
  int (*SSL_CTX_use_PrivateKey_file)(void *, const char *, int);
  void (*SSL_CTX_free)(void *);
  void *(*SSL_new)(void *);
  int (*SSL_set_fd)(void *, int);
  int (*SSL_accept)(void *);
  int (*SSL_read)(void *, void *, int);
  int (*SSL_write)(void *, const void *, int);
  int (*SSL_pending)(const void *);
  void (*SSL_free)(void *);
  bool ok = false;
};
TlsApi g_tls;

void LoadTls() {
  if (g_tls.ok) return;
  void *hssl = dlopen("libssl.so.1.1", RTLD_NOW | RTLD_GLOBAL);
  if (!hssl) hssl = dlopen("libssl.so.3", RTLD_NOW | RTLD_GLOBAL);
  if (!hssl) hssl = dlopen("libssl.so", RTLD_NOW | RTLD_GLOBAL);
  if (!hssl) return;
  g_tls.TLS_server_method = (void *(*)())dlsym(hssl, "TLS_server_method");
  g_tls.SSL_CTX_new = (void *(*)(const void *))dlsym(hssl, "SSL_CTX_new");
  g_tls.SSL_CTX_use_certificate_file =
      (int (*)(void *, const char *, int))dlsym(hssl, "SSL_CTX_use_certificate_file");
  g_tls.SSL_CTX_use_PrivateKey_file =
      (int (*)(void *, const char *, int))dlsym(hssl, "SSL_CTX_use_PrivateKey_file");
  g_tls.SSL_CTX_free = (void (*)(void *))dlsym(hssl, "SSL_CTX_free");
  g_tls.SSL_new = (void *(*)(void *))dlsym(hssl, "SSL_new");
  g_tls.SSL_set_fd = (int (*)(void *, int))dlsym(hssl, "SSL_set_fd");
  g_tls.SSL_accept = (int (*)(void *))dlsym(hssl, "SSL_accept");
  g_tls.SSL_read = (int (*)(void *, void *, int))dlsym(hssl, "SSL_read");
  g_tls.SSL_write = (int (*)(void *, const void *, int))dlsym(hssl, "SSL_write");
  g_tls.SSL_pending = (int (*)(const void *))dlsym(hssl, "SSL_pending");
  g_tls.SSL_free = (void (*)(void *))dlsym(hssl, "SSL_free");
  g_tls.ok = g_tls.TLS_server_method && g_tls.SSL_CTX_new && g_tls.SSL_new &&
             g_tls.SSL_accept && g_tls.SSL_read && g_tls.SSL_write;
}

// 连接读写抽象: ssl 为空走明文 socket, 否则走 TLS。
struct Conn {
  int fd = -1;
  void *ssl = nullptr;
};

// 阻塞读 n 字节(带超时)。返回 false=断开/超时。
bool ReadN(const Conn &c, uint8_t *p, size_t n, int timeoutMs) {
  size_t got = 0;
  while (got < n) {
    // TLS 记录可能已解密进内部缓存而 socket 无新数据: 先查 SSL_pending,
    // 否则 poll 空等 5s 超时会把活连接误判断开(实测 WSS 握手后立即断)。
    bool pending = c.ssl && g_tls.SSL_pending && g_tls.SSL_pending(c.ssl) > 0;
    if (!pending) {
      struct pollfd pf { c.fd, POLLIN, 0 };
      int pr = poll(&pf, 1, timeoutMs);
      if (pr <= 0) return false;
    }
    ssize_t r = c.ssl ? g_tls.SSL_read(c.ssl, p + got, (int)(n - got))
                      : recv(c.fd, p + got, n - got, 0);
    if (r <= 0) return false;
    got += (size_t)r;
  }
  return true;
}

bool WriteN(const Conn &c, const uint8_t *p, size_t n) {
  size_t sent = 0;
  while (sent < n) {
    ssize_t w = c.ssl ? g_tls.SSL_write(c.ssl, p + sent, (int)(n - sent))
                      : send(c.fd, p + sent, n - sent, MSG_NOSIGNAL);
    if (w <= 0) return false;
    sent += (size_t)w;
  }
  return true;
}

} // namespace

namespace maicro {

int NetBridge::Start(uint16_t port, LineHandler onLine,
                     const std::string &tlsCert, const std::string &tlsKey,
                     const std::string &token) {
  port_ = port;
  onLine_ = std::move(onLine);
  tlsCert_ = tlsCert;
  tlsKey_ = tlsKey;
  token_ = token;
  if (!tlsCert_.empty() && !tlsKey_.empty()) {
    LoadTls();
    if (g_tls.ok) {
      sslCtx_ = g_tls.SSL_CTX_new(g_tls.TLS_server_method());
      // X509_FILETYPE_PEM = 1
      if (!sslCtx_ ||
          g_tls.SSL_CTX_use_certificate_file(sslCtx_, tlsCert_.c_str(), 1) != 1 ||
          g_tls.SSL_CTX_use_PrivateKey_file(sslCtx_, tlsKey_.c_str(), 1) != 1) {
        MAICRO_WARN("netbridge: TLS cert load failed, plain WS only");
        if (sslCtx_) { g_tls.SSL_CTX_free(sslCtx_); sslCtx_ = nullptr; }
      }
    } else {
      MAICRO_WARN("netbridge: libssl unavailable, plain WS only");
    }
  }
  listenFd_ = socket(AF_INET, SOCK_STREAM, 0);
  if (listenFd_ < 0) return -1;
  int one = 1;
  setsockopt(listenFd_, SOL_SOCKET, SO_REUSEADDR, &one, sizeof(one));
  sockaddr_in addr{};
  addr.sin_family = AF_INET;
  addr.sin_addr.s_addr = htonl(INADDR_ANY);
  addr.sin_port = htons(port_);
  if (bind(listenFd_, (sockaddr *)&addr, sizeof(addr)) != 0) {
    MAICRO_ERROR("netbridge: bind port %u failed errno=%d", (unsigned)port_,
                 errno);
    close(listenFd_);
    listenFd_ = -1;
    return -2;
  }
  if (listen(listenFd_, 4) != 0) {
    close(listenFd_);
    listenFd_ = -1;
    return -3;
  }
  running_ = true;
  acceptThread_ = std::thread(&NetBridge::AcceptLoop, this);
  MAICRO_INFO("netbridge: listening %s0.0.0.0:%u",
              sslCtx_ ? "ws+wss://" : "ws://", (unsigned)port_);
  return 0;
}

void NetBridge::Stop() {
  if (!running_.exchange(false)) return;
  if (listenFd_ >= 0) {
    shutdown(listenFd_, SHUT_RDWR);
    close(listenFd_);
    listenFd_ = -1;
  }
  if (acceptThread_.joinable()) acceptThread_.join();
  {
    std::lock_guard<std::mutex> lk(clientsMtx_);
    for (auto *c : clients_) {
      c->alive = false;
      c->sendCv.notify_all();
    }
  }
  // 等各收线程收尾(Client 在其栈上, 必须等它退出才安全返回)。
  // 收线程 poll 周期 500ms + 发送写超时 3s, 上限给 6s。
  for (int i = 0; i < 60; ++i) {
    {
      std::lock_guard<std::mutex> lk(clientsMtx_);
      if (clients_.empty()) break;
    }
    usleep(100 * 1000);
  }
  if (sslCtx_) {
    g_tls.SSL_CTX_free(sslCtx_);
    sslCtx_ = nullptr;
  }
}

void NetBridge::AcceptLoop() {
  while (running_) {
    struct pollfd pf { listenFd_, POLLIN, 0 };
    int pr = poll(&pf, 1, 500);
    if (pr <= 0) continue;
    int fd = accept(listenFd_, nullptr, nullptr);
    if (fd < 0) continue;
    size_t n;
    {
      std::lock_guard<std::mutex> lk(clientsMtx_);
      n = clients_.size();
    }
    if (n >= 4) {
      MAICRO_WARN("netbridge: too many clients, rejecting");
      close(fd);
      continue;
    }
    int one = 1;
    setsockopt(fd, IPPROTO_TCP, TCP_NODELAY, &one, sizeof(one));
    std::thread(&NetBridge::HandleClient, this, fd).detach();
  }
}

bool NetBridge::Handshake(Client &c) {
  Conn conn{c.fd, c.ssl};
  // 读 HTTP 头(上限 8KB), 找 Sec-WebSocket-Key
  std::string head;
  uint8_t ch;
  while (head.size() < 8192) {
    if (!ReadN(conn, &ch, 1, 5000)) return false;
    head += (char)ch;
    if (head.size() >= 4 &&
        head.compare(head.size() - 4, 4, "\r\n\r\n") == 0)
      break;
  }
  // ---- 访问令牌校验(token_ 非空时强制): GET /?token=xxx HTTP/1.1 ----
  // 常量时间比较, 不匹配回 401。公网暴露时这是唯一门禁, 必须配置。
  if (!token_.empty()) {
    std::string got;
    size_t tp = head.find("token=");
    if (tp != std::string::npos) {
      size_t ts = tp + 6;
      size_t te = ts;
      while (te < head.size() && head[te] != ' ' && head[te] != '&' &&
             head[te] != '\r' && head[te] != '\n')
        ++te;
      got = head.substr(ts, te - ts);
    }
    bool ok = got.size() == token_.size();
    unsigned char diff = (unsigned char)(got.size() ^ token_.size());
    for (size_t i = 0; i < token_.size(); ++i)
      diff |= (unsigned char)((i < got.size() ? got[i] : 0) ^ token_[i]);
    if (!ok || diff != 0) {
      MAICRO_WARN("netbridge: rejected handshake (bad token)");
      const char *deny = "HTTP/1.1 401 Unauthorized\r\n"
                         "Connection: close\r\nContent-Length: 0\r\n\r\n";
      WriteN(conn, (const uint8_t *)deny, strlen(deny));
      return false;
    }
  }
  const std::string tag = "Sec-WebSocket-Key:";
  size_t pos = head.find(tag);
  if (pos == std::string::npos) {
    // 也接受小写头(浏览器统一大写, 这里宽松处理)
    std::string lower = head;
    std::transform(lower.begin(), lower.end(), lower.begin(), ::tolower);
    pos = lower.find("sec-websocket-key:");
    if (pos == std::string::npos) return false;
  }
  size_t vs = pos + tag.size();
  while (vs < head.size() && head[vs] == ' ') ++vs;
  size_t ve = head.find("\r\n", vs);
  if (ve == std::string::npos) return false;
  std::string key = head.substr(vs, ve - vs);
  std::string resp = "HTTP/1.1 101 Switching Protocols\r\n"
                     "Upgrade: websocket\r\n"
                     "Connection: Upgrade\r\n"
                     "Sec-WebSocket-Accept: " + AcceptKey(key) + "\r\n\r\n";
  return WriteN(conn, (const uint8_t *)resp.data(), resp.size());
}

bool NetBridge::EnqueueText(Client &c, const std::string &payload) {
  // 组服务端文本帧(不掩码)。长度上限 64KB 由入队侧保证。
  std::string frame;
  frame += (char)0x81; // FIN + text
  size_t n = payload.size();
  if (n < 126) {
    frame += (char)n;
  } else if (n <= 65535) {
    frame += (char)126;
    frame += (char)(n >> 8);
    frame += (char)(n & 255);
  } else {
    return false;
  }
  frame += payload;
  {
    std::lock_guard<std::mutex> lk(c.sendMtx);
    if (c.out.size() >= 256) return false; // 慢客户端丢行, 不阻塞广播
    c.out.push_back(std::move(frame));
  }
  c.sendCv.notify_one();
  return true;
}

void NetBridge::Broadcast(const std::string &line) {
  std::string payload = line;
  if (payload.empty() || payload.back() != '\n') payload += '\n';
  std::lock_guard<std::mutex> lk(clientsMtx_);
  for (auto *c : clients_)
    if (c->alive) EnqueueText(*c, payload);
}

void NetBridge::SendToDispatcher(const std::string &line) {
  NetBridge *nb = tl_netRoute;
  if (!nb) return;
  std::string payload = line;
  if (payload.empty() || payload.back() != '\n') payload += '\n';
  std::lock_guard<std::mutex> lk(nb->clientsMtx_);
  for (auto *c : nb->clients_)
    if (c->alive && c->gen == tl_netRouteGen) {
      EnqueueText(*c, payload);
      return;
    }
}

void NetBridge::RemoveClient(Client *c) {
  std::lock_guard<std::mutex> lk(clientsMtx_);
  clients_.erase(std::remove(clients_.begin(), clients_.end(), c),
                 clients_.end());
}

void NetBridge::SendLoop(Client &c) {
  Conn conn{c.fd, c.ssl};
  // 写超时: 慢客户端最多卡 3s 即判死, 不拖住 Stop()/收线程 join。
  struct timeval tv { 3, 0 };
  setsockopt(c.fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));
  while (c.alive && running_) {
    std::string frame;
    {
      std::unique_lock<std::mutex> lk(c.sendMtx);
      c.sendCv.wait_for(lk, std::chrono::milliseconds(200),
                        [&] { return !c.out.empty() || !c.alive || !running_; });
      if (!c.alive || !running_) return;
      if (c.out.empty()) continue;
      frame = std::move(c.out.front());
      c.out.erase(c.out.begin());
    }
    if (!WriteN(conn, (const uint8_t *)frame.data(), frame.size())) {
      c.alive = false;
      return;
    }
  }
}

void NetBridge::HandleClient(int fd) {
  Client c;
  c.fd = fd;
  // 嗅探首字节: 0x16 = TLS handshake -> WSS; 其他(明文 GET) -> WS。
  // MSG_PEEK 不消费数据, 两条路径都从完整流开始读。
  if (sslCtx_) {
    uint8_t first = 0;
    struct pollfd pf { fd, POLLIN, 0 };
    if (poll(&pf, 1, 5000) > 0 &&
        recv(fd, &first, 1, MSG_PEEK) == 1 && first == 0x16) {
      c.ssl = g_tls.SSL_new(sslCtx_);
      if (!c.ssl || g_tls.SSL_set_fd(c.ssl, fd) != 1 ||
          g_tls.SSL_accept(c.ssl) != 1) {
        MAICRO_WARN("netbridge: TLS accept failed fd=%d", fd);
        if (c.ssl) g_tls.SSL_free(c.ssl);
        close(fd);
        return;
      }
    }
  }
  if (!Handshake(c)) {
    if (c.ssl) g_tls.SSL_free(c.ssl);
    close(fd);
    return;
  }
  static std::atomic<uint64_t> s_gen{0};
  c.gen = ++s_gen;
  {
    std::lock_guard<std::mutex> lk(clientsMtx_);
    clients_.push_back(&c);
  }
  MAICRO_INFO("netbridge: client connected fd=%d gen=%llu", fd,
              (unsigned long long)c.gen);
  std::thread sender(&NetBridge::SendLoop, this, std::ref(c));

  Conn conn{fd, c.ssl};
  std::string inbuf;
  uint8_t frag[65536 + 14];
  std::string msg; // 跨分片文本累积
  while (c.alive && running_) {
    struct pollfd pf { fd, POLLIN, 0 };
    int pr = poll(&pf, 1, 500);
    if (pr <= 0) continue;
    uint8_t hdr[2];
    if (!ReadN(conn, hdr, 2, 5000)) break;
    bool fin = hdr[0] & 0x80;
    int opcode = hdr[0] & 0x0F;
    bool masked = hdr[1] & 0x80;
    uint64_t len = hdr[1] & 0x7F;
    if (len == 126) {
      uint8_t ext[2];
      if (!ReadN(conn, ext, 2, 5000)) break;
      len = (uint64_t(ext[0]) << 8) | ext[1];
    } else if (len == 127) {
      uint8_t ext[8];
      if (!ReadN(conn, ext, 8, 5000)) break;
      len = 0;
      for (int i = 0; i < 8; ++i) len = (len << 8) | ext[i];
    }
    if (len > 65536) {
      MAICRO_WARN("netbridge: frame too large (%llu), closing",
                  (unsigned long long)len);
      break;
    }
    uint8_t mask[4] = {0, 0, 0, 0};
    if (masked && !ReadN(conn, mask, 4, 5000)) break;
    if (len && !ReadN(conn, frag, (size_t)len, 10000)) break;
    if (masked)
      for (uint64_t i = 0; i < len; ++i) frag[i] ^= mask[i & 3];

    if (opcode == 0x8) break; // close
    if (opcode == 0x9) {      // ping -> pong
      std::string pong;
      pong += (char)0x8A;
      pong += (char)len;
      pong.append((const char *)frag, (size_t)len);
      WriteN(conn, (const uint8_t *)pong.data(), pong.size());
      continue;
    }
    if (opcode == 0xA) continue; // pong
    if (opcode != 0x1 && opcode != 0x0) continue; // 只收文本

    msg.append((const char *)frag, (size_t)len);
    if (msg.size() > 262144) { msg.clear(); continue; }
    if (!fin) continue;

    // 完整消息: 按行分发(与 MOP 行协议一致)
    inbuf += msg;
    msg.clear();
    size_t pos;
    while ((pos = inbuf.find('\n')) != std::string::npos) {
      std::string line = inbuf.substr(0, pos);
      inbuf.erase(0, pos + 1);
      if (!line.empty() && line.back() == '\r') line.pop_back();
      if (!line.empty() && onLine_) {
        tl_netRoute = this;
        tl_netRouteGen = c.gen;
        onLine_(line);
        tl_netRoute = nullptr;
        tl_netRouteGen = 0;
      }
    }
  }

  c.alive = false;
  RemoveClient(&c);
  shutdown(fd, SHUT_RDWR);
  if (sender.joinable()) sender.join();
  if (c.ssl) g_tls.SSL_free(c.ssl);
  close(fd);
  MAICRO_INFO("netbridge: client disconnected fd=%d", fd);
}

} // namespace maicro
