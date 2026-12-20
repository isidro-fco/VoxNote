// voxnote-asr: speech-to-text engine (whisper.cpp + OpenVINO GenAI). ROADMAP §8.1.
// Phase 0: protocol skeleton (hello, probe, ping, shutdown). Transcription arrives in Phase 1.
#include <vector>

#include "voxnote/cli.hpp"

int main(int argc, char** argv) {
  using namespace voxnote;
  auto probe = [] { return std::vector<DeviceInfo>{{DeviceType::Cpu, cpu_name(), std::nullopt}}; };
  auto handlers = base_handlers("asr", {DeviceType::Cpu}, probe);
  return engine_main(argc, argv, "voxnote-asr", "VoxNote speech-to-text engine", handlers);
}
