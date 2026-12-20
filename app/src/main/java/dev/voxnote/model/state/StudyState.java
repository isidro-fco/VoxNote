package dev.voxnote.model.state;

import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.service.StudyEvents;
import java.util.List;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Summary and review of the open lesson (ROADMAP §9.3, §10.5): what the Resumen and Repaso tabs
 * show. Events about other lessons are ignored.
 */
public final class StudyState implements StudyEvents {

  /** Where the study material of the lesson stands. */
  public enum Status {
    /** The study AI model is not installed. */
    UNAVAILABLE,
    /** Nothing generated yet. */
    NONE,
    QUEUED,
    GENERATING,
    READY,
    FAILED
  }

  private final FxDispatcher fx;
  private final LongProperty lessonId = new SimpleLongProperty(0);
  private final ObjectProperty<Status> status = new SimpleObjectProperty<>(Status.NONE);
  private final DoubleProperty progress = new SimpleDoubleProperty(0);
  private final StringProperty step = new SimpleStringProperty("");
  private final StringProperty message = new SimpleStringProperty("");
  private final ObjectProperty<Summary> summary = new SimpleObjectProperty<>();
  private final ObservableList<QuizItem> quiz = FXCollections.observableArrayList();

  // Review session ("Repasar clase")
  private final BooleanProperty reviewing = new SimpleBooleanProperty(false);
  private final ObservableList<QuizItem> deck = FXCollections.observableArrayList();
  private final IntegerProperty index = new SimpleIntegerProperty(0);
  private final BooleanProperty revealed = new SimpleBooleanProperty(false);
  private final IntegerProperty known = new SimpleIntegerProperty(0);
  private final ObservableList<QuizItem> again = FXCollections.observableArrayList();
  private final BooleanProperty finished = new SimpleBooleanProperty(false);

  public StudyState(FxDispatcher fx) {
    this.fx = fx;
  }

  // --- written by services ---

  /** Shows a lesson's material when it opens. */
  public void open(long id, Status s, Summary sum, List<QuizItem> items) {
    List<QuizItem> copy = List.copyOf(items);
    fx.execute(() -> {
      lessonId.set(id);
      status.set(s);
      progress.set(0);
      step.set("");
      message.set("");
      summary.set(sum);
      quiz.setAll(copy);
      resetReview();
    });
  }

  public void close() {
    fx.execute(() -> {
      lessonId.set(0);
      summary.set(null);
      quiz.clear();
      resetReview();
    });
  }

  /** The study model was installed or removed. */
  public void setAvailable(boolean available) {
    fx.execute(() -> {
      if (!available && status.get() == Status.NONE) {
        status.set(Status.UNAVAILABLE);
      } else if (available && status.get() == Status.UNAVAILABLE) {
        status.set(Status.NONE);
      }
    });
  }

  @Override
  public void onStudyQueued(long id) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        status.set(Status.QUEUED);
        progress.set(0);
        message.set("");
      }
    });
  }

  @Override
  public void onStudyProgress(long id, double ratio, String text) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        status.set(Status.GENERATING);
        progress.set(ratio);
        step.set(text);
      }
    });
  }

  @Override
  public void onStudyReady(long id, Summary sum, List<QuizItem> items) {
    List<QuizItem> copy = List.copyOf(items);
    fx.execute(() -> {
      if (id == lessonId.get()) {
        summary.set(sum);
        quiz.setAll(copy);
        status.set(Status.READY);
        progress.set(1);
        resetReview();
      }
    });
  }

  @Override
  public void onStudyFailed(long id, String text) {
    fx.execute(() -> {
      if (id == lessonId.get()) {
        status.set(summary.get() != null ? Status.READY : Status.FAILED);
        message.set(text == null ? "" : text);
      }
    });
  }

  /** Starts a review round over {@code cards}. */
  public void startReview(List<QuizItem> cards) {
    List<QuizItem> copy = List.copyOf(cards);
    fx.execute(() -> {
      deck.setAll(copy);
      index.set(0);
      revealed.set(false);
      known.set(0);
      again.clear();
      finished.set(copy.isEmpty());
      reviewing.set(true);
    });
  }

  public void reveal() {
    fx.execute(() -> revealed.set(true));
  }

  /** Records the answer to the current card and moves on. */
  public void answer(boolean knewIt) {
    fx.execute(() -> {
      if (!reviewing.get() || finished.get() || index.get() >= deck.size()) {
        return;
      }
      if (knewIt) {
        known.set(known.get() + 1);
      } else {
        again.add(deck.get(index.get()));
      }
      revealed.set(false);
      if (index.get() + 1 >= deck.size()) {
        finished.set(true);
      } else {
        index.set(index.get() + 1);
      }
    });
  }

  public void stopReview() {
    fx.execute(this::resetReview);
  }

  private void resetReview() {
    reviewing.set(false);
    deck.clear();
    index.set(0);
    revealed.set(false);
    known.set(0);
    again.clear();
    finished.set(false);
  }

  // --- read by the view ---

  public LongProperty lessonIdProperty() {
    return lessonId;
  }

  public ObjectProperty<Status> statusProperty() {
    return status;
  }

  public DoubleProperty progressProperty() {
    return progress;
  }

  public StringProperty stepProperty() {
    return step;
  }

  public StringProperty messageProperty() {
    return message;
  }

  public ObjectProperty<Summary> summaryProperty() {
    return summary;
  }

  public ObservableList<QuizItem> quiz() {
    return quiz;
  }

  public BooleanProperty reviewingProperty() {
    return reviewing;
  }

  public ObservableList<QuizItem> deck() {
    return deck;
  }

  public IntegerProperty indexProperty() {
    return index;
  }

  public BooleanProperty revealedProperty() {
    return revealed;
  }

  public IntegerProperty knownProperty() {
    return known;
  }

  public ObservableList<QuizItem> again() {
    return again;
  }

  public BooleanProperty finishedProperty() {
    return finished;
  }

  /** The card being reviewed, or null. */
  public QuizItem currentCard() {
    int i = index.get();
    return reviewing.get() && i < deck.size() ? deck.get(i) : null;
  }
}
