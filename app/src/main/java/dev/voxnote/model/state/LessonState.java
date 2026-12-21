package dev.voxnote.model.state;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Peaks;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.service.LessonEvents;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableSet;
import javafx.collections.transformation.FilteredList;

/**
 * Observable state of the open lesson (ROADMAP §5.3): transcript, playback, search, bookmarks and
 * notes. Services update it from any thread; every change is applied on the FX thread through the
 * {@link FxDispatcher}. The view binds to it; it never changes it.
 */
public final class LessonState implements LessonEvents {

  private final FxDispatcher fx;

  private final LongProperty lessonId = new SimpleLongProperty(0);
  private final StringProperty title = new SimpleStringProperty("");
  private final LongProperty subjectId = new SimpleLongProperty(0);
  private final StringProperty subjectName = new SimpleStringProperty("");
  private final StringProperty subjectColor = new SimpleStringProperty("#F59E0B");
  private final StringProperty meta = new SimpleStringProperty("");
  private final ObjectProperty<LessonStatus> status = new SimpleObjectProperty<>();

  private final ObservableList<Segment> segments = FXCollections.observableArrayList();
  private final FilteredList<Segment> visibleSegments = new FilteredList<>(segments);
  private final ObservableList<Bookmark> bookmarks = FXCollections.observableArrayList();
  private final ObservableList<Note> notes = FXCollections.observableArrayList();
  private final ObjectProperty<Peaks> peaks = new SimpleObjectProperty<>(Peaks.EMPTY);

  private final LongProperty durationMs = new SimpleLongProperty(0);
  private final LongProperty positionMs = new SimpleLongProperty(0);
  private final BooleanProperty playing = new SimpleBooleanProperty(false);
  private final DoubleProperty rate = new SimpleDoubleProperty(1.0);
  private final StringProperty playerError = new SimpleStringProperty("");
  private final LongProperty activeSegmentId = new SimpleLongProperty(-1);

  private final StringProperty query = new SimpleStringProperty("");
  private final ObservableSet<Long> matches = FXCollections.observableSet(new HashSet<>());
  private final javafx.beans.property.IntegerProperty matchCount =
      new javafx.beans.property.SimpleIntegerProperty(0);
  private final ObjectProperty<StudyTab> tab = new SimpleObjectProperty<>(StudyTab.NOTES);

  public LessonState(FxDispatcher fx) {
    this.fx = fx;
  }

  // ---- updates from services (any thread) ----

  /** Shows a freshly opened lesson. */
  public void open(LessonDetails d) {
    fx.execute(() -> {
      lessonId.set(d.lessonId());
      title.set(d.title());
      subjectId.set(d.subjectId());
      subjectName.set(d.subjectName());
      subjectColor.set(d.subjectColor());
      meta.set(d.meta());
      status.set(d.status());
      durationMs.set(d.durationMs());
      peaks.set(d.peaks());
      query.set("");
      matches.clear();
      matchCount.set(0);
      visibleSegments.setPredicate(null);
      segments.setAll(d.segments());
      bookmarks.setAll(d.bookmarks());
      notes.setAll(d.notes());
      playing.set(false);
      rate.set(1.0);
      playerError.set("");
      positionMs.set(d.lastPositionMs());
      activeSegmentId.set(activeId(segments, d.lastPositionMs()));
    });
  }

  /** Forgets the lesson (the screen was left). */
  public void close() {
    fx.execute(() -> {
      lessonId.set(0);
      segments.clear();
      bookmarks.clear();
      notes.clear();
      matches.clear();
      playing.set(false);
    });
  }

  /** The paragraphs changed (added, merged or deleted): the search filter stays. */
  public void setSegments(long forLesson, List<Segment> list) {
    List<Segment> copy = List.copyOf(list);
    fx.execute(() -> {
      if (lessonId.get() == forLesson) {
        segments.setAll(copy);
        activeSegmentId.set(activeId(segments, positionMs.get()));
      }
    });
  }

  /** The class was renamed or moved to another subject. */
  public void setHeader(
      long forLesson, String newTitle, long newSubjectId, String name, String color, String line) {
    fx.execute(() -> {
      if (lessonId.get() == forLesson) {
        title.set(newTitle);
        subjectId.set(newSubjectId);
        subjectName.set(name);
        subjectColor.set(color);
        meta.set(line);
      }
    });
  }

  public void setPosition(long ms) {
    fx.execute(() -> {
      positionMs.set(ms);
      activeSegmentId.set(activeId(segments, ms));
    });
  }

  public void setPlaying(boolean value) {
    fx.execute(() -> playing.set(value));
  }

  public void setRate(double value) {
    fx.execute(() -> rate.set(value));
  }

  public void setDuration(long ms) {
    fx.execute(() -> {
      if (ms > 0) {
        durationMs.set(ms);
      }
    });
  }

  public void setPlayerError(String text) {
    fx.execute(() -> playerError.set(text == null ? "" : text));
  }

  public void setPeaks(long forLesson, Peaks value) {
    fx.execute(() -> {
      if (lessonId.get() == forLesson) {
        peaks.set(value);
      }
    });
  }

