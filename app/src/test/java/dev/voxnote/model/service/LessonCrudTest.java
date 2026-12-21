package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FakeAudioPlayer;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.LessonState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renaming, moving and deleting classes; adding, joining and deleting paragraphs. */
class LessonCrudTest {

  @TempDir Path dir;

  private Database db;
  private SqliteLessonRepository lessons;
  private SqliteSegmentRepository segments;
  private SqliteBookmarkRepository bookmarkRepo;
  private SubjectService subjects;
  private LessonState state;
  private LessonService service;
  private LessonEditService edits;
  private final AtomicInteger reloads = new AtomicInteger();
  private long lesson;

  @BeforeEach
  void open() {
    db = Database.inMemory(Clock.fixed(Instant.parse("2026-12-19T17:00:00Z"), ZoneOffset.UTC));
    var subjectRepo = new SqliteSubjectRepository(db);
    subjects = new SubjectService(subjectRepo);
    long subject = subjects.create("Bases de datos").id();
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    lesson = lessons.create(new NewLesson(subject, "Clase 12", "/x", "es")).id();
    lessons.updateStatus(lesson, LessonStatus.READY);
    segments.insert(Segment.of(lesson, 0, 0, 10_000, "Uno."));
    segments.insert(Segment.of(lesson, 1, 10_000, 20_000, "Dos."));
    segments.insert(Segment.of(lesson, 2, 20_000, 30_000, "Tres."));
    bookmarkRepo = new SqliteBookmarkRepository(db);
    state = new LessonState(FxDispatcher.direct());
    service =
        new LessonService(
            lessons,
            segments,
            subjectRepo,
            new BookmarkService(bookmarkRepo),
            new NoteService(new SqliteNoteRepository(db)),
            new SearchService(segments),
            new PlaybackService(new FakeAudioPlayer(), lessons, state, null),
            new FfmpegService(Path.of("ffmpeg")),
            new AppPaths(dir),
            state,
            ZoneId.of("America/Mexico_City"));
    edits =
        new LessonEditService(
            lessons,
            subjects,
            new JobQueue(new SqliteJobRepository(db)),
            new AppPaths(dir),
            service,
            reloads::incrementAndGet);
    service.open(lesson);
  }

  @AfterEach
  void close() {
    db.close();
  }

  private java.util.List<String> texts() {
    return segments.findByLesson(lesson).stream().map(Segment::text).toList();
  }

  private java.util.List<Integer> indexes() {
    return segments.findByLesson(lesson).stream().map(Segment::idx).toList();
  }

  @Test
  void aParagraphCanBeAddedBelowAnotherOrAtTheStart() {
    Segment first = state.segments().getFirst();
    Segment added = service.addSegmentAfter(lesson, first.id(), "  Uno y   medio. ");
    assertThat(texts()).containsExactly("Uno.", "Uno y medio.", "Dos.", "Tres.");
    assertThat(indexes()).containsExactly(0, 1, 2, 3);
    assertThat(added.startMs()).isEqualTo(10_000);
    assertThat(added.edited()).isTrue();
    assertThat(state.segments()).extracting(Segment::text).contains("Uno y medio.");
    service.addSegmentAfter(lesson, 0, "Cero.");
    assertThat(texts().getFirst()).isEqualTo("Cero.");
    assertThat(indexes()).containsExactly(0, 1, 2, 3, 4);
    assertThatThrownBy(() -> service.addSegmentAfter(lesson, first.id(), " "))
        .hasMessageContaining("vacío");
  }

  @Test
  void joiningKeepsBothTextsAndMovesTheBookmark() {
    Segment first = state.segments().getFirst();
    Segment second = state.segments().get(1);
    service.toggleBookmark(second);
    Segment merged = service.mergeWithNext(lesson, first.id());
    assertThat(merged.text()).isEqualTo("Uno. Dos.");
    assertThat(merged.endMs()).isEqualTo(20_000);
    assertThat(texts()).containsExactly("Uno. Dos.", "Tres.");
    assertThat(indexes()).containsExactly(0, 1);
    assertThat(state.bookmarks())
        .singleElement()
        .satisfies(b -> assertThat(b.segmentId()).isEqualTo(first.id()));
    Segment last = state.segments().getLast();
    assertThatThrownBy(() -> service.mergeWithNext(lesson, last.id()))
        .hasMessageContaining("último");
  }

  @Test
  void deletingAParagraphClosesTheGapAndTheSearchForgetsIt() {
    Segment second = state.segments().get(1);
    service.deleteSegment(lesson, second.id());
    assertThat(texts()).containsExactly("Uno.", "Tres.");
    assertThat(indexes()).containsExactly(0, 1);
    assertThat(state.segments()).hasSize(2);
    assertThat(service.search(lesson, "dos")).isZero();
    // A new paragraph after the gap still finds a free place.
    service.addSegmentAfter(lesson, state.segments().getLast().id(), "Cuatro.");
    assertThat(indexes()).containsExactly(0, 1, 2);
  }

  @Test
  void theOnlyParagraphCannotBeDeleted() {
    service.deleteSegment(lesson, state.segments().get(0).id());
    service.deleteSegment(lesson, state.segments().get(0).id());
    assertThatThrownBy(() -> service.deleteSegment(lesson, state.segments().get(0).id()))
        .hasMessageContaining("único");
  }

  @Test
  void renamingAndMovingUpdateTheOpenClassAndTheLists() {
    edits.rename(lesson, "  Normalización   (parte 1) ");
    assertThat(lessons.findById(lesson).orElseThrow().title()).isEqualTo("Normalización (parte 1)");
    assertThat(state.titleProperty().get()).isEqualTo("Normalización (parte 1)");
    assertThatThrownBy(() -> edits.rename(lesson, "  ")).hasMessageContaining("nombre");

    var moved = edits.moveTo(lesson, "Redes");
    assertThat(lessons.findById(lesson).orElseThrow().subjectId()).isEqualTo(moved.id());
    assertThat(state.subjectNameProperty().get()).isEqualTo("Redes");
    assertThat(subjects.list()).extracting(s -> s.name()).contains("Bases de datos", "Redes");
    assertThat(reloads.get()).isEqualTo(2);
  }

  @Test
  void deletingAClassRemovesItsDataAndAudio() throws Exception {
    Path media = new AppPaths(dir).media(lesson);
    Files.createDirectories(media);
    Files.writeString(media.resolve("audio.m4a"), "x");
    edits.delete(lesson);
    assertThat(lessons.findById(lesson)).isEmpty();
    assertThat(segments.findByLesson(lesson)).isEmpty();
    assertThat(media).doesNotExist();
    assertThat(state.getLessonId()).isZero();
    assertThat(reloads.get()).isEqualTo(1);
  }

  @Test
  void aClassBeingProcessedIsNotDeleted() {
    lessons.updateStatus(lesson, LessonStatus.TRANSCRIBING);
    assertThatThrownBy(() -> edits.delete(lesson)).hasMessageContaining("Cancela");
    assertThat(lessons.findById(lesson)).isPresent();
  }
}
