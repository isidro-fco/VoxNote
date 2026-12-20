package dev.voxnote.model.service;

import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Segment;

/**
 * What the background work tells the rest of the app. Called on worker threads: the state layer
 * moves it to the FX thread.
 */
public interface LessonEvents {

  /** A lesson was created or changed status. */
  default void onLessonChanged(Lesson lesson) {}

  /** A new transcribed segment, already stored. */
  default void onSegment(Segment segment) {}

  /** Progress of the current stage of a lesson, in [0, 1]. */
  default void onProgress(long lessonId, double ratio) {}

  /** A lesson's work failed; {@code message} is ready to show. */
  default void onFailed(long lessonId, String message) {}

  LessonEvents NONE = new LessonEvents() {};
}
