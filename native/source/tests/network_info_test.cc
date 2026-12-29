#include "NetworkInfo.h"
#include <cassert>
#include <iostream>
using namespace maicro::network_info;
int main() {
  assert(!ValidId("x\nTAKEOFF"));
  assert(Handle("NET,13,GET,TAKEOFF")[0] == "NET,13,ERROR,verb\n");
  assert(Handle("NET,12\n,GET")[0] == "NET,0,ERROR,request_id\n");
  Snapshot failed; failed.error = 13;
  assert(Encode("42", failed)[0] == "NET,42,ERROR,interfaces_errno_13\n");
  Snapshot sample; Interface nic;
  nic.name = "test,a\n"; nic.flags = IFF_UP | IFF_RUNNING; nic.mtu = 1500;
  nic.mac = "aa:bb:cc:dd:ee:ff"; nic.gateway = "192.168.42.1";
  nic.addresses.push_back({"4", "192.168.42.140", "192.168.42.255", 24});
  nic.addresses.push_back({"6", "fe80::1%test", "", 64}); sample.interfaces.push_back(nic);
  const auto lines = Encode("42", sample);
  assert(lines.size() == 5 && lines.front() == "NET,42,BEGIN,1,1\n" && lines.back() == "NET,42,END,3\n");
  assert(lines[1].find("test%2Ca%0A") != std::string::npos);
  for (const auto &line : lines) assert(std::count(line.begin(), line.end(), '\n') == 1 && line.size() < 512);
  auto real = Collect(); assert(!real.error && !real.interfaces.empty());
  for (const auto &line : Encode("1", real)) std::cout << line;
  std::cout << "NETWORK_INFO_TESTS_PASSED\n";
}
