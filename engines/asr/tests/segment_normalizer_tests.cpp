#include <catch2/catch_test_macros.hpp>

#include "segment_normalizer.hpp"

using voxnote::SegmentNormalizer;
using voxnote::TimedText;

TEST_CASE("short segments merge with the next one") {
  SegmentNormalizer n;
  CHECK(n.push({0, 800, " Bueno, "}).empty());
  CHECK(n.push({800, 5000, " hoy vemos normalización."}).empty());
  auto out = n.push({5000, 9000, "La primera forma normal."});
  REQUIRE(out.size() == 1);
  CHECK(out[0].start_ms == 0);
  CHECK(out[0].end_ms == 5000);
  CHECK(out[0].text == "Bueno, hoy vemos normalización.");
  auto rest = n.flush();
  REQUIRE(rest.size() == 1);
  CHECK(rest[0].text == "La primera forma normal.");
}

TEST_CASE("empty and blank segments are dropped") {
  SegmentNormalizer n;
  CHECK(n.push({0, 2000, "   "}).empty());
  CHECK(n.flush().empty());
}

TEST_CASE("long segments split at sentence ends, keeping the time range") {
  TimedText long_one{10000, 70000,
                     "Primera oración bastante larga sobre bases de datos. Segunda oración "
                     "que explica la segunda forma normal. Tercera oración final."};
  auto parts = SegmentNormalizer::split(long_one, 30000);
  REQUIRE(parts.size() >= 2);
  CHECK(parts.front().start_ms == 10000);
  CHECK(parts.back().end_ms == 70000);
  for (std::size_t i = 1; i < parts.size(); ++i) {
    CHECK(parts[i].start_ms == parts[i - 1].end_ms);
  }
  for (const auto& p : parts) {
    CHECK(p.end_ms - p.start_ms <= 30000 + 1);
    CHECK(p.text.back() == '.');
  }
}

TEST_CASE("one endless sentence is split by words") {
  TimedText run_on{0, 90000, "uno dos tres cuatro cinco seis siete ocho nueve diez once doce"};
  auto parts = SegmentNormalizer::split(run_on, 30000);
  CHECK(parts.size() >= 3);
  CHECK(parts.back().end_ms == 90000);
}

TEST_CASE("segments within limits are untouched") {
  TimedText ok{0, 20000, "Texto. Con dos oraciones."};
  auto parts = SegmentNormalizer::split(ok, 30000);
  REQUIRE(parts.size() == 1);
  CHECK(parts[0].text == ok.text);
}
