package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/** A unit of background work on a lesson. */
public record Job(
    long id,
    Long lessonId,
    JobKind kind,
    JobStatus status,
    double progress,
    String error,
    Instant createdAt,
    Instant updatedAt) {

  public Job {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(updatedAt, "updatedAt");
  }
}
