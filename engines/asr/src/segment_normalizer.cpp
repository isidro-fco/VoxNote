#include "segment_normalizer.hpp"

#include <algorithm>

namespace voxnote {

std::string trim(const std::string& s) {
  const char* ws = " \t\r\n";
  auto first = s.find_first_not_of(ws);
  if (first == std::string::npos) return {};
  auto last = s.find_last_not_of(ws);
  return s.substr(first, last - first + 1);
}

std::vector<TimedText> SegmentNormalizer::push(TimedText segment) {
  segment.text = trim(segment.text);
  if (segment.text.empty()) {
    return {};
  }
  if (!pending_) {
    pending_ = std::move(segment);
    return {};
  }
  if (pending_->end_ms - pending_->start_ms < min_ms_) {
    pending_->text += ' ' + segment.text;
    pending_->end_ms = std::max(pending_->end_ms, segment.end_ms);
    return {};
  }
  std::vector<TimedText> out = split(*pending_, max_ms_);
  pending_ = std::move(segment);
  return out;
}

std::vector<TimedText> SegmentNormalizer::flush() {
  if (!pending_) return {};
  std::vector<TimedText> out = split(*pending_, max_ms_);
  pending_.reset();
  return out;
}

namespace {

std::vector<std::string> sentences(const std::string& text) {
  std::vector<std::string> out;
  std::string current;
  for (std::size_t i = 0; i < text.size(); ++i) {
    current += text[i];
    bool end = text[i] == '.' || text[i] == '?' || text[i] == '!';
    // "…" is three bytes in UTF-8: E2 80 A6.
    if (i >= 2 && static_cast<unsigned char>(text[i]) == 0xA6 &&
        static_cast<unsigned char>(text[i - 1]) == 0x80 &&
        static_cast<unsigned char>(text[i - 2]) == 0xE2) {
      end = true;
    }
    if (end && (i + 1 == text.size() || text[i + 1] == ' ')) {
      out.push_back(trim(current));
      current.clear();
    }
  }
  if (!trim(current).empty()) out.push_back(trim(current));
  return out;
}

std::vector<std::string> words(const std::string& text) {
  std::vector<std::string> out;
  std::string current;
  for (char c : text) {
    if (c == ' ') {
      if (!current.empty()) out.push_back(current);
      current.clear();
    } else {
      current += c;
    }
  }
  if (!current.empty()) out.push_back(current);
  return out;
}

}  // namespace

std::vector<TimedText> SegmentNormalizer::split(const TimedText& segment, std::int64_t max_ms) {
  const std::int64_t duration = segment.end_ms - segment.start_ms;
  if (duration <= max_ms || segment.text.empty()) {
    return {segment};
  }
  // Pieces to distribute: sentences, or words if there is a single long sentence.
  std::vector<std::string> pieces = sentences(segment.text);
  std::string joiner = " ";
  if (pieces.size() < 2) {
    pieces = words(segment.text);
  }
  if (pieces.size() < 2) {
    return {segment};
  }
  const double ms_per_char = static_cast<double>(duration) / static_cast<double>(segment.text.size());
  const auto max_chars = static_cast<std::size_t>(std::max(1.0, max_ms / ms_per_char));

  std::vector<std::string> groups;
  std::string current;
  for (const std::string& piece : pieces) {
    if (!current.empty() && current.size() + 1 + piece.size() > max_chars) {
      groups.push_back(current);
      current.clear();
    }
    current += current.empty() ? piece : joiner + piece;
  }
  if (!current.empty()) groups.push_back(current);

  std::vector<TimedText> out;
  std::size_t total = 0;
  for (const auto& g : groups) total += g.size();
  std::int64_t start = segment.start_ms;
  std::size_t consumed = 0;
  for (std::size_t i = 0; i < groups.size(); ++i) {
    consumed += groups[i].size();
    std::int64_t end = i + 1 == groups.size()
                           ? segment.end_ms
                           : segment.start_ms + static_cast<std::int64_t>(
                                                    duration * static_cast<double>(consumed) /
                                                    static_cast<double>(total));
    out.push_back({start, end, groups[i]});
    start = end;
  }
  return out;
}

}  // namespace voxnote
