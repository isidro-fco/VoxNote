package dev.voxnote.model.service;

import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Summary;
import java.util.List;

/** What the study AI tells the UI state. Called on worker threads. */
public interface StudyEvents {

  /** A summary job was queued for the lesson. */
  default void onStudyQueued(long lessonId) {}

  /** Progress of the summary and review generation, in [0, 1], with the current step. */
  default void onStudyProgress(long lessonId, double ratio, String step) {}

  /**
   * What the model is doing right now ("Escribiendo · 120 palabras · 38 por minuto") and the last
   * words it wrote, so the user sees it is working.
   */
  default void onStudyActivity(long lessonId, String activity, String preview) {}

  /** The summary and review cards are stored. */
  default void onStudyReady(long lessonId, Summary summary, List<QuizItem> quiz) {}

  /** Generation failed or was canceled; {@code message} is ready to show. */
  default void onStudyFailed(long lessonId, String message) {}

  StudyEvents NONE = new StudyEvents() {};
}
