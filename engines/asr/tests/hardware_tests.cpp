#include <catch2/catch_test_macros.hpp>

#include "hardware.hpp"

using voxnote::CoreCounts;
using voxnote::DeviceType;
using voxnote::recommended_threads;

TEST_CASE("threads follow min(6, P + E/2)") {
  CHECK(recommended_threads(CoreCounts{4, 8, 16}) == 6);  // Ultra 5 225H: 4 P + 8 E (+2 LP-E)
  CHECK(recommended_threads(CoreCounts{2, 4, 6}) == 4);
  CHECK(recommended_threads(CoreCounts{2, 0, 4}) == 2);    // i3-1115G4: 2 cores, SMT
  CHECK(recommended_threads(CoreCounts{8, 0, 16}) == 6);
}

TEST_CASE("threads fall back to the logical count and never go below one") {
  CHECK(recommended_threads(CoreCounts{0, 0, 4}) == 4);
  CHECK(recommended_threads(CoreCounts{0, 0, 0}) == 1);
  CHECK(recommended_threads(CoreCounts{0, 1, 1}) == 1);
}

TEST_CASE("this machine has cores and the CPU is always the first device") {
  const CoreCounts cores = voxnote::detect_cores();
  CHECK(cores.logical >= 1);
  CHECK(cores.performance + cores.efficiency >= 1);
  const auto devices = voxnote::detect_devices();
  REQUIRE_FALSE(devices.empty());
  CHECK(devices.front().type == DeviceType::Cpu);
  int expected = 0;
  for (size_t i = 1; i < devices.size(); ++i) {
    CHECK(devices[i].type == DeviceType::Vulkan);
    CHECK(devices[i].index == expected++);
  }
}
