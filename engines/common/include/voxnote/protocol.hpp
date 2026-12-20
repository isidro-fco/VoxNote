// JSON Lines protocol v1 shared by voxnote-asr and voxnote-llm (contracts/ipc, ROADMAP §7).
#pragma once

#include <functional>
#include <iosfwd>
#include <map>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

#include <nlohmann/json.hpp>

namespace voxnote {

using json = nlohmann::json;

inline constexpr int kProtocolVersion = 1;

/// Error codes of contracts/ipc/common.schema.json.
enum class ErrorCode {
  ModelNotFound,
  DeviceUnavailable,
  OutOfMemory,
  BadAudio,
  Canceled,
  ProtocolVersion,
  Internal,
};

std::string_view to_string(ErrorCode code);

/// Device types of the protocol.
enum class DeviceType { Cpu, Vulkan, Npu };

std::string_view to_string(DeviceType type);

struct DeviceInfo {
  DeviceType type;
  std::string name;
  std::optional<long long> memory_mb;
  std::optional<int> index;  // position among the devices of its type (GPUs: options.gpu_index)
};

json to_json(const DeviceInfo& device);

/// A command read from stdin.
struct Command {
  std::string id;
  std::string cmd;
  json body;  // the whole message, for command-specific fields
};

/// Result of parsing one line.
struct ParseResult {
  std::optional<Command> command;
  json error;  // a ready-to-send error event when command is empty
};

/// Parses one line of stdin. Never throws.
ParseResult parse_command(std::string_view line);

/// Builds an event that answers command `id`.
json make_event(std::string_view id, std::string_view event);

/// Builds an error event.
json make_error(std::string_view id, ErrorCode code, std::string_view message, bool retryable);

/// Writes one event as a single line and flushes.
void write_event(std::ostream& out, const json& event);

/// Sends events while a command runs.
using Emit = std::function<void(const json&)>;

/// A handler returns false to stop the loop (shutdown).
using Handler = std::function<bool(const Command&, const Emit&)>;

/// Reads commands from `in`, dispatches them and writes events to `out`, until shutdown or EOF.
/// Unknown commands get an INTERNAL error. Returns the process exit code.
int run_loop(std::istream& in, std::ostream& out, const std::map<std::string, Handler>& handlers);

/// Handlers every engine shares: hello, probe, ping and shutdown.
std::map<std::string, Handler> base_handlers(std::string engine, std::vector<DeviceType> backends,
                                             std::function<std::vector<DeviceInfo>()> probe);

/// The CPU brand string (e.g. "Intel(R) Core(TM) Ultra 5 225H"), or "CPU".
std::string cpu_name();

}  // namespace voxnote
