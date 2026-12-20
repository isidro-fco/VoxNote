#include "voxnote/protocol.hpp"

#include <algorithm>
#include <cctype>
#include <istream>
#include <mutex>
#include <ostream>

#include "voxnote/version.hpp"

#if defined(_MSC_VER)
#include <intrin.h>
#elif defined(__x86_64__) || defined(__i386__)
#include <cpuid.h>
#endif

namespace voxnote {

std::string_view to_string(ErrorCode code) {
  switch (code) {
    case ErrorCode::ModelNotFound: return "MODEL_NOT_FOUND";
    case ErrorCode::DeviceUnavailable: return "DEVICE_UNAVAILABLE";
    case ErrorCode::OutOfMemory: return "OUT_OF_MEMORY";
    case ErrorCode::BadAudio: return "BAD_AUDIO";
    case ErrorCode::Canceled: return "CANCELED";
    case ErrorCode::ProtocolVersion: return "PROTOCOL_VERSION";
    case ErrorCode::Internal: return "INTERNAL";
  }
  return "INTERNAL";
}

std::string_view to_string(DeviceType type) {
  switch (type) {
    case DeviceType::Cpu: return "CPU";
    case DeviceType::Vulkan: return "VULKAN";
    case DeviceType::Npu: return "NPU";
  }
  return "CPU";
}

json to_json(const DeviceInfo& device) {
  json j = {{"type", to_string(device.type)}, {"name", device.name}};
  if (device.memory_mb) {
    j["memory_mb"] = *device.memory_mb;
  }
  if (device.index) {
    j["index"] = *device.index;
  }
  return j;
}

json make_event(std::string_view id, std::string_view event) {
  return json{{"v", kProtocolVersion}, {"id", id}, {"event", event}};
}

json make_error(std::string_view id, ErrorCode code, std::string_view message, bool retryable) {
  json e = make_event(id, "error");
  e["code"] = to_string(code);
  e["message"] = message;
  e["retryable"] = retryable;
  return e;
}

ParseResult parse_command(std::string_view line) {
  json msg = json::parse(line, nullptr, /*allow_exceptions=*/false);
  if (msg.is_discarded() || !msg.is_object()) {
    return {std::nullopt, make_error("-", ErrorCode::Internal, "La línea no es un objeto JSON", false)};
  }
  std::string id = "-";
  if (auto it = msg.find("id"); it != msg.end() && it->is_string() && !it->get<std::string>().empty()) {
    id = it->get<std::string>();
  } else {
    return {std::nullopt, make_error(id, ErrorCode::Internal, "Falta el campo id", false)};
  }
  auto v = msg.find("v");
  if (v == msg.end() || !v->is_number_integer() || v->get<int>() != kProtocolVersion) {
    return {std::nullopt, make_error(id, ErrorCode::ProtocolVersion,
                                     "Versión de protocolo no soportada (se espera v=1)", false)};
  }
  auto cmd = msg.find("cmd");
  if (cmd == msg.end() || !cmd->is_string()) {
    return {std::nullopt, make_error(id, ErrorCode::Internal, "Falta el campo cmd", false)};
  }
  return {Command{id, cmd->get<std::string>(), std::move(msg)}, nullptr};
}

void write_event(std::ostream& out, const json& event) {
  // Worker threads emit too: one lock keeps every event on its own line.
  static std::mutex mutex;
  // dump() never emits raw newlines, so each event stays on one line.
  std::string line = event.dump(-1, ' ', /*ensure_ascii=*/false, json::error_handler_t::replace);
  std::lock_guard<std::mutex> lock(mutex);
  out << line << '\n';
  out.flush();
}

int run_loop(std::istream& in, std::ostream& out, const std::map<std::string, Handler>& handlers) {
  const Emit emit = [&out](const json& event) { write_event(out, event); };
  std::string line;
  while (std::getline(in, line)) {
    if (!line.empty() && line.back() == '\r') {
      line.pop_back();
    }
    if (std::all_of(line.begin(), line.end(), [](unsigned char c) { return std::isspace(c); })) {
      continue;
    }
    ParseResult parsed = parse_command(line);
    if (!parsed.command) {
      emit(parsed.error);
      continue;
    }
    const Command& command = *parsed.command;
    auto handler = handlers.find(command.cmd);
    if (handler == handlers.end()) {
      emit(make_error(command.id, ErrorCode::Internal,
                      "Comando no soportado por este motor: " + command.cmd, false));
      continue;
    }
    try {
      if (!handler->second(command, emit)) {
        return 0;
      }
    } catch (const std::exception& e) {
      emit(make_error(command.id, ErrorCode::Internal, e.what(), true));
    }
  }
  return 0;  // EOF: the app closed our stdin.
}

std::map<std::string, Handler> base_handlers(std::string engine, std::vector<DeviceType> backends,
                                             std::function<std::vector<DeviceInfo>()> probe) {
  std::map<std::string, Handler> handlers;
  handlers["hello"] = [engine, backends, probe](const Command& c, const Emit& emit) {
    json ready = make_event(c.id, "ready");
    ready["version"] = kVersion;
    ready["engine"] = engine;
    json list = json::array();
    for (DeviceType b : backends) {
      list.push_back(to_string(b));
    }
    ready["backends"] = list;
    json devices = json::array();
    for (const DeviceInfo& d : probe()) {
      devices.push_back(to_json(d));
    }
    ready["devices"] = devices;
    emit(ready);
    return true;
  };
  handlers["probe"] = [probe](const Command& c, const Emit& emit) {
    json event = make_event(c.id, "devices");
    json devices = json::array();
    for (const DeviceInfo& d : probe()) {
      devices.push_back(to_json(d));
    }
    event["devices"] = devices;
    emit(event);
    return true;
  };
  handlers["ping"] = [](const Command& c, const Emit& emit) {
    emit(make_event(c.id, "pong"));
    return true;
  };
  handlers["shutdown"] = [](const Command&, const Emit&) { return false; };
  return handlers;
}

std::string cpu_name() {
  std::string name;
#if defined(_MSC_VER) || defined(__x86_64__) || defined(__i386__)
  unsigned int regs[12] = {};
#if defined(_MSC_VER)
  int info[4];
  __cpuid(info, 0x80000000);
  if (static_cast<unsigned int>(info[0]) >= 0x80000004) {
    for (int i = 0; i < 3; ++i) {
      __cpuid(info, 0x80000002 + i);
      for (int r = 0; r < 4; ++r) regs[i * 4 + r] = static_cast<unsigned int>(info[r]);
    }
  }
#else
  if (__get_cpuid_max(0x80000000, nullptr) >= 0x80000004) {
    for (unsigned int i = 0; i < 3; ++i) {
      __get_cpuid(0x80000002 + i, &regs[i * 4], &regs[i * 4 + 1], &regs[i * 4 + 2], &regs[i * 4 + 3]);
    }
  }
#endif
  name.assign(reinterpret_cast<const char*>(regs), sizeof(regs));
  name = name.c_str();  // stop at the first NUL
  auto first = name.find_first_not_of(' ');
  auto last = name.find_last_not_of(' ');
  name = first == std::string::npos ? std::string() : name.substr(first, last - first + 1);
#endif
  return name.empty() ? "CPU" : name;
}

}  // namespace voxnote
