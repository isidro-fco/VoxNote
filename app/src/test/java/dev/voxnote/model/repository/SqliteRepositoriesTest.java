package dev.voxnote.model.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.MigrationRunner;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteRepositoriesTest {

  private static final Instant T0 = Instant.parse("2026-12-19T10:00:00Z");

  private Database db;
  private SubjectRepository subjects;
  private LessonRepository lessons;
  private SegmentRepository segments;
  private JobRepository jobs;

  @BeforeEach
  void open() {
    db = Database.inMemory(Clock.fixed(T0, ZoneOffset.UTC));
    subjects = new SqliteSubjectRepository(db);
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    jobs = new SqliteJobRepository(db);
  }

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void subjectsAreSortedAndUniqueIgnoringCase() {
    subjects.create("  Física ", "#F59E0B");
    Subject bd = subjects.create("Bases de datos", "#60A5FA");

    assertThat(subjects.findAll())
        .extracting(Subject::name)
        .containsExactly("Bases de datos", "Física");
    assertThat(subjects.findByName("bases de datos")).contains(bd);
    assertThat(bd.createdAt()).isEqualTo(T0);
    assertThatThrownBy(() -> subjects.create("Física", "#000000"))
        .isInstanceOf(DataAccessException.class);

    subjects.rename(bd.id(), "BD");
    subjects.recolor(bd.id(), "#F87171");
    assertThat(subjects.findById(bd.id()).orElseThrow())
        .extracting(Subject::name, Subject::color)
        .containsExactly("BD", "#F87171");
  }

  @Test
  void lessonLifecycle() {
    Subject s = subjects.create("Cálculo", "#F59E0B");
    Lesson lesson = lessons.create(new NewLesson(s.id(), "Clase 1", "/home/clase1.mp4", "es"));

    assertThat(lesson.status()).isEqualTo(LessonStatus.QUEUED);
    assertThat(lesson.audioPath()).isEmpty();
    assertThat(lesson.language()).isEqualTo("es");

    lessons.updateAudio(lesson.id(), "/media/1/audio.m4a", null, 600_000);
    lessons.updateStatus(lesson.id(), LessonStatus.TRANSCRIBING);
    lessons.updateTranscription(lesson.id(), "whisper-small-q5_1", Device.CPU, "es");
    lessons.updateLastPosition(lesson.id(), 12_345);

    Lesson stored = lessons.findById(lesson.id()).orElseThrow();
    assertThat(stored.durationMs()).isEqualTo(600_000);
    assertThat(stored.status()).isEqualTo(LessonStatus.TRANSCRIBING);
    assertThat(stored.device()).isEqualTo(Device.CPU);
    assertThat(stored.lastPositionMs()).isEqualTo(12_345);
    assertThat(lessons.findBySubject(s.id())).hasSize(1);
    assertThat(lessons.findRecent(5)).extracting(Lesson::id).containsExactly(lesson.id());
  }

  @Test
  void segmentsAreOrderedSearchableAndDeletable() {
    long lessonId = newLesson();
    segments.insert(Segment.of(lessonId, 1, 5_000, 9_000, "La segunda forma normal"));
    Segment first = segments.insert(Segment.of(lessonId, 0, 0, 5_000, "Normalización"));

    assertThat(first.id()).isPositive();
    assertThat(segments.findByLesson(lessonId)).extracting(Segment::idx).containsExactly(0, 1);
    assertThat(segments.countByLesson(lessonId)).isEqualTo(2);

    long hits =
        db.read(c -> {
          try (var st = c.createStatement();
              var rs =
                  st.executeQuery(
                      "SELECT count(*) FROM segment_fts WHERE segment_fts MATCH 'normalizacion'")) {
            rs.next();
            return rs.getLong(1);
          }
        });
    assertThat(hits).isEqualTo(1);

    segments.deleteByLesson(lessonId);
    assertThat(segments.countByLesson(lessonId)).isZero();
  }

  @Test
  void unfinishedJobsFormTheQueueToResume() {
    long lessonId = newLesson();
    var prepare = jobs.create(lessonId, JobKind.PREPARE_AUDIO);
    var transcribe = jobs.create(lessonId, JobKind.TRANSCRIBE);

    jobs.updateStatus(prepare.id(), JobStatus.DONE, null);
    jobs.updateStatus(transcribe.id(), JobStatus.RUNNING, null);
    jobs.updateProgress(transcribe.id(), 1.7);

    assertThat(jobs.findUnfinished()).extracting(j -> j.id()).containsExactly(transcribe.id());
    assertThat(jobs.findById(transcribe.id()).orElseThrow().progress()).isEqualTo(1.0);

    jobs.updateStatus(transcribe.id(), JobStatus.FAILED, "Motor caído");
    assertThat(jobs.findUnfinished()).isEmpty();
    assertThat(jobs.findByLesson(lessonId)).hasSize(2);
    assertThat(jobs.findById(transcribe.id()).orElseThrow().error()).isEqualTo("Motor caído");
  }

  @Test
  void deletingALessonCascades() {
    long lessonId = newLesson();
    segments.insert(Segment.of(lessonId, 0, 0, 1, "x"));
    jobs.create(lessonId, JobKind.TRANSCRIBE);

    lessons.delete(lessonId);

    assertThat(segments.countByLesson(lessonId)).isZero();
    assertThat(jobs.findByLesson(lessonId)).isEmpty();
  }

  @Test
  void fileDatabaseSurvivesReopeningAndIsMigratedOnce(@TempDir Path dir) {
    Path file = dir.resolve("data/voxnote.db");
    Clock clock = Clock.fixed(T0, ZoneOffset.UTC);
    try (Database first = Database.open(file, clock)) {
      new SqliteSubjectRepository(first).create("Inglés", "#34D399");
    }
    try (Database second = Database.open(file, clock)) {
      assertThat(MigrationRunner.currentVersion(second)).isEqualTo(3);
      assertThat(new SqliteSubjectRepository(second).findAll()).hasSize(1);
    }
  }

  private long newLesson() {
    Subject s = subjects.create("Materia " + System.nanoTime(), "#F59E0B");
    return lessons.create(new NewLesson(s.id(), "Clase", null, null)).id();
  }
}
