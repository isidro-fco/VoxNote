package dev.voxnote.model.state;

import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.service.LessonEvents;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableMap;

/**
 * Observable state of the Home screen. Background events arrive through {@link LessonEvents} on
 * worker threads and are applied on the FX thread through the {@link FxDispatcher}.
 */
public final class HomeState implements LessonEvents {

  private final FxDispatcher fx;
  private final Supplier<List<LessonCard>> recentLoader;
  private final Supplier<List<Subject>> subjectsLoader;
  private final LongFunction<List<Segment>> segmentsLoader;
  private final Supplier<Map<Long, Integer>> countsLoader;
  private Supplier<List<ExamReminder>> examLoader = List::of;
  private final ObservableList<ExamReminder> exams = FXCollections.observableArrayList();

  private final ObservableList<LessonCard> recent = FXCollections.observableArrayList();
  private final ObservableList<Subject> subjects = FXCollections.observableArrayList();
  private final ObservableMap<Long, Integer> lessonCounts = FXCollections.observableHashMap();

  /** The lesson shown in the transcript panel: the one being worked on, or the one picked. */
  private final LongProperty shownLessonId = new SimpleLongProperty(0);

  private final StringProperty shownTitle = new SimpleStringProperty("");
  private final ObjectProperty<LessonStatus> shownStatus = new SimpleObjectProperty<>();
  private final javafx.beans.property.BooleanProperty shownDownloading =
      new javafx.beans.property.SimpleBooleanProperty(false);
  private final DoubleProperty shownProgress = new SimpleDoubleProperty(0);
  private final ObservableList<Segment> shownSegments = FXCollections.observableArrayList();
  private final StringProperty message = new SimpleStringProperty("");

  public HomeState(
      FxDispatcher fx,
      Supplier<List<LessonCard>> recentLoader,
      Supplier<List<Subject>> subjectsLoader,
      LongFunction<List<Segment>> segmentsLoader,
      Supplier<Map<Long, Integer>> countsLoader) {
    this.fx = fx;
    this.countsLoader = countsLoader;
    this.recentLoader = recentLoader;
    this.subjectsLoader = subjectsLoader;
    this.segmentsLoader = segmentsLoader;
  }

  /** Where the exam notice reads from (lessons with "Viene en el examen" marks). */
  public void setExamLoader(Supplier<List<ExamReminder>> loader) {
    this.examLoader = loader;
  }

  /** Reloads lessons and subjects (call on startup and after changes made from the UI). */
  public void reload() {
    List<LessonCard> cards = recentLoader.get();
    List<Subject> subs = subjectsLoader.get();
    Map<Long, Integer> counts = countsLoader.get();
    List<ExamReminder> examList = examLoader.get();
    fx.execute(() -> {
      recent.setAll(cards);
      exams.setAll(examList);
      lessonCounts.keySet().retainAll(counts.keySet());
      lessonCounts.putAll(counts);
      subjects.setAll(subs);
      cards.stream()
          .filter(c -> c.id() == shownLessonId.get())
          .findFirst()
          .ifPresent(c -> {
            shownStatus.set(c.status());
            shownDownloading.set(c.downloading());
          });
    });
  }

  /** Shows a lesson's stored transcript in the panel. */
  public void show(long lessonId) {
    List<Segment> stored = segmentsLoader.apply(lessonId);
    List<LessonCard> cards = recentLoader.get();
    fx.execute(() -> {
      shownLessonId.set(lessonId);
      cards.stream()
          .filter(c -> c.id() == lessonId)
          .findFirst()
          .ifPresent(c -> {
            shownTitle.set(c.title());
            shownStatus.set(c.status());
            shownDownloading.set(c.downloading());
          });
      shownProgress.set(shownStatus.get() == LessonStatus.READY ? 1 : 0);
      shownSegments.setAll(stored);
    });
  }

  // ---- LessonEvents (worker threads) ----

  @Override
  public void onLessonChanged(Lesson lesson) {
    List<LessonCard> cards = recentLoader.get();
    Map<Long, Integer> counts = countsLoader.get();
    fx.execute(() -> {
      recent.setAll(cards);
      lessonCounts.putAll(counts);
      boolean startsWork =
          lesson.status() == LessonStatus.PREPARING || lesson.status() == LessonStatus.TRANSCRIBING;
      if (startsWork && shownLessonId.get() != lesson.id()) {
        // Follow the lesson being worked on.
        shownLessonId.set(lesson.id());
        shownSegments.clear();
      }
      if (shownLessonId.get() == lesson.id()) {
        shownTitle.set(lesson.title());
        shownStatus.set(lesson.status());
        shownDownloading.set(LessonCard.isDownloading(lesson));
        if (lesson.status() == LessonStatus.TRANSCRIBING
            || lesson.status() == LessonStatus.PREPARING) {
          shownProgress.set(0);
        }
        if (lesson.status() == LessonStatus.TRANSCRIBING) {
          shownSegments.clear(); // a restart begins again from the first segment
        }
        if (lesson.status() == LessonStatus.READY) {
          shownProgress.set(1);
        }
      }
      if (lesson.status() == LessonStatus.READY) {
        message.set("“" + lesson.title() + "” está lista.");
      }
    });
  }

  @Override
  public void onSegment(Segment segment) {
    fx.execute(() -> {
      if (shownLessonId.get() == segment.lessonId()) {
        shownSegments.add(segment);
      }
    });
  }

  @Override
  public void onProgress(long lessonId, double ratio) {
    fx.execute(() -> {
      if (shownLessonId.get() == lessonId) {
        shownProgress.set(ratio);
      }
    });
  }

  @Override
  public void onFailed(long lessonId, String text) {
    fx.execute(() -> message.set(text == null ? "Algo salió mal." : text));
  }

  /** A message for the user (toast). */
  public void say(String text) {
    fx.execute(() -> message.set(text));
  }

  // ---- read-only views for the UI ----

  public ObservableList<LessonCard> recent() {
    return FXCollections.unmodifiableObservableList(recent);
  }

  /** Lessons with exam marks, the most recently marked first. */
  public ObservableList<ExamReminder> exams() {
    return exams;
  }

  public ObservableList<Subject> subjects() {
    return FXCollections.unmodifiableObservableList(subjects);
  }

  /** Lessons per subject id, for the sidebar. */
  public ObservableMap<Long, Integer> lessonCounts() {
    return FXCollections.unmodifiableObservableMap(lessonCounts);
  }

  public ObservableList<Segment> shownSegments() {
    return FXCollections.unmodifiableObservableList(shownSegments);
  }

  public LongProperty shownLessonIdProperty() {
    return shownLessonId;
  }

  public StringProperty shownTitleProperty() {
    return shownTitle;
  }

  /** True while the shown lesson downloads its file from a link. */
  public javafx.beans.property.BooleanProperty shownDownloadingProperty() {
    return shownDownloading;
  }

  public ObjectProperty<LessonStatus> shownStatusProperty() {
    return shownStatus;
  }

  public DoubleProperty shownProgressProperty() {
    return shownProgress;
  }

  public StringProperty messageProperty() {
    return message;
  }
}
