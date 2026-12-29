#pragma once
// Read-only Linux interface snapshot. No shell, privilege or flight/RTK dependency.
#include <arpa/inet.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netpacket/packet.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <unistd.h>
#include <algorithm>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <map>
#include <sstream>
#include <string>
#include <vector>

namespace maicro { namespace network_info {
struct Address { std::string family, value, broadcast; unsigned prefix = 0; };
struct Interface {
  std::string name, mac, gateway;
  unsigned flags = 0, mtu = 0;
  std::vector<Address> addresses;
};
struct Snapshot { std::vector<Interface> interfaces; int error = 0; };

inline std::string Escape(const std::string &text) {
  std::string out;
  for (unsigned char c : text) {
    if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') ||
        (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == ':') out += c;
    else { char b[4]; std::snprintf(b, sizeof(b), "%%%02X", c); out += b; }
  }
  return out;
}
inline unsigned Prefix(const unsigned char *bytes, unsigned count) {
  unsigned result = 0;
  for (unsigned i = 0; i < count; ++i)
    for (unsigned mask = 128; mask; mask >>= 1) result += (bytes[i] & mask) ? 1 : 0;
  return result;
}
inline Snapshot Collect() {
  Snapshot snapshot;
  ifaddrs *head = nullptr;
  if (getifaddrs(&head) != 0) { snapshot.error = errno; return snapshot; }
  std::map<std::string, Interface> interfaces;
  unsigned addressCount = 0;
  int fd = socket(AF_INET, SOCK_DGRAM | SOCK_CLOEXEC, 0);
  for (const ifaddrs *p = head; p; p = p->ifa_next) {
    if (!p->ifa_name || std::strlen(p->ifa_name) >= IFNAMSIZ) continue;
    const std::string name(p->ifa_name);
    if (!interfaces.count(name) && interfaces.size() >= 64) { snapshot.error = EOVERFLOW; break; }
    auto &entry = interfaces[name];
    entry.name = name; entry.flags = p->ifa_flags;
    if (fd >= 0 && !entry.mtu) {
      ifreq req{};
      std::memcpy(req.ifr_name, name.c_str(), name.size() + 1);
      if (ioctl(fd, SIOCGIFMTU, &req) == 0 && req.ifr_mtu > 0) entry.mtu = req.ifr_mtu;
    }
    if (!p->ifa_addr) continue;
    const int family = p->ifa_addr->sa_family;
    if (family == AF_PACKET) {
      auto *link = reinterpret_cast<const sockaddr_ll *>(p->ifa_addr);
      if (link->sll_halen > sizeof(link->sll_addr)) continue;
      for (unsigned i = 0; i < link->sll_halen; ++i) {
        char b[4]; std::snprintf(b, sizeof(b), i ? ":%02x" : "%02x", link->sll_addr[i]); entry.mac += b;
      }
    } else if (family == AF_INET || family == AF_INET6) {
      if (++addressCount > 256) { snapshot.error = EOVERFLOW; break; }
      Address address;
      address.family = family == AF_INET ? "4" : "6";
      char b[INET6_ADDRSTRLEN]{};
      if (family == AF_INET) {
        const auto *value = reinterpret_cast<const sockaddr_in *>(p->ifa_addr);
        if (!inet_ntop(family, &value->sin_addr, b, sizeof(b))) continue;
        address.value = b;
        if (p->ifa_netmask) address.prefix = Prefix(reinterpret_cast<const unsigned char *>(
            &reinterpret_cast<const sockaddr_in *>(p->ifa_netmask)->sin_addr), 4);
        if ((p->ifa_flags & IFF_BROADCAST) && p->ifa_broadaddr &&
            inet_ntop(family, &reinterpret_cast<const sockaddr_in *>(p->ifa_broadaddr)->sin_addr, b, sizeof(b)))
          address.broadcast = b;
      } else {
        const auto *value = reinterpret_cast<const sockaddr_in6 *>(p->ifa_addr);
        if (!inet_ntop(family, &value->sin6_addr, b, sizeof(b))) continue;
        address.value = b;
        if (IN6_IS_ADDR_LINKLOCAL(&value->sin6_addr)) address.value += "%" + name;
        if (p->ifa_netmask) address.prefix = Prefix(reinterpret_cast<const unsigned char *>(
            &reinterpret_cast<const sockaddr_in6 *>(p->ifa_netmask)->sin6_addr), 16);
      }
      entry.addresses.push_back(address);
    }
  }
  if (fd >= 0) close(fd);
  freeifaddrs(head);
  // /proc/net/route represents IPv4 addresses as little-endian hex on Linux.
  std::ifstream routes("/proc/net/route");
  std::string line; std::getline(routes, line);
  while (std::getline(routes, line)) {
    std::istringstream row(line); std::string name, destination, gateway; unsigned flags;
    if (!(row >> name >> destination >> gateway >> std::hex >> flags) ||
        destination != "00000000" || !(flags & 1) || !interfaces.count(name)) continue;
    char *end = nullptr; unsigned long raw = std::strtoul(gateway.c_str(), &end, 16);
    if (gateway.size() != 8 || !end || *end || raw > 0xffffffffUL || !raw) continue;
    char b[32]; std::snprintf(b, sizeof(b), "%lu.%lu.%lu.%lu", raw & 255,
        (raw >> 8) & 255, (raw >> 16) & 255, (raw >> 24) & 255);
    interfaces[name].gateway = b;
  }
  for (const auto &entry : interfaces) snapshot.interfaces.push_back(entry.second);
  return snapshot;
}
inline bool ValidId(const std::string &id) {
  return !id.empty() && id.size() <= 9 &&
      std::all_of(id.begin(), id.end(), [](char c) { return c >= '0' && c <= '9'; });
}
inline std::vector<std::string> Encode(const std::string &id, const Snapshot &snapshot) {
  if (!ValidId(id)) return {"NET,0,ERROR,request_id\n"};
  const std::string prefix = "NET," + id + ",";
  if (snapshot.error) return {prefix + "ERROR,interfaces_errno_" + std::to_string(snapshot.error) + "\n"};
  if (snapshot.interfaces.size() > 64) return {prefix + "ERROR,too_many_interfaces\n"};
  std::vector<std::string> result{prefix + "BEGIN,1," + std::to_string(snapshot.interfaces.size()) + "\n"};
  unsigned rows = 0;
  for (const auto &entry : snapshot.interfaces) {
    const std::string name = Escape(entry.name);
    result.push_back(prefix + "IFACE," + name + "," + ((entry.flags & IFF_UP) ? "1" : "0") +
        "," + ((entry.flags & IFF_RUNNING) ? "1" : "0") + "," + std::to_string(entry.mtu) +
        "," + Escape(entry.mac) + "," + Escape(entry.gateway) + "\n");
    ++rows;
    for (const auto &address : entry.addresses) {
      if (++rows > 320) return {prefix + "ERROR,too_many_addresses\n"};
      result.push_back(prefix + "ADDR," + name + "," + address.family + "," + Escape(address.value) +
          "," + std::to_string(address.prefix) + "," + Escape(address.broadcast) + "\n");
    }
  }
  result.push_back(prefix + "END," + std::to_string(rows) + "\n");
  return result;
}
inline std::vector<std::string> Handle(const std::string &command) {
  const auto split = command.find(',', 4);
  if (command.compare(0, 4, "NET,") || split == std::string::npos) return {"NET,0,ERROR,args\n"};
  const std::string id = command.substr(4, split - 4);
  if (!ValidId(id)) return {"NET,0,ERROR,request_id\n"};
  if (command.substr(split + 1) != "GET") return {"NET," + id + ",ERROR,verb\n"};
  return Encode(id, Collect());
}
}} // namespace maicro::network_info
