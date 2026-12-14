#include "RosFlightBridge.h"

#include <cstring>
#include <poll.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/un.h>
#include <unistd.h>

#include "MaicroLogger.inl"

namespace maicro {
namespace {

const char *FlightState(E_MaicroFlightStatus state) {
  switch (state) {
    case MAICRO_FLIGHT_STATUS_STOPED: return "ground";
    case MAICRO_FLIGHT_STATUS_ON_GROUND: return "motors_on_ground";
    case MAICRO_FLIGHT_STATUS_IN_AIR: return "air";
    default: return "unknown";
  }
}

std::string Rejected(const char *reason) {
  return std::string("{\"queued\":false,\"reason\":\"") + reason + "\"}\n";
}

}  // namespace

RosFlightBridge::RosFlightBridge(FlightController &flight, VehicleBase &vehicle,
                                 bool readOnly)
    : flight_(flight), vehicle_(vehicle), readOnly_(readOnly) {}

RosFlightBridge::~RosFlightBridge() {
  running_ = false;
  if (thread_.joinable()) thread_.join();
  if (listener_ >= 0) close(listener_);
  if (!path_.empty()) unlink(path_.c_str());
}

bool RosFlightBridge::Start(const char *path) {
  sockaddr_un address{};
  address.sun_family = AF_UNIX;
  if (path[0] != '/' || std::strlen(path) >= sizeof(address.sun_path)) return false;
  std::memcpy(address.sun_path, path, std::strlen(path) + 1);
  listener_ = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC | SOCK_NONBLOCK, 0);
  if (listener_ < 0) return false;
  // 旧 socket 文件残留(上次进程未优雅退出)时先 unlink, 否则 bind 失败。
  unlink(path);
  if (bind(listener_, reinterpret_cast<sockaddr *>(&address), sizeof(address)) != 0)
    return false;
  path_ = path;
  if (chmod(path, S_IRUSR | S_IWUSR) != 0 || listen(listener_, 4) != 0)
    return false;
  running_ = true;
  thread_ = std::thread(&RosFlightBridge::Run, this);
  return true;
}

void RosFlightBridge::Run() {
  pollfd event{listener_, POLLIN, 0};
  while (running_) {
    if (poll(&event, 1, 250) <= 0 || !(event.revents & POLLIN)) continue;
    int client = accept4(listener_, nullptr, nullptr, SOCK_CLOEXEC);
    if (client < 0) continue;
    HandleClient(client);
    close(client);
  }
}

void RosFlightBridge::HandleClient(int client) {
  ucred credentials{};
  socklen_t size = sizeof(credentials);
  if (getsockopt(client, SOL_SOCKET, SO_PEERCRED, &credentials, &size) != 0 ||
      credentials.uid != geteuid()) return;

  timeval timeout{1, 0};
  setsockopt(client, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof(timeout));
  setsockopt(client, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof(timeout));
  std::string request;
  while (request.size() < 16 && running_) {
    char byte;
    if (recv(client, &byte, sizeof(byte), 0) != 1) return;
    if (byte == '\n') {
      const auto reply = Respond(request);
      size_t sent = 0;
      while (sent < reply.size()) {
        auto count = send(client, reply.data() + sent, reply.size() - sent, MSG_NOSIGNAL);
        if (count <= 0) return;
        sent += static_cast<size_t>(count);
      }
      return;
    }
    request.push_back(byte);
  }
}

std::string RosFlightBridge::Respond(const std::string &request) {
  // 合并树适配: 用实时 QueryDroneStatus 代替旧版 ReadVoiceFlightTelemetry。
  E_MaicroFlightStatus status = MAICRO_FLIGHT_STATUS_STOPED;
  const bool sdkReady = vehicle_.IsFlightCtrlReady();
  const bool fresh = sdkReady && vehicle_.QueryDroneStatus(status) == 0;
  if (request == "STATUS") {
    return std::string("{\"sdk_ready\":") + (sdkReady ? "true" : "false") +
        ",\"telemetry_ready\":" + (fresh ? "true" : "false") +
        ",\"read_only\":" + (readOnly_ ? "true" : "false") +
        ",\"flight_state\":\"" + (fresh ? FlightState(status) : "unknown") + "\"}\n";
  }
  if (request != "TAKEOFF" && request != "LANDING") return Rejected("unsupported_action");
  if (readOnly_) return Rejected("read_only");
  if (!fresh) return Rejected("fresh_telemetry_unavailable");

  const bool takeoff = request == "TAKEOFF";
  const auto required = takeoff ? MAICRO_FLIGHT_STATUS_STOPED : MAICRO_FLIGHT_STATUS_IN_AIR;
  if (status != required) return Rejected("flight_state_mismatch");
  if (!flight_.PostRosCommand(takeoff ? FlightCmd::TAKEOFF : FlightCmd::LANDING))
    return Rejected("flight_controller_busy");
  return "{\"queued\":true}\n";
}

}  // namespace maicro
