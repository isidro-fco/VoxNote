#include <sstream>
#include <string>
#include <vector>

#include <catch2/catch_test_macros.hpp>

#include "voxnote/protocol.hpp"

using voxnote::json;

namespace {

std::vector<json> run(const std::string& input) {
  std::istringstream in(input);
  std::ostringstream out;
  auto handlers = voxnote::base_handlers("asr", {voxnote::DeviceType::Cpu}, [] {
    return std::vector<voxnote::DeviceInfo>{{voxnote::DeviceType::Cpu, "Test CPU", 16384, std::nullopt}};
  });
  REQUIRE(voxnote::run_loop(in, out, handlers) == 0);
  std::vector<json> events;
  std::istringstream lines(out.str());
  for (std::string line; std::getline(lines, line);) {
    events.push_back(json::parse(line));
  }
  return events;
}

}  // namespace

TEST_CASE("hello answers ready with engine, version and devices") {
  auto events = run(R"({"v":1,"id":"h1","cmd":"hello"})" "\n");
  REQUIRE(events.size() == 1);
  const json& ready = events[0];
  CHECK(ready["v"] == 1);
  CHECK(ready["id"] == "h1");
  CHECK(ready["event"] == "ready");
  CHECK(ready["engine"] == "asr");
  CHECK(ready["backends"] == json::array({"CPU"}));
  CHECK(ready["devices"][0]["name"] == "Test CPU");
  CHECK(ready["devices"][0]["memory_mb"] == 16384);
  CHECK_FALSE(ready["version"].get<std::string>().empty());
}

TEST_CASE("ping, probe and shutdown") {
  auto events = run(
      R"({"v":1,"id":"p","cmd":"ping"})" "\n"
      R"({"v":1,"id":"d","cmd":"probe"})" "\r\n"
      "\n"
      R"({"v":1,"id":"z","cmd":"shutdown"})" "\n"
      R"({"v":1,"id":"after","cmd":"ping"})" "\n");
  REQUIRE(events.size() == 2);
  CHECK(events[0] == json{{"v", 1}, {"id", "p"}, {"event", "pong"}});
  CHECK(events[1]["event"] == "devices");
  CHECK(events[1]["devices"].size() == 1);
}

TEST_CASE("malformed lines get an error and the loop keeps going") {
  auto events = run(
      "not json\n"
      R"({"v":1,"cmd":"hello"})" "\n"
      R"({"v":2,"id":"x","cmd":"hello"})" "\n"
      R"({"v":1,"id":"y"})" "\n"
      R"({"v":1,"id":"t","cmd":"transcribe","wav_path":"a.wav","language":null})" "\n"
      R"({"v":1,"id":"ok","cmd":"ping"})" "\n");
  REQUIRE(events.size() == 6);
  CHECK(events[0]["id"] == "-");
  CHECK(events[0]["code"] == "INTERNAL");
  CHECK(events[1]["code"] == "INTERNAL");
  CHECK(events[2]["id"] == "x");
  CHECK(events[2]["code"] == "PROTOCOL_VERSION");
  CHECK(events[2]["retryable"] == false);
  CHECK(events[3]["code"] == "INTERNAL");
  CHECK(events[4]["id"] == "t");
  CHECK(events[4]["event"] == "error");
  CHECK(events[5]["event"] == "pong");
}

TEST_CASE("events are single lines even with newlines and accents in text") {
  std::ostringstream out;
  json e = voxnote::make_event("s", "segment");
  e["text"] = "línea uno\nlínea dos";
  voxnote::write_event(out, e);
  std::string s = out.str();
  CHECK(s.find('\n') == s.size() - 1);
  CHECK(json::parse(s)["text"] == "línea uno\nlínea dos");
}

TEST_CASE("cpu_name never returns an empty string") {
  CHECK_FALSE(voxnote::cpu_name().empty());
}
