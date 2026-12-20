package dev.voxnote.model.service;

import java.util.Map;

/** What the translation tells the UI state (ADR-020). Called on worker threads. */
public interface TranslationEvents {

  /** A translation job was queued for the lesson. */
  default void onTranslationQueued(long lessonId) {}

  /** Progress in [0, 1], with the current step. */
  default void onTranslationProgress(long lessonId, double ratio, String step) {}

  /** Some paragraphs were translated and stored, by segment id. */
  default void onTranslated(long lessonId, Map<Long, String> textsBySegment) {}

  /**
   * The translation ended. {@code missing} paragraphs could not be translated; {@code message} is
   * ready to show, or empty.
   */
  default void onTranslationDone(long lessonId, int missing, String message) {}

  /** The translation failed or was canceled; {@code message} is ready to show. */
  default void onTranslationFailed(long lessonId, String message) {}

  TranslationEvents NONE = new TranslationEvents() {};
}
