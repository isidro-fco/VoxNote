package dev.voxnote.model.domain;

import java.util.Objects;

/**
 * One match of the global search (ROADMAP §9.7). {@code snippet} marks the matching words between
 * {@link #MARK_START} and {@link #MARK_END}.
 */
public record SearchHit(
    Kind kind,
    long id,
    long lessonId,
    String lessonTitle,
    long subjectId,
    String subjectName,
    String subjectColor,
    long atMs,
    String snippet) {

  public static final char MARK_START = '\u0002';
  public static final char MARK_END = '\u0003';

  /** Where the match is. */
  public enum Kind {
    SEGMENT,
    NOTE,
    /** A paragraph found by its Spanish translation; {@code id} is the segment id. */
    TRANSLATION
  }

  public SearchHit {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(snippet, "snippet");
  }
}
