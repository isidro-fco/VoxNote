package dev.voxnote.model.state;

import dev.voxnote.model.domain.LessonStatus;

/**
 * What a lesson card on Home shows.
 *
 * @param downloading true while a lesson imported from a link waits for its file (ADR-020)
 */
public record LessonCard(
    long id,
    String title,
    String subjectName,
    String subjectColor,
    LessonStatus status,
    long durationMs,
    long lastPositionMs,
    boolean downloading) {

  public LessonCard(
      long id,
      String title,
      String subjectName,
      String subjectColor,
      LessonStatus status,
      long durationMs,
      long lastPositionMs) {
    this(id, title, subjectName, subjectColor, status, durationMs, lastPositionMs, false);
  }

  /** Whether {@code lesson} is downloading its file right now. */
  public static boolean isDownloading(dev.voxnote.model.domain.Lesson lesson) {
    return lesson.fromLink()
        && lesson.status() == LessonStatus.PREPARING
        && (lesson.sourcePath() == null || lesson.sourcePath().isBlank());
  }
}
