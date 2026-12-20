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

  /** Sends every event to each listener, in order. */
  static LessonEvents all(LessonEvents... listeners) {
    java.util.List<LessonEvents> list = java.util.List.of(listeners);
    return new LessonEvents() {
      @Override
      public void onLessonChanged(Lesson lesson) {
        list.forEach(l -> l.onLessonChanged(lesson));
      }

      @Override
      public void onSegment(Segment segment) {
        list.forEach(l -> l.onSegment(segment));
      }

      @Override
      public void onProgress(long lessonId, double ratio) {
        list.forEach(l -> l.onProgress(lessonId, ratio));
      }

      @Override
      public void onFailed(long lessonId, String message) {
        list.forEach(l -> l.onFailed(lessonId, message));
      }
    };
  }
}
