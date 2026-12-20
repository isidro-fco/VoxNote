package dev.voxnote.model.service;

import static dev.voxnote.model.engine.FakeEngineProcess.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.FakeEngineProcess;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Import → prepare (real ffmpeg) → transcribe (simulated engine) → SQLite. */
class TranscriptionFlowTest {

  @TempDir Path dir;

  private final List<AutoCloseable> open = new ArrayList<>();
  private final List<Segment> live = new CopyOnWriteArrayList<>();

  private final class App {
    final Database db;
    final SqliteLessonRepository lessons;
    final SqliteSegmentRepository segments;
    final SqliteJobRepository jobs;
    final JobQueue queue;
    final ImportService imports;
    final TranscriptionService transcription;
    final Subject subject;

    App(FakeEngineProcess engine) {
      db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
      lessons = new SqliteLessonRepository(db);
      segments = new SqliteSegmentRepository(db);
      jobs = new SqliteJobRepository(db);
      queue = new JobQueue(jobs);
      AppPaths paths = new AppPaths(dir.resolve("data"));
      FfmpegService ffmpeg = new FfmpegService(FfmpegService.locate(null).orElseThrow());
      LessonEvents events =
          new LessonEvents() {
            @Override
            public void onSegment(Segment segment) {
              live.add(segment);
            }
          };
      EngineSupervisor sup =
          new EngineSupervisor(
              "voxnote-asr", () -> engine, Duration.ofSeconds(2), Duration.ofSeconds(30), s -> {});
      imports = new ImportService(lessons, queue, ffmpeg, paths, events);
      AsrSettings settings =
          new AsrSettings("whisper-test", Path.of("m.bin"), List.of(Device.CPU), 2, null, 1);
      transcription =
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
      subject = new SubjectService(new SqliteSubjectRepository(db)).findOrCreate("Bases de datos");
      open.add(db);
      open.add(sup);
      open.add(queue);
    }

    void close() throws Exception {
      queue.close();
      db.close();
    }
  }

  @AfterEach
  void closeAll() {
    for (AutoCloseable c : open.reversed()) {
      try {
        c.close();
      } catch (Exception ignored) {
        // already closed
      }
    }
  }

  private Path sampleAudio(String name) throws Exception {
    Path ffmpeg = FfmpegService.locate(null).orElse(null);
    assumeTrue(ffmpeg != null, "ffmpeg not installed");
    Path out = dir.resolve(name);
    Process p =
        new ProcessBuilder(
                ffmpeg.toString(),
                "-loglevel",
                "error",
                "-y",
                "-f",
                "lavfi",
                "-i",
                "sine=frequency=300:duration=2",
                out.toString())
            .start();
    assertThat(p.waitFor()).isZero();
    return out;
  }

  private static FakeEngineProcess engine(FakeEngineProcess.Script transcribe) {
    return new FakeEngineProcess(
            Map.of(
                "hello",
                    c ->
                        List.of(
                            event(
                                c,
                                "ready",
                                "{\"version\":\"0.1.0\",\"engine\":\"asr\",\"backends\":[\"CPU\"]}")),
                "ping", c -> List.of(event(c, "pong")),
                "load_model",
                    c ->
                        List.of(
                            event(
                                c,
                                "model_loaded",
                                "{\"device\":\"CPU\",\"device_name\":\"CPU\"}"))))
        .on("transcribe", transcribe)
        .on(
            "cancel",
            c -> {
              String t = c.path("target_id").asText();
              return List.of(
                  "{\"v\":1,\"id\":\""
                      + t
                      + "\",\"event\":\"canceled\",\"target_id\":\""
                      + t
                      + "\"}");
            });
  }

  private static String segment(
      com.fasterxml.jackson.databind.node.ObjectNode c, int idx, String text) {
    return event(
        c,
        "segment",
        "{\"idx\":"
            + idx
            + ",\"start_ms\":"
            + idx * 1000
            + ",\"end_ms\":"
            + (idx + 1) * 1000
            + ",\"text\":\""
            + text
            + "\"}");
  }

