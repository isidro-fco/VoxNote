// Reads the 16 kHz mono WAV files that FfmpegService prepares for the engines.
#pragma once

#include <stdexcept>
#include <string>
#include <vector>

namespace voxnote {

/// Thrown when a file is not a readable 16 kHz mono WAV (maps to the BAD_AUDIO error).
class BadAudioError : public std::runtime_error {
 public:
  using std::runtime_error::runtime_error;
};

inline constexpr int kSampleRate = 16000;

/// Returns the samples as floats in [-1, 1]. Accepts PCM 16-bit and IEEE float 32-bit.
std::vector<float> read_wav_16k_mono(const std::string& path);

}  // namespace voxnote
