package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.testing.Wait;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Phase 1 acceptance check with the real {@code voxnote-asr}, ffmpeg and SQLite: import a long
 * video, see text arrive while it runs, find it again after reopening the database.
 *
 * <p>Opt-in, since it needs a built engine and a model: {@code ./gradlew :app:test --tests
 * '*RealPipelineIT' -Dvoxnote.it.media=/path/clase.mp4 [-Dvoxnote.it.models=/data/dir]}.
 */
class RealPipelineIT {

  @TempDir Path dir;

  @Test
  void importsAndTranscribesARealClass() throws Exception {
    String media = System.getProperty("voxnote.it.media", "");
    assumeTrue(!media.isBlank(), "set voxnote.it.media to run");
    AppPaths models =
        System.getProperty("voxnote.it.models", "").isBlank()
            ? AppPaths.detect()
            : new AppPaths(Path.of(System.getProperty("voxnote.it.models")));
    AsrSettings settings = ModelService.installed(models);
    Path engine = EngineLocator.find("voxnote-asr").orElseThrow();
    Path ffmpegBin = FfmpegService.locate(null).orElseThrow();

    Path dbFile = dir.resolve("voxnote.db");
    AtomicLong firstSegmentAt = new AtomicLong();
    long start = System.nanoTime();
    long lessonId;
    try (Database db = Database.open(dbFile, Clock.systemUTC());
        EngineSupervisor sup =
            EngineSupervisor.withDefaults(
                "voxnote-asr", OsEngineProcess.launcher(engine), s -> {});
        JobQueue queue = new JobQueue(new SqliteJobRepository(db))) {
      var lessons = new SqliteLessonRepository(db);
      var segments = new SqliteSegmentRepository(db);
      FfmpegService ffmpeg = new FfmpegService(ffmpegBin);
      LessonEvents events =
          new LessonEvents() {
            @Override
            public void onSegment(Segment segment) {
              firstSegmentAt.compareAndSet(0, System.nanoTime());
              System.out.printf("[%s] %s%n", segment.startMs() / 1000, segment.text());
            }
          };
      ImportService imports =
          new ImportService(lessons, queue, ffmpeg, new AppPaths(dir.resolve("data")), events);
      TranscriptionService transcription =
          new TranscriptionService(
              lessons,
              segments,
              queue,
              new AsrClient(sup),
              ffmpeg,
              imports,
              () -> settings,
              events);
      queue.register(JobKind.PREPARE_AUDIO, imports).register(JobKind.TRANSCRIBE, transcription);
      queue.start();
      long subject =
          new SubjectService(new SqliteSubjectRepository(db)).findOrCreate("Prueba").id();

      lessonId =
          imports
              .importFiles(List.of(Path.of(media)), subject, new ImportService.Options("es"))
              .queued()
              .getFirst()
              .id();
      long id = lessonId;
      Wait.until(
          Duration.ofMinutes(30), () -> !lessons.findById(id).orElseThrow().status().isBusy());
      assertThat(lessons.findById(id).orElseThrow().status()).isEqualTo(LessonStatus.READY);
    }
    double total = (System.nanoTime() - start) / 1e9;
    double first = (firstSegmentAt.get() - start) / 1e9;

    // "Survives a restart": a fresh connection finds everything.
    try (Database db = Database.open(dbFile, Clock.systemUTC())) {
      var lesson = new SqliteLessonRepository(db).findById(lessonId).orElseThrow();
      List<Segment> stored = new SqliteSegmentRepository(db).findByLesson(lessonId);
      System.out.printf(
          "audio %.0f s · %d segments · first text after %.1f s · total %.1f s · RTF %.2f%n",
          lesson.durationMs() / 1000.0,
          stored.size(),
          first,
          total,
          total / (lesson.durationMs() / 1000.0));
      assertThat(stored).hasSizeGreaterThan(10);
      assertThat(first).as("text shows up while it runs").isLessThan(total / 2);
      assertThat(lesson.detectedLanguage()).isEqualTo("es");
    }
  }
}
