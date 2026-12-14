#pragma once
#include <atomic>
#include <condition_variable>
#include <cstdint>
#include <functional>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

namespace maicro {
class MopCommandServer;

// 指令路由(thread_local): 指令处理线程内产生的同步响应只回发起连接。
// 定义在 MopCommandServer.cc。gen 为客户端代际号(fd 复用防串台)。
class NetBridge;
extern thread_local NetBridge *tl_netRoute;
extern thread_local uint64_t tl_netRouteGen;

/**
 * WebSocket 网络桥接 (RFC6455 服务端, 无第三方依赖)。
 *
 * 让网页平台直连载荷: 文本行协议与 MOP 完全一致(逐行、\n 结尾),
 * 收到一行即转发 MopCommandServer::DispatchNetLine —— 与遥控器 App
 * 走同一套指令分发、同一套 ACK 语义, 业务代码零改动。
 *
 * 回包路由: 指令处理线程内产生的同步响应只发回发起指令的这条连接
 * (thread_local 路由, 见 MopCommandServer::QueueResponse);
 * HB/RTK/POS/EVT 等主动事件广播给所有连接。
 *
 * 安全边界: token 非空时握手校验 ?token= 查询参数(常量时间比较),
 * 不匹配直接拒绝; token 为空仅限受控内网。公网暴露必须设 token + TLS。
 * 单帧上限 64KB, 连接数上限 4。
 */
class NetBridge {
public:
  using LineHandler = std::function<void(const std::string &)>;

  NetBridge() = default;
  ~NetBridge() { Stop(); }

  /// 启动监听线程。失败只返回非 0, 不影响载荷其余功能。
  /// tlsCert/tlsKey 非空且系统有 libssl 时, 同端口自动识别 TLS:
  /// 首字节 0x16 走 WSS(HTTPS 预览页可连), 否则走明文 WS。
  /// token 非空时要求握手 URL 带 ?token=<值>, 否则 401 拒绝。
  int Start(uint16_t port, LineHandler onLine,
            const std::string &tlsCert = "", const std::string &tlsKey = "",
            const std::string &token = "");
  void Stop();

  /// 广播一行给所有已握手连接(自动补 \n)。线程安全, 慢客户端丢行不阻塞。
  void Broadcast(const std::string &line);
  /// 当前已握手客户端数(失联保护判据)。线程安全。
  size_t ClientCount() {
    std::lock_guard<std::mutex> lk(clientsMtx_);
    return clients_.size();
  }
  /// 只发给当前指令发起连接(在指令处理线程内调用)。无路由时静默丢弃。
  void SendToDispatcher(const std::string &line);

private:
  struct Client {
    int fd = -1;
    void *ssl = nullptr; // TLS 会话(SSL*), 明文连接为空
    uint64_t gen = 0; // 代际号: fd 会被复用, 路由按代际匹配防串台
    std::mutex sendMtx;
    std::condition_variable sendCv;
    std::vector<std::string> out;
    std::atomic<bool> alive{true};
  };

  void AcceptLoop();
  void HandleClient(int fd);
  bool Handshake(Client &c);
  void SendLoop(Client &c);
  /// 组一个文本帧并写入 c.out(加锁)。返回 false=队列满已丢弃。
  bool EnqueueText(Client &c, const std::string &payload);
  void RemoveClient(Client *c);

  uint16_t port_ = 8766;
  int listenFd_ = -1;
  std::atomic<bool> running_{false};
  void *sslCtx_ = nullptr; // SSL_CTX*, libssl 动态加载失败时为空(仅明文)
  std::string tlsCert_, tlsKey_;
  std::string token_; // 访问令牌(空=不校验, 仅限内网)
  LineHandler onLine_;
  std::thread acceptThread_;
  std::mutex clientsMtx_;
  std::vector<Client *> clients_;
};

} // namespace maicro
