package dev.voxnote.model.domain;

import java.time.Instant;
import java.util.Objects;

/** A school subject that groups lessons. */
public record Subject(long id, String name, String color, Instant createdAt) {

  /** Colours a subject can take (ROADMAP §10.2). */
  public static final java.util.List<String> PALETTE =
      java.util.List.of(
          "#F59E0B", "#B5C4A1", "#A78BFA", "#F472B6", "#60A5FA", "#F87171", "#34D399", "#FBBF24");

  public Subject {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(color, "color");
    Objects.requireNonNull(createdAt, "createdAt");
    if (name.isBlank()) {
      throw new IllegalArgumentException("name must not be blank");
    }
  }
}
