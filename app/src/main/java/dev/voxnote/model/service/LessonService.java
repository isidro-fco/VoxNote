package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Peaks;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.WaveformBuilder;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.StudyRepository;
import dev.voxnote.model.repository.SubjectRepository;
import dev.voxnote.model.state.LessonDetails;
import dev.voxnote.model.state.LessonState;
import dev.voxnote.model.state.StudyState;
import dev.voxnote.model.study.SummaryJson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The lesson screen's use cases (ROADMAP §9.5): open a lesson with its transcript, bookmarks and
 * notes; correct a paragraph; mark; take notes; search. Results land in {@link LessonState}.
 */
public final class LessonService {

  private static final Logger LOG = LoggerFactory.getLogger(LessonService.class);
  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("d MMM yyyy", Locale.of("es", "MX"));

  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final SubjectRepository subjects;
  private final BookmarkService bookmarks;
  private final NoteService notes;
  private final SearchService search;
  private final PlaybackService playback;
  private final FfmpegService ffmpeg;
  private final AppPaths paths;
  private final LessonState state;
  private final ZoneId zone;
  private StudyRepository study;
  private StudyState studyState;
  private BooleanSupplier studyAvailable = () -> false;

  public LessonService(
      LessonRepository lessons,
      SegmentRepository segments,
      SubjectRepository subjects,
      BookmarkService bookmarks,
      NoteService notes,
      SearchService search,
      PlaybackService playback,
      FfmpegService ffmpeg,
      AppPaths paths,
      LessonState state,
      ZoneId zone) {
    this.lessons = lessons;
    this.segments = segments;
    this.subjects = subjects;
    this.bookmarks = bookmarks;
    this.notes = notes;
    this.search = search;
    this.playback = playback;
    this.ffmpeg = ffmpeg;
    this.paths = paths;
    this.state = state;
    this.zone = zone;
  }

  /** Also loads the lesson's summary and review cards into {@code state} when a lesson opens. */
  public void setStudy(StudyRepository study, StudyState state, BooleanSupplier available) {
    this.study = study;
    this.studyState = state;
    this.studyAvailable = available;
  }

  private TranslationService translation;
  private dev.voxnote.model.state.TranslationState translationState;

  /** Shows each lesson's translation in {@code state} (ADR-020). */
  public void setTranslation(
      TranslationService service, dev.voxnote.model.state.TranslationState state) {
    this.translation = service;
    this.translationState = state;
  }

  /** Id of the lesson on screen, 0 when none. */
  public long openLessonId() {
    return state.getLessonId();
  }

  /** Re-reads title and subject of the open lesson (after a rename or a move). */
  public void refreshHeader(long lessonId) {
    if (state.getLessonId() != lessonId) {
      return;
    }
    lessons
        .findById(lessonId)
        .ifPresent(lesson -> {
          Optional<Subject> subject =
              subjects.findAll().stream().filter(s -> s.id() == lesson.subjectId()).findFirst();
          String name = subject.map(Subject::name).orElse("");
          state.setHeader(
              lessonId,
              lesson.title(),
              lesson.subjectId(),
              name,
              subject.map(Subject::color).orElse(Subject.PALETTE.getFirst()),
              meta(lesson, name));
        });
  }

  // ---- paragraphs (CRUD of the transcript) ----

  /**
   * Adds a paragraph under {@code afterSegmentId} (0: at the start), at the minute where that one
   * ends. Returns it.
   */
  public Segment addSegmentAfter(long lessonId, long afterSegmentId, String text) {
    String clean = cleanText(text);
    List<Segment> all = segments.findByLesson(lessonId);
    int afterIdx = -1;
    long start = 0;
    long end = 0;
    for (int i = 0; i < all.size(); i++) {
      Segment s = all.get(i);
      if (s.id() == afterSegmentId) {
        afterIdx = s.idx();
        start = s.endMs();
        end = i + 1 < all.size() ? Math.max(start, all.get(i + 1).startMs()) : start;
      }
    }
    if (afterSegmentId != 0 && afterIdx < 0) {
      throw new IllegalArgumentException("No existe el párrafo");
    }
    if (afterSegmentId == 0 && !all.isEmpty()) {
      end = all.getFirst().startMs();
    }
    Segment added = segments.insertAfter(lessonId, afterIdx, start, end, clean);
    afterStructureChange(lessonId);
    return added;
  }

  /** Deletes a paragraph (its bookmark stays at that minute). */
  public void deleteSegment(long lessonId, long segmentId) {
    List<Segment> all = segments.findByLesson(lessonId);
    if (all.stream().noneMatch(s -> s.id() == segmentId)) {
      throw new IllegalArgumentException("No existe el párrafo");
    }
    if (all.size() == 1) {
      throw new IllegalArgumentException(
          "Es el único párrafo de la clase. Para quitarlo todo, elimina la clase.");
    }
    segments.delete(segmentId);
    afterStructureChange(lessonId);
  }

