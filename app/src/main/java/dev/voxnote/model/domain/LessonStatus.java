package dev.voxnote.model.domain;

/** Life cycle of a lesson (lesson.status). */
public enum LessonStatus {
  QUEUED,
  PREPARING,
  TRANSCRIBING,
  SUMMARIZING,
  READY,
  FAILED,
  CANCELED;

  /** True while a job is working on the lesson. */
  public boolean isBusy() {
    return this == QUEUED || this == PREPARING || this == TRANSCRIBING || this == SUMMARIZING;
  }
}
