#pragma once

#include <atomic>
#include <string>
#include <thread>

#include "controller/FlightController.h"
#include "vehicle/VehicleBase.h"

namespace maicro {

// M400 控制台 ROS 桥的载荷侧服务端: 经 unix socket 接受
// STATUS / TAKEOFF / LANDING 行请求, 回 JSON 回执。
// 与 MOP 并存(网页/App 链路不受影响), 只服务同 uid 的本机客户端。
class RosFlightBridge {
 public:
  RosFlightBridge(FlightController &flight, VehicleBase &vehicle, bool readOnly);
  ~RosFlightBridge();

  bool Start(const char *path);

 private:
  void Run();
  void HandleClient(int client);
  std::string Respond(const std::string &request);

  FlightController &flight_;
  VehicleBase &vehicle_;
  bool readOnly_;
  int listener_ = -1;
  std::string path_;
  std::atomic<bool> running_{false};
  std::thread thread_;
};

}  // namespace maicro
