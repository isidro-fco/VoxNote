package dev.voxnote.model.domain;

import java.util.Objects;

/** A transcribed paragraph with its time range. */
public record Segment(
    long id, long lessonId, int idx, long startMs, long endMs, String text, boolean edited) {

  public Segment {
    Objects.requireNonNull(text, "text");
    if (endMs < startMs) {
      throw new IllegalArgumentException("endMs < startMs");
    }
  }

  /** A segment not stored yet (id 0). */
  public static Segment of(long lessonId, int idx, long startMs, long endMs, String text) {
    return new Segment(0, lessonId, idx, startMs, endMs, text, false);
  }
}
