package dev.voxnote.model.service;

import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.repository.StudyRepository;
import dev.voxnote.model.state.StudyState;
import java.util.List;

/**
 * "Repasar clase" (ROADMAP §10.5): goes through the review cards one by one, "La sabía" or "Repasar
 * otra vez", and keeps the count of each answer in quiz_item.
 */
public final class ReviewService {

  private final StudyRepository study;
  private final StudyState state;

  public ReviewService(StudyRepository study, StudyState state) {
    this.study = study;
    this.state = state;
  }

  /** Starts a round with every card of the open lesson. */
  public void start(long lessonId) {
    List<QuizItem> cards = study.findQuiz(lessonId);
    if (cards.isEmpty()) {
      throw new IllegalStateException("Esta clase todavía no tiene preguntas de repaso.");
    }
    state.startReview(cards);
  }

  /** Starts a round with only the cards answered "Repasar otra vez". */
  public void retryMissed(List<QuizItem> missed) {
    if (!missed.isEmpty()) {
      state.startReview(missed);
    }
  }

  public void reveal() {
    state.reveal();
  }

  /** Records the answer to {@code card} and shows the next one. */
  public void answer(QuizItem card, boolean knewIt) {
    study.recordAnswer(card.id(), knewIt);
    state.answer(knewIt);
  }

  public void stop() {
    state.stopReview();
  }
}
