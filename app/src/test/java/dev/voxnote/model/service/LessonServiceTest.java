package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Peaks;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.media.FakeAudioPlayer;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.WaveformBuilder;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.LessonState;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LessonServiceTest {

  @TempDir Path dir;

  private Database db;
  private SqliteLessonRepository lessons;
  private SqliteSegmentRepository segments;
  private FakeAudioPlayer player;
  private LessonState state;
  private LessonService service;
  private long lesson;

  @BeforeEach
  void open() throws Exception {
    db = Database.inMemory(Clock.fixed(Instant.parse("2026-12-19T17:00:00Z"), ZoneOffset.UTC));
    var subjects = new SqliteSubjectRepository(db);
    long subject = subjects.create("Bases de datos", "#60A5FA").id();
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    lesson = lessons.create(new NewLesson(subject, "Clase 12 · Normalización", "/x", "es")).id();
    Path peaks = dir.resolve("peaks.bin");
    WaveformBuilder.write(new Peaks(50, new byte[] {1, 2, 3}), peaks);
    lessons.updateAudio(lesson, dir.resolve("audio.m4a").toString(), peaks.toString(), 3_120_000);
    lessons.updateStatus(lesson, LessonStatus.READY);
    lessons.updateLastPosition(lesson, 15_000);
    segments.insert(Segment.of(lesson, 0, 0, 10_000, "Hoy vemos normalización."));
    segments.insert(Segment.of(lesson, 1, 10_000, 20_000, "La primera forma normal."));

    player = new FakeAudioPlayer();
    state = new LessonState(FxDispatcher.direct());
    var bookmarks = new BookmarkService(new SqliteBookmarkRepository(db));
    service =
        new LessonService(
            lessons,
            segments,
            subjects,
            bookmarks,
            new NoteService(new SqliteNoteRepository(db)),
            new SearchService(segments),
            new PlaybackService(player, lessons, state, null),
            new FfmpegService(Path.of("ffmpeg")),
            new AppPaths(dir),
            state,
            ZoneId.of("America/Mexico_City"));
  }

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void openingALessonFillsTheStateAndResumesWhereItWas() {
    service.open(lesson);
    assertThat(state.titleProperty().get()).isEqualTo("Clase 12 · Normalización");
    assertThat(state.metaProperty().get()).isEqualTo("Bases de datos · 19 dic 2026 · 52 min");
    assertThat(state.segments()).hasSize(2);
    assertThat(state.peaksProperty().get().values()).containsExactly(1, 2, 3);
    assertThat(state.activeSegmentIdProperty().get()).isEqualTo(state.segments().get(1).id());
    assertThat(player.position).isEqualTo(15_000);
  }

  @Test
  void searchFiltersTheVisibleParagraphsAndClears() {
    service.open(lesson);
    assertThat(service.search(lesson, "forma")).isEqualTo(1);
    assertThat(state.visibleSegments()).extracting(Segment::idx).containsExactly(1);
    assertThat(state.matchCountProperty().get()).isEqualTo(1);
    service.search(lesson, "");
    assertThat(state.visibleSegments()).hasSize(2);
  }

  @Test
  void aCorrectionIsStoredAndShown() {
    service.open(lesson);
    long id = state.segments().getFirst().id();
    service.editSegment(id, "  Hoy vemos   la normalización. ");
    assertThat(state.segments().getFirst().text()).isEqualTo("Hoy vemos la normalización.");
    assertThat(state.segments().getFirst().edited()).isTrue();
    assertThat(segments.findByLesson(lesson).getFirst().edited()).isTrue();
    assertThatThrownBy(() -> service.editSegment(id, " ")).hasMessageContaining("vacío");
  }

  @Test
  void bookmarksAndNotesUpdateTheState() {
    service.open(lesson);
    Segment first = state.segments().getFirst();
    service.toggleBookmark(first);
    service.toggleExam(first);
    assertThat(state.isExam(first.id())).isTrue();
    service.addNote(lesson, 61_000, "Preguntar por la 3FN");
    assertThat(state.notes()).extracting(n -> n.text()).containsExactly("Preguntar por la 3FN");
    service.deleteNote(lesson, state.notes().getFirst().id());
    assertThat(state.notes()).isEmpty();
    service.toggleBookmark(first);
    assertThat(state.bookmarks()).isEmpty();
  }

  @Test
  void leavingSavesThePosition() {
    service.open(lesson);
    player.position = 42_000;
    service.close();
    Lesson stored = lessons.findById(lesson).orElseThrow();
    assertThat(stored.lastPositionMs()).isEqualTo(42_000);
    assertThat(state.getLessonId()).isZero();
  }

  @Test
  void minutesReadNaturally() {
    assertThat(LessonService.minutes(20_000)).isEqualTo("1 min");
    assertThat(LessonService.minutes(4_000_000)).isEqualTo("1 h 07 min");
    assertThat(BookmarkTag.values()).hasSize(2);
  }
}