  @Test
  void importingAFileTranscribesItAndSavesTheSegments() throws Exception {
    Path audio = sampleAudio("clase_01-normalizacion.mp3");
    App app =
        new App(
            engine(c -> {
              assertThat(Path.of(c.path("wav_path").asText())).exists();
              assertThat(c.path("language").asText()).isEqualTo("es");
              return List.of(
                  segment(c, 0, "Hoy vemos normalización."),
                  event(c, "progress", "{\"ratio\":0.5}"),
                  segment(c, 1, "La primera forma normal."),
                  event(c, "done", "{\"segments\":2,\"detected_language\":\"es\",\"rtf\":0.1}"));
            }));
    app.queue.start();

    ImportService.Result result =
        app.imports.importFiles(
            List.of(audio, dir.resolve("notas.pdf")),
            app.subject.id(),
            new ImportService.Options("es"));
    assertThat(result.queued()).hasSize(1);
    assertThat(result.skipped()).hasSize(1);
    long id = result.queued().getFirst().id();

    Wait.until(
        Duration.ofSeconds(20),
        () -> app.lessons.findById(id).orElseThrow().status() == LessonStatus.READY);
    Lesson lesson = app.lessons.findById(id).orElseThrow();
    assertThat(lesson.title()).isEqualTo("clase 01-normalizacion");
    assertThat(lesson.durationMs()).isBetween(1900L, 2100L);
    assertThat(Path.of(lesson.audioPath())).exists();
    assertThat(lesson.detectedLanguage()).isEqualTo("es");
    assertThat(lesson.modelId()).isEqualTo("whisper-test");
    assertThat(app.segments.findByLesson(id))
        .extracting(Segment::text)
        .containsExactly("Hoy vemos normalización.", "La primera forma normal.");
    assertThat(live).hasSize(2);
    assertThat(app.imports.wavFor(id)).doesNotExist();
    assertThat(app.jobs.findByLesson(id)).extracting(j -> j.status()).containsOnly(JobStatus.DONE);
  }

  @Test
  void cancellingKeepsTheSegmentsObtained() throws Exception {
    Path audio = sampleAudio("clase.wav");
    CountDownLatch started = new CountDownLatch(1);
    FakeEngineProcess engine =
        engine(c -> {
          started.countDown();
          return List.of(segment(c, 0, "Primera parte.")); // then keeps working
        });
    App app = new App(engine);
    app.queue.start();
    long id =
        app.imports
            .importFiles(List.of(audio), app.subject.id(), new ImportService.Options(null))
            .queued()
            .getFirst()
            .id();

    assertThat(started.await(20, TimeUnit.SECONDS)).isTrue();
    Wait.until(Duration.ofSeconds(5), () -> app.segments.countByLesson(id) == 1);
    app.transcription.cancel(app.queue.runningJobId());

    Wait.until(
        Duration.ofSeconds(5),
        () -> app.lessons.findById(id).orElseThrow().status() == LessonStatus.CANCELED);
    assertThat(app.segments.findByLesson(id))
        .extracting(Segment::text)
        .containsExactly("Primera parte.");
  }

  @Test
  void workInterruptedByAClosedAppStartsOverOnTheNextRun() throws Exception {
    Path audio = sampleAudio("clase.ogg");
    CountDownLatch started = new CountDownLatch(1);
    App first =
        new App(
            engine(c -> {
              started.countDown();
              return List.of(segment(c, 0, "Parcial."));
            }));
    first.queue.start();
    long id =
        first
            .imports
            .importFiles(List.of(audio), first.subject.id(), new ImportService.Options("es"))
            .queued()
            .getFirst()
            .id();
    assertThat(started.await(20, TimeUnit.SECONDS)).isTrue();
    Wait.until(Duration.ofSeconds(5), () -> first.segments.countByLesson(id) == 1);
    first.queue.close();
    // Closing the app is not a cancel: the work waits for the next start.
    assertThat(first.jobs.findByLesson(id))
        .filteredOn(j -> j.kind() == JobKind.TRANSCRIBE)
        .extracting(j -> j.status())
        .containsExactly(JobStatus.QUEUED);
    assertThat(first.lessons.findById(id).orElseThrow().status()).isEqualTo(LessonStatus.QUEUED);
    first.close();

    App second =
        new App(
            engine(c ->
                List.of(
                    segment(c, 0, "Completo uno."),
                    segment(c, 1, "Completo dos."),
                    event(
                        c, "done", "{\"segments\":2,\"detected_language\":\"es\",\"rtf\":0.1}"))));
    assertThat(second.queue.start()).extracting(j -> j.kind()).containsExactly(JobKind.TRANSCRIBE);
    Wait.until(
        Duration.ofSeconds(20),
        () -> second.lessons.findById(id).orElseThrow().status() == LessonStatus.READY);
    assertThat(second.segments.findByLesson(id))
        .extracting(Segment::text)
        .containsExactly("Completo uno.", "Completo dos.");
  }

  @Test
  void cancellingAQueuedLessonMarksItCanceled() throws Exception {
    Path audio = sampleAudio("clase.flac");
    App app = new App(engine(c -> List.of()));
    // Queue not started: the job waits.
    long id =
        app.imports
            .importFiles(List.of(audio), app.subject.id(), new ImportService.Options("es"))
            .queued()
            .getFirst()
            .id();
    long jobId = app.jobs.findByLesson(id).getFirst().id();
    assertThat(app.transcription.cancel(jobId)).isTrue();
    assertThat(app.lessons.findById(id).orElseThrow().status()).isEqualTo(LessonStatus.CANCELED);
    assertThat(app.jobs.findById(jobId).orElseThrow().status()).isEqualTo(JobStatus.CANCELED);
  }
}
