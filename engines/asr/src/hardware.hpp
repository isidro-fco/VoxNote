// Hardware discovery for voxnote-asr: compute devices (ggml backends) and the thread policy.
#pragma once

#include <vector>

#include "voxnote/protocol.hpp"

namespace voxnote {

/// CPU cores split by kind. Non-hybrid CPUs report every physical core as performance.
struct CoreCounts {
  int performance = 0;
  int efficiency = 0;
  int logical = 0;
};

/// ROADMAP §8.1: min(6, P + E/2), at least 1. Falls back to the logical count when the
/// split is unknown.
int recommended_threads(const CoreCounts& cores);

/// Detects the cores of this machine (Intel hybrid on Linux and Windows; others best effort).
CoreCounts detect_cores();

/// The CPU plus every GPU ggml can use (only Vulkan GPUs in a Vulkan build). GPU indexes match
/// whisper_context_params::gpu_device.
std::vector<DeviceInfo> detect_devices();

}  // namespace voxnote
