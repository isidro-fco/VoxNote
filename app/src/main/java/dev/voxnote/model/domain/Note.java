package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/** A student's note anchored to a minute of a lesson. */
public record Note(
    long id, long lessonId, long atMs, String text, Instant createdAt, Instant updatedAt) {

  public Note {
    Objects.requireNonNull(text, "text");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(updatedAt, "updatedAt");
  }
}
