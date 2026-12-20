package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.link.LinkDownloader;
import dev.voxnote.model.link.LinkException;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.testing.Wait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A class imported from a link: DOWNLOAD, then the usual PREPARE_AUDIO (ADR-020). */
class LinkImportServiceTest {

  private static final Duration WAIT = Duration.ofSeconds(10);

  @TempDir Path dir;

  private Database db;
  private SqliteLessonRepository lessons;
  private JobQueue queue;
  private LinkImportService service;
  private long subject;
  private volatile String failWith;
  private final List<Long> prepared = new CopyOnWriteArrayList<>();
  private final List<String> failures = new CopyOnWriteArrayList<>();

  /** Writes a small file, or fails with {@link #failWith}. */
  private final LinkDownloader fake =
      new LinkDownloader() {
        @Override
        public Download download(
            String url,
            Path folder,
            Consumer<Info> onInfo,
            DoubleConsumer progress,
            BooleanSupplier cancelled)
            throws LinkException {
          if (failWith != null) {
            throw new LinkException(failWith);
          }
          onInfo.accept(new Info("Lecture 3: Normal forms", 61_000, 1000));
          progress.accept(0.5);
          try {
            Files.createDirectories(folder);
            return new Download(
                Files.writeString(folder.resolve("download.m4a"), "audio"),
                "Lecture 3: Normal forms",
                61_000);
          } catch (java.io.IOException e) {
            throw new LinkException("io", e);
          }
        }

        @Override
        public Optional<String> version() {
          return Optional.of("2026.12.12");
        }

        @Override
        public String update() {
          return "2026.12.20";
        }
      };

  @BeforeEach
  void open() {
    db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
    lessons = new SqliteLessonRepository(db);
    queue = new JobQueue(new SqliteJobRepository(db));
    subject = new SqliteSubjectRepository(db).create("Inglés", "#34D399").id();
    LessonEvents events =
        new LessonEvents() {
          @Override
          public void onFailed(long lessonId, String message) {
            failures.add(message);
          }
        };
    service = new LinkImportService(lessons, queue, fake, new AppPaths(dir), events);
    queue.register(JobKind.DOWNLOAD, service);
    queue.register(JobKind.PREPARE_AUDIO, (job, context) -> prepared.add(job.lessonId()));
    queue.start();
  }

  @AfterEach
  void close() {
    queue.close();
    db.close();
  }

  @Test
  void downloadsThenHandsTheFileToThePreparation() throws Exception {
    Lesson created = service.importLink(" youtu.be/abc ", subject, null, "es");
    assertThat(created.title()).isEqualTo("Video de youtube.com");
    assertThat(created.sourceUrl()).isEqualTo("https://youtu.be/abc");
    assertThat(created.translateTo()).isEqualTo("es");

    Wait.until(WAIT, () -> prepared.contains(created.id()));
    Lesson after = lessons.findById(created.id()).orElseThrow();
    assertThat(after.title()).isEqualTo("Lecture 3: Normal forms");
    assertThat(after.sourcePath())
        .isEqualTo(
            dir.resolve("media")
                .resolve(Long.toString(created.id()))
                .resolve("download.m4a")
                .toString());
    assertThat(after.status()).isEqualTo(LessonStatus.QUEUED);
    assertThat(LinkImportService.needsDownload(after)).isFalse();
  }

  @Test
  void aFailedDownloadIsReportedAndCanBeRetried() throws Exception {
    failWith = "El video es privado o pide iniciar sesión, y VoxNote no puede bajarlo.";
    Lesson created = service.importLink("https://youtu.be/private", subject, "en", null);
    Wait.until(
        WAIT, () -> lessons.findById(created.id()).orElseThrow().status() == LessonStatus.FAILED);
    assertThat(failures).containsExactly(failWith);
    assertThat(LinkImportService.needsDownload(lessons.findById(created.id()).orElseThrow()))
        .isTrue();
    assertThat(prepared).isEmpty();
  }

  @Test
  void rejectsTextThatIsNotALink() {
    assertThatThrownBy(() -> service.importLink("mi clase de ayer", subject, null, null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("https://");
    assertThat(lessons.findRecent(10)).isEmpty();
  }
}
