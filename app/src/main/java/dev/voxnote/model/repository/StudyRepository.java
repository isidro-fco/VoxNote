package dev.voxnote.model.repository;

import dev.voxnote.model.domain.QuizItem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The AI study material of a lesson: tables summary and quiz_item. */
public interface StudyRepository {

  /**
   * A stored summary.
   *
   * @param json valid against contracts/llm/summary.schema.json
   * @param promptVersion e.g. "summary.v1+quiz.v1"
   */
  record StoredSummary(
      long lessonId, String json, String modelId, String promptVersion, Instant createdAt) {}

  /** Replaces the lesson's summary and review cards in one transaction. */
  void save(
      long lessonId, String summaryJson, String modelId, String promptVersion, List<QuizItem> quiz);

  Optional<StoredSummary> findSummary(long lessonId);

  List<QuizItem> findQuiz(long lessonId);

  /** Counts one answer of the review: known ("La sabía") or again ("Repasar otra vez"). */
  void recordAnswer(long quizItemId, boolean known);

  /** Deletes the summary and the review cards, e.g. before regenerating them. */
  void delete(long lessonId);
}
