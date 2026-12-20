package dev.voxnote.model.study;

import dev.voxnote.model.domain.Segment;
import java.util.List;

/**
 * Moves every time the LLM gives to the start of a real segment (ROADMAP §9.3, step 6), so no link
 * points to an invented minute.
 */
public final class Timeline {

  private final long[] starts;
  private final long[] ends;

  public Timeline(List<Segment> segments) {
    List<Segment> sorted =
        segments.stream().sorted(java.util.Comparator.comparingLong(Segment::startMs)).toList();
    starts = sorted.stream().mapToLong(Segment::startMs).toArray();
    ends = sorted.stream().mapToLong(Segment::endMs).toArray();
  }

  /** The start of the segment that contains {@code atMs}, or of the nearest one. */
  public long snap(long atMs) {
    if (starts.length == 0) {
      return Math.max(0, atMs);
    }
    int lo = 0;
    int hi = starts.length - 1;
    // last segment starting at or before atMs
    int idx = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (starts[mid] <= atMs) {
        idx = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    if (idx >= 0 && atMs <= ends[idx]) {
      return starts[idx];
    }
    if (idx < 0) {
      return starts[0];
    }
    if (idx == starts.length - 1) {
      return starts[idx];
    }
    long before = atMs - ends[idx];
    long after = starts[idx + 1] - atMs;
    return after < before ? starts[idx + 1] : starts[idx];
  }
}
