// Normalises whisper segments for reading (ROADMAP §8.1): segments shorter than 1.5 s are merged
// with the next one, and segments longer than 30 s are split at sentence boundaries.
#pragma once

#include <cstdint>
#include <optional>
#include <string>
#include <vector>

namespace voxnote {

struct TimedText {
  std::int64_t start_ms;
  std::int64_t end_ms;
  std::string text;
};

class SegmentNormalizer {
 public:
  explicit SegmentNormalizer(std::int64_t min_ms = 1500, std::int64_t max_ms = 30000)
      : min_ms_(min_ms), max_ms_(max_ms) {}

  /// Adds a raw segment; returns the segments that are now final.
  std::vector<TimedText> push(TimedText segment);

  /// Returns whatever is still pending. Call once at the end.
  std::vector<TimedText> flush();

  /// Splits one segment longer than max_ms at sentence ends, timing each part by its length.
  static std::vector<TimedText> split(const TimedText& segment, std::int64_t max_ms);

 private:
  std::int64_t min_ms_;
  std::int64_t max_ms_;
  std::optional<TimedText> pending_;
};

/// Trims ASCII whitespace at both ends.
std::string trim(const std::string& s);

}  // namespace voxnote