  /** Joins a paragraph with the next one. */
  public Segment mergeWithNext(long lessonId, long segmentId) {
    Segment merged = segments.mergeWithNext(segmentId);
    afterStructureChange(lessonId);
    return merged;
  }

  private static String cleanText(String text) {
    String clean = text == null ? "" : text.strip().replaceAll("\\s+", " ");
    if (clean.isEmpty()) {
      throw new IllegalArgumentException("El párrafo no puede quedar vacío.");
    }
    return clean;
  }

  /** Paragraphs, bookmarks and translation of the open lesson after a paragraph came or went. */
  private void afterStructureChange(long lessonId) {
    state.setSegments(lessonId, segments.findByLesson(lessonId));
    state.setBookmarks(lessonId, bookmarks.list(lessonId));
    if (!state.queryProperty().get().isBlank()) {
      search(lessonId, state.queryProperty().get());
    }
    lessons.findById(lessonId).ifPresent(this::openTranslation);
  }

  /** Loads a lesson into the state and its audio into the player, at the last position. */
  public LessonDetails open(long lessonId) {
    Lesson lesson =
        lessons
            .findById(lessonId)
            .orElseThrow(() -> new IllegalArgumentException("No existe la clase"));
    Optional<Subject> subject =
        subjects.findAll().stream().filter(s -> s.id() == lesson.subjectId()).findFirst();
    Peaks peaks = readPeaks(lesson);
    LessonDetails details =
        new LessonDetails(
            lesson.id(),
            lesson.title(),
            lesson.subjectId(),
            subject.map(Subject::name).orElse(""),
            subject.map(Subject::color).orElse(Subject.PALETTE.getFirst()),
            meta(lesson, subject.map(Subject::name).orElse("")),
            lesson.status(),
            lesson.durationMs(),
            lesson.lastPositionMs(),
            peaks,
            segments.findByLesson(lessonId),
            bookmarks.list(lessonId),
            notes.list(lessonId));
    state.open(details);
    openStudy(lesson);
    openTranslation(lesson);
    if (!lesson.audioPath().isEmpty()) {
      playback.load(
          lessonId, Path.of(lesson.audioPath()), lesson.durationMs(), lesson.lastPositionMs());
      if (peaks.isEmpty()) {
        Thread.ofVirtual().name("voxnote-peaks").start(() -> buildPeaks(lesson));
      }
    }
    return details;
  }

  private void openStudy(Lesson lesson) {
    if (study == null) {
      return;
    }
    Summary summary =
        study.findSummary(lesson.id()).map(s -> SummaryJson.read(s.json())).orElse(null);
    StudyState.Status status;
    if (lesson.status() == LessonStatus.SUMMARIZING) {
      status = StudyState.Status.QUEUED;
    } else if (summary != null) {
      status = StudyState.Status.READY;
    } else {
      status =
          studyAvailable.getAsBoolean() ? StudyState.Status.NONE : StudyState.Status.UNAVAILABLE;
    }
    studyState.open(lesson.id(), status, summary, study.findQuiz(lesson.id()));
  }

  private void openTranslation(Lesson lesson) {
    if (translation == null) {
      return;
    }
    String source = TranslationService.sourceLanguage(lesson);
    java.util.Map<Long, String> texts = translation.textsOf(lesson.id());
    int missing = translation.untranslated(lesson.id()).size();
    dev.voxnote.model.state.TranslationState.Status status;
    if (translation.isActive(lesson.id())) {
      status = dev.voxnote.model.state.TranslationState.Status.QUEUED;
    } else if (!texts.isEmpty()) {
      status =
          missing == 0
              ? dev.voxnote.model.state.TranslationState.Status.READY
              : dev.voxnote.model.state.TranslationState.Status.PARTIAL;
    } else if (dev.voxnote.model.study.Languages.isSpanish(source)) {
      status = dev.voxnote.model.state.TranslationState.Status.NOT_NEEDED;
    } else if (!translation.available()) {
      status = dev.voxnote.model.state.TranslationState.Status.UNAVAILABLE;
    } else {
      status = dev.voxnote.model.state.TranslationState.Status.NONE;
    }
    translationState.open(
        lesson.id(), status, dev.voxnote.model.study.Languages.name(source), texts, missing);
  }

  /** Leaves the lesson: stores the position and releases the audio. */
  public void close() {
    playback.unload();
    state.close();
    if (studyState != null) {
      studyState.close();
    }
    if (translationState != null) {
      translationState.close();
    }
  }

