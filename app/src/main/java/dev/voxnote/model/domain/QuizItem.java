package dev.voxnote.model.domain;

import java.util.Objects;

/** A review card (table quiz_item): a question whose answer links to the audio. */
public record QuizItem(
    long id,
    long lessonId,
    String question,
    String answer,
    long atMs,
    int timesKnown,
    int timesAgain) {
  public QuizItem {
    Objects.requireNonNull(question, "question");
    Objects.requireNonNull(answer, "answer");
  }

  /** A new card before it is stored. */
  public static QuizItem of(long lessonId, String question, String answer, long atMs) {
    return new QuizItem(0, lessonId, question, answer, atMs, 0, 0);
  }
}
