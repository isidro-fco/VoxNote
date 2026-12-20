// voxnote-llm: study AI engine (llama.cpp, JSON output constrained by grammar). ROADMAP §8.2.
// Phase 0: protocol skeleton (hello, probe, ping, shutdown). Generation arrives in Phase 4.
#include <vector>

#include "voxnote/cli.hpp"

int main(int argc, char** argv) {
  using namespace voxnote;
  auto probe = [] { return std::vector<DeviceInfo>{{DeviceType::Cpu, cpu_name(), std::nullopt, std::nullopt}}; };
  auto handlers = base_handlers("llm", {DeviceType::Cpu}, probe);
  return engine_main(argc, argv, "voxnote-llm", "VoxNote study AI engine", handlers);
}
