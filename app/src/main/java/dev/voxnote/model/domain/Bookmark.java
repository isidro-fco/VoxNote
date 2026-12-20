package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A marked moment of a lesson, usually anchored to a paragraph.
 *
 * @param segmentId the marked paragraph, or null when only the minute is known
 */
public record Bookmark(
    long id, long lessonId, Long segmentId, long atMs, BookmarkTag tag, Instant createdAt) {

  public Bookmark {
    Objects.requireNonNull(tag, "tag");
    Objects.requireNonNull(createdAt, "createdAt");
  }
}