  /** Saves a corrected paragraph (double click → edit, ROADMAP §9.5). */
  public Segment editSegment(long segmentId, String text) {
    String clean = text == null ? "" : text.strip().replaceAll("\\s+", " ");
    if (clean.isEmpty()) {
      throw new IllegalArgumentException("El párrafo no puede quedar vacío.");
    }
    Segment current =
        state
            .segment(segmentId)
            .orElseThrow(() -> new IllegalArgumentException("No existe el párrafo"));
    if (clean.equals(current.text())) {
      return current; // nothing changed: keep its translation
    }
    segments.updateText(segmentId, clean); // also drops its translation (V002 trigger)
    if (translationState != null) {
      translationState.forget(segmentId);
    }
    Segment fixed =
        new Segment(
            current.id(),
            current.lessonId(),
            current.idx(),
            current.startMs(),
            current.endMs(),
            clean,
            true);
    state.replaceSegment(fixed);
    return fixed;
  }

  public Optional<Bookmark> toggleBookmark(Segment segment) {
    Optional<Bookmark> result = bookmarks.toggle(segment);
    state.setBookmarks(segment.lessonId(), bookmarks.list(segment.lessonId()));
    return result;
  }

  public Optional<Bookmark> toggleExam(Segment segment) {
    Optional<Bookmark> result = bookmarks.toggleExam(segment);
    state.setBookmarks(segment.lessonId(), bookmarks.list(segment.lessonId()));
    return result;
  }

  public void deleteBookmark(long lessonId, long bookmarkId) {
    bookmarks.delete(bookmarkId);
    state.setBookmarks(lessonId, bookmarks.list(lessonId));
  }

  public Note addNote(long lessonId, long atMs, String text) {
    Note note = notes.add(lessonId, atMs, text);
    state.setNotes(lessonId, notes.list(lessonId));
    return note;
  }

  public Note updateNote(long lessonId, long noteId, String text) {
    Note note = notes.update(noteId, text);
    state.setNotes(lessonId, notes.list(lessonId));
    return note;
  }

  public void deleteNote(long lessonId, long noteId) {
    notes.delete(noteId);
    state.setNotes(lessonId, notes.list(lessonId));
  }

  /** Filters the paragraphs of the open lesson; a blank query shows them all. */
  public int search(long lessonId, String query) {
    List<Long> ids = search.searchLesson(lessonId, query);
    state.setSearch(query, ids);
    return ids.size();
  }

  /** "Bases de datos · 20 dic 2026 · 52 min". */
  String meta(Lesson lesson, String subjectName) {
    Instant when = lesson.recordedAt() != null ? lesson.recordedAt() : lesson.createdAt();
    String date = DATE.format(when.atZone(zone)).replace(".", "");
    StringBuilder sb = new StringBuilder();
    if (!subjectName.isEmpty()) {
      sb.append(subjectName).append(" · ");
    }
    sb.append(date);
    if (lesson.durationMs() > 0) {
      sb.append(" · ").append(minutes(lesson.durationMs()));
    }
    return sb.toString();
  }

  /** 3_120_000 → "52 min"; 4_000_000 → "1 h 06 min". */
  static String minutes(long ms) {
    long min = Math.max(1, Math.round(ms / 60_000.0));
    return min < 60 ? min + " min" : String.format("%d h %02d min", min / 60, min % 60);
  }

  private static Peaks readPeaks(Lesson lesson) {
    if (lesson.peaksPath() == null || lesson.peaksPath().isEmpty()) {
      return Peaks.EMPTY;
    }
    try {
      return WaveformBuilder.read(Path.of(lesson.peaksPath()));
    } catch (Exception e) {
      LOG.warn("Unreadable waveform for lesson {}", lesson.id(), e);
      return Peaks.EMPTY;
    }
  }

  /** Lessons prepared before the waveform existed get it the first time they are opened. */
  private void buildPeaks(Lesson lesson) {
    Path wav = paths.tmp().resolve("peaks-" + lesson.id() + ".wav");
    Path scratch = paths.tmp().resolve("peaks-" + lesson.id() + ".m4a");
    try {
      ffmpeg.prepare(Path.of(lesson.audioPath()), wav, scratch, r -> {}, () -> false);
      Peaks peaks = WaveformBuilder.fromWav(wav);
      Path file = paths.media(lesson.id()).resolve("peaks.bin");
      WaveformBuilder.write(peaks, file);
      lessons.updateAudio(lesson.id(), lesson.audioPath(), file.toString(), lesson.durationMs());
      state.setPeaks(lesson.id(), peaks);
    } catch (Exception e) {
      LOG.warn("Could not build the waveform of lesson {}", lesson.id(), e);
    } finally {
      try {
        Files.deleteIfExists(wav);
        Files.deleteIfExists(scratch);
      } catch (java.io.IOException ignored) {
        // best effort
      }
    }
  }
}
