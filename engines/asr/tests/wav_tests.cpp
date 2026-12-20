#include <cstdint>
#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_floating_point.hpp>

#include "voxnote/wav.hpp"

namespace {

void put32(std::ofstream& f, std::uint32_t v) { f.write(reinterpret_cast<const char*>(&v), 4); }
void put16(std::ofstream& f, std::uint16_t v) { f.write(reinterpret_cast<const char*>(&v), 2); }

std::string write_wav(const std::string& name, std::uint32_t rate, std::uint16_t channels,
                      const std::vector<std::int16_t>& samples, bool extra_chunk = false) {
  auto path = (std::filesystem::temp_directory_path() / name).string();
  std::ofstream f(path, std::ios::binary);
  std::uint32_t data = static_cast<std::uint32_t>(samples.size() * 2);
  f.write("RIFF", 4);
  put32(f, 36 + data + (extra_chunk ? 12 : 0));
  f.write("WAVE", 4);
  f.write("fmt ", 4);
  put32(f, 16);
  put16(f, 1);
  put16(f, channels);
  put32(f, rate);
  put32(f, rate * channels * 2);
  put16(f, static_cast<std::uint16_t>(channels * 2));
  put16(f, 16);
  if (extra_chunk) {
    f.write("LIST", 4);
    put32(f, 4);
    f.write("INFO", 4);
  }
  f.write("data", 4);
  put32(f, data);
  f.write(reinterpret_cast<const char*>(samples.data()), data);
  return path;
}

}  // namespace

TEST_CASE("reads 16 kHz mono PCM, skipping unknown chunks") {
  auto path = write_wav("vx_ok.wav", 16000, 1, {0, 16384, -32768}, true);
  auto samples = voxnote::read_wav_16k_mono(path);
  REQUIRE(samples.size() == 3);
  CHECK_THAT(samples[1], Catch::Matchers::WithinAbs(0.5, 1e-6));
  CHECK_THAT(samples[2], Catch::Matchers::WithinAbs(-1.0, 1e-6));
}

TEST_CASE("rejects other rates, stereo and non-WAV files") {
  CHECK_THROWS_AS(voxnote::read_wav_16k_mono(write_wav("vx_44k.wav", 44100, 1, {0})),
                  voxnote::BadAudioError);
  CHECK_THROWS_AS(voxnote::read_wav_16k_mono(write_wav("vx_st.wav", 16000, 2, {0, 0})),
                  voxnote::BadAudioError);
  CHECK_THROWS_AS(voxnote::read_wav_16k_mono("/no/such/file.wav"), voxnote::BadAudioError);
}
