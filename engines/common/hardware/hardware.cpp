#include "hardware.hpp"

#include <algorithm>
#include <fstream>
#include <sstream>
#include <string>
#include <thread>

#include "ggml-backend.h"

#if defined(_WIN32)
#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>

#include <vector>
#endif

namespace voxnote {
namespace {

#if defined(__linux__)
/// Counts the CPUs in a sysfs list such as "0-3,8,10-11".
int count_cpu_list(const std::string& list) {
  int count = 0;
  std::stringstream ss(list);
  std::string part;
  while (std::getline(ss, part, ',')) {
    if (part.empty()) continue;
    const auto dash = part.find('-');
    try {
      if (dash == std::string::npos) {
        std::stoi(part);
        ++count;
      } else {
        count += std::stoi(part.substr(dash + 1)) - std::stoi(part.substr(0, dash)) + 1;
      }
    } catch (const std::exception&) {
      return 0;
    }
  }
  return count;
}

int read_cpu_list(const char* path) {
  std::ifstream in(path);
  std::string line;
  return std::getline(in, line) ? count_cpu_list(line) : 0;
}
#endif

}  // namespace

int recommended_threads(const CoreCounts& cores) {
  int n = cores.performance + cores.efficiency / 2;
  if (n <= 0) n = cores.logical;
  return std::clamp(n, 1, 6);
}

CoreCounts detect_cores() {
  CoreCounts c;
  c.logical = static_cast<int>(std::thread::hardware_concurrency());
#if defined(__linux__)
  // Intel hybrid CPUs expose two PMUs; their cpu lists are logical CPUs (P cores have SMT).
  const int p_logical = read_cpu_list("/sys/devices/cpu_core/cpus");
  const int e_logical = read_cpu_list("/sys/devices/cpu_atom/cpus");
  if (p_logical > 0 || e_logical > 0) {
    std::ifstream active("/sys/devices/system/cpu/smt/active");
    int smt_on = 0;
    active >> smt_on;
    c.performance = smt_on ? p_logical / 2 : p_logical;
    c.efficiency = e_logical;
    return c;
  }
  // Not hybrid: physical cores = logical / threads per core.
  std::ifstream siblings("/sys/devices/system/cpu/cpu0/topology/thread_siblings_list");
  std::string line;
  int per_core = std::getline(siblings, line) ? count_cpu_list(line) : 1;
  c.performance = c.logical / std::max(1, per_core);
#elif defined(_WIN32)
  DWORD len = 0;
  GetLogicalProcessorInformationEx(RelationProcessorCore, nullptr, &len);
  std::vector<char> buf(len);
  auto* info = reinterpret_cast<SYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX*>(buf.data());
  if (len > 0 && GetLogicalProcessorInformationEx(RelationProcessorCore, info, &len)) {
    BYTE max_class = 0;
    for (DWORD off = 0; off < len;) {
      auto* p = reinterpret_cast<SYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX*>(buf.data() + off);
      max_class = std::max(max_class, p->Processor.EfficiencyClass);
      off += p->Size;
    }
    for (DWORD off = 0; off < len;) {
      auto* p = reinterpret_cast<SYSTEM_LOGICAL_PROCESSOR_INFORMATION_EX*>(buf.data() + off);
      // On hybrid CPUs the highest class is the P cores; on the rest every core is class 0.
      if (p->Processor.EfficiencyClass == max_class) {
        ++c.performance;
      } else {
        ++c.efficiency;
      }
      off += p->Size;
    }
  }
#endif
  return c;
}

std::vector<DeviceInfo> detect_devices() {
  std::vector<DeviceInfo> devices{{DeviceType::Cpu, cpu_name(), std::nullopt, std::nullopt}};
  int gpu = 0;
  for (size_t i = 0; i < ggml_backend_dev_count(); ++i) {
    ggml_backend_dev_t dev = ggml_backend_dev_get(i);
    const auto type = ggml_backend_dev_type(dev);
    if (type != GGML_BACKEND_DEVICE_TYPE_GPU && type != GGML_BACKEND_DEVICE_TYPE_IGPU) continue;
    size_t free = 0;
    size_t total = 0;
    ggml_backend_dev_memory(dev, &free, &total);
    const char* desc = ggml_backend_dev_description(dev);
    DeviceInfo d{DeviceType::Vulkan, desc != nullptr && *desc ? desc : ggml_backend_dev_name(dev),
                 std::nullopt, gpu++};
    if (total > 0) d.memory_mb = static_cast<long long>(total / (1024 * 1024));
    devices.push_back(std::move(d));
  }
  return devices;
}

}  // namespace voxnote