  /** A paragraph was corrected. */
  public void replaceSegment(Segment segment) {
    fx.execute(() -> {
      for (int i = 0; i < segments.size(); i++) {
        if (segments.get(i).id() == segment.id()) {
          segments.set(i, segment);
          return;
        }
      }
    });
  }

  public void setBookmarks(long forLesson, List<Bookmark> list) {
    fx.execute(() -> {
      if (lessonId.get() == forLesson) {
        bookmarks.setAll(list);
      }
    });
  }

  public void setNotes(long forLesson, List<Note> list) {
    fx.execute(() -> {
      if (lessonId.get() == forLesson) {
        notes.setAll(list);
      }
    });
  }

  /** Search results: an empty query shows every paragraph again. */
  public void setSearch(String text, List<Long> ids) {
    fx.execute(() -> {
      String q = text == null ? "" : text;
      matches.clear();
      matches.addAll(ids);
      matchCount.set(ids.size());
      visibleSegments.setPredicate(q.isBlank() ? null : s -> matches.contains(s.id()));
      query.set(q);
    });
  }

  public void setTab(StudyTab value) {
    fx.execute(() -> tab.set(value));
  }

  // ---- live transcription (worker threads) ----

  @Override
  public void onLessonChanged(Lesson lesson) {
    fx.execute(() -> {
      if (lessonId.get() == lesson.id()) {
        status.set(lesson.status());
        if (lesson.status() == LessonStatus.TRANSCRIBING) {
          segments.clear(); // a restart begins again from the first paragraph
        }
        if (lesson.durationMs() > 0) {
          durationMs.set(lesson.durationMs());
        }
      }
    });
  }

  @Override
  public void onSegment(Segment segment) {
    fx.execute(() -> {
      if (lessonId.get() == segment.lessonId()) {
        segments.add(segment);
      }
    });
  }

  // ---- queries (FX thread) ----

  /** The paragraph being played: the last one with {@code startMs <= ms} (ROADMAP §9.5). */
  public static long activeId(List<Segment> list, long ms) {
    int lo = 0;
    int hi = list.size() - 1;
    int found = -1;
    while (lo <= hi) {
      int mid = (lo + hi) >>> 1;
      if (list.get(mid).startMs() <= ms) {
        found = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return found < 0 ? -1 : list.get(found).id();
  }

  public Optional<Segment> activeSegment() {
    long id = activeSegmentId.get();
    return segments.stream().filter(s -> s.id() == id).findFirst();
  }

  public Optional<Segment> segment(long id) {
    return segments.stream().filter(s -> s.id() == id).findFirst();
  }

  /** The bookmark of a paragraph, if it has one. */
  public Optional<Bookmark> bookmarkOf(long segmentId) {
    return bookmarks.stream()
        .filter(b -> b.segmentId() != null && b.segmentId() == segmentId)
        .findFirst();
  }

  public boolean isExam(long segmentId) {
    return bookmarkOf(segmentId).map(b -> b.tag() == BookmarkTag.EXAM).orElse(false);
  }

  public Set<Long> matchIds() {
    return FXCollections.unmodifiableObservableSet(matches);
  }

  public javafx.beans.property.ReadOnlyIntegerProperty matchCountProperty() {
    return matchCount;
  }

  // ---- read-only views for the UI ----

  public long getLessonId() {
    return lessonId.get();
  }

  public LongProperty lessonIdProperty() {
    return lessonId;
  }

  public StringProperty titleProperty() {
    return title;
  }

  public LongProperty subjectIdProperty() {
    return subjectId;
  }

  public StringProperty subjectNameProperty() {
    return subjectName;
  }

  public StringProperty subjectColorProperty() {
    return subjectColor;
  }

  public StringProperty metaProperty() {
    return meta;
  }

  public ObjectProperty<LessonStatus> statusProperty() {
    return status;
  }

  public ObservableList<Segment> segments() {
    return FXCollections.unmodifiableObservableList(segments);
  }

  /** The paragraphs shown: all of them, or only the matches while searching. */
  public ObservableList<Segment> visibleSegments() {
    return visibleSegments;
  }

  public ObservableList<Bookmark> bookmarks() {
    return FXCollections.unmodifiableObservableList(bookmarks);
  }

  public ObservableList<Note> notes() {
    return FXCollections.unmodifiableObservableList(notes);
  }

  public ObjectProperty<Peaks> peaksProperty() {
    return peaks;
  }

  public LongProperty durationMsProperty() {
    return durationMs;
  }

  public LongProperty positionMsProperty() {
    return positionMs;
  }

  public long getPositionMs() {
    return positionMs.get();
  }

  public BooleanProperty playingProperty() {
    return playing;
  }

  public DoubleProperty rateProperty() {
    return rate;
  }

  public StringProperty playerErrorProperty() {
    return playerError;
  }

  public LongProperty activeSegmentIdProperty() {
    return activeSegmentId;
  }

  public StringProperty queryProperty() {
    return query;
  }

  public ObjectProperty<StudyTab> tabProperty() {
    return tab;
  }
}
