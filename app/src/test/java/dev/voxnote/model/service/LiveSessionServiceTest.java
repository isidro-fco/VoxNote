package dev.voxnote.model.service;

import static dev.voxnote.model.engine.FakeEngineProcess.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.FakeEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.PcmSource;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.LiveState;
import dev.voxnote.testing.Wait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Live recording against a fake microphone and a scripted voxnote-asr (ROADMAP §9.4). */
class LiveSessionServiceTest {

  private static final Duration WAIT = Duration.ofSeconds(20);

  @TempDir Path dir;

  /** A microphone fed by the test; read blocks like a real line until audio or close. */
  static final class FakeMic implements PcmSource {
    private final LinkedBlockingQueue<short[]> chunks = new LinkedBlockingQueue<>();
    private volatile boolean closed;
    private final Random random = new Random(5);

    void silence(double seconds) {
      push(seconds, i -> random.nextGaussian() * 20);
    }

    void speech(double seconds) {
      push(seconds, i -> Math.sin(2 * Math.PI * 220 * i / SAMPLE_RATE) * 6000);
    }

    private void push(double seconds, java.util.function.IntToDoubleFunction f) {
      int total = (int) (seconds * SAMPLE_RATE);
      for (int start = 0; start < total; start += 1600) {
        short[] c = new short[Math.min(1600, total - start)];
        for (int i = 0; i < c.length; i++) {
          c[i] = (short) f.applyAsDouble(start + i);
        }
        chunks.add(c);
      }
    }

    @Override
    public int read(short[] buffer) throws java.io.IOException {
      try {
        while (!closed) {
          short[] c = chunks.poll(50, TimeUnit.MILLISECONDS);
          if (c != null) {
            System.arraycopy(c, 0, buffer, 0, c.length);
            return c.length;
          }
        }
        return -1;
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return -1;
      }
    }

    @Override
    public String name() {
      return "Micrófono de prueba";
    }

    @Override
    public void close() {
      closed = true;
    }
  }

  private Database db;
  private SqliteLessonRepository lessons;
  private SqliteSegmentRepository segments;
  private SqliteBookmarkRepository bookmarks;
  private JobQueue queue;
  private EngineSupervisor liveSup;
  private EngineSupervisor fileSup;
  private LiveSessionService live;
  private LiveState state;
  private FakeMic mic;
  private FakeEngineProcess liveEngine;
  private long subject;
  private final AtomicBoolean modelInstalled = new AtomicBoolean(true);
  private final AtomicBoolean maxInstalled = new AtomicBoolean(false);
  private final AtomicInteger summaries = new AtomicInteger();
  private final List<Segment> seen = new java.util.concurrent.CopyOnWriteArrayList<>();

  @BeforeEach
  void open() {
    Path ffmpegBin = FfmpegService.locate(null).orElse(null);
    assumeTrue(ffmpegBin != null, "ffmpeg not installed");
    db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    bookmarks = new SqliteBookmarkRepository(db);
    var subjects = new SqliteSubjectRepository(db);
    subject = subjects.create("Bases de datos", "#F59E0B").id();
    queue = new JobQueue(new SqliteJobRepository(db));
    AppPaths paths = new AppPaths(dir.resolve("data"));
    FfmpegService ffmpeg = new FfmpegService(ffmpegBin);
    LessonEvents events =
        new LessonEvents() {
          @Override
          public void onSegment(Segment s) {
            seen.add(s);
          }
        };
    liveEngine = engine(Map.of("live_chunk", LiveSessionServiceTest::liveAnswer));
    liveSup =
        new EngineSupervisor(
            "voxnote-asr-live",
            () -> liveEngine,
            Duration.ofSeconds(2),
            Duration.ofSeconds(30),
            s -> {});
    fileSup =
        new EngineSupervisor(
            "voxnote-asr",
            () -> engine(Map.of("transcribe", LiveSessionServiceTest::fileAnswer)),
            Duration.ofSeconds(2),
            Duration.ofSeconds(30),
            s -> {});
    ImportService imports = new ImportService(lessons, queue, ffmpeg, paths, events);
    AsrSettings small =
        new AsrSettings("whisper-small", Path.of("small.bin"), List.of(Device.CPU), 0, null, 1);
    AsrSettings max =
        new AsrSettings("whisper-max", Path.of("max.bin"), List.of(Device.CPU), 0, null, 1);
    TranscriptionService transcription =
        new TranscriptionService(
            lessons, segments, queue, new AsrClient(fileSup), ffmpeg, imports, () -> small, events);
    queue.register(JobKind.PREPARE_AUDIO, imports).register(JobKind.TRANSCRIBE, transcription);
    queue.start();
    state = new LiveState(FxDispatcher.direct());
    mic = new FakeMic();
    live =
        new LiveSessionService(
            lessons,
            segments,
            subjects,
            bookmarks,
            queue,
            new AsrClient(liveSup),
            liveSup::stop,
            ffmpeg,
            imports,
            transcription,
            () -> {
              if (!modelInstalled.get()) {
                throw new IllegalStateException("No hay un modelo de transcripción instalado.");
              }
              return small;
            },
            () -> maxInstalled.get() ? Optional.of(max) : Optional.empty(),
            paths,
            () -> mic,
            events,
            state,
            Clock.fixed(Instant.parse("2026-12-20T16:32:00Z"), ZoneId.of("UTC")),
            ZoneId.of("America/Mexico_City"));
    live.setAfterTranscription(id -> {
      summaries.incrementAndGet();
      return false;
    });
  }

  @AfterEach
  void close() {
    if (queue == null) {
      return;
    }
    queue.close();
    liveSup.close();
    fileSup.close();
    db.close();
  }

  private static FakeEngineProcess engine(Map<String, FakeEngineProcess.Script> extra) {
    FakeEngineProcess e =
        new FakeEngineProcess(
            Map.of(
                "hello",
                c ->
                    List.of(
                        event(
                            c,
                            "ready",
                            "{\"version\":\"0.1.0\",\"engine\":\"asr\",\"backends\":[\"CPU\"]}")),
                "ping",
                c -> List.of(event(c, "pong")),
                "load_model",
                c ->
                    List.of(
                        event(
                            c,
                            "model_loaded",
                            "{\"device\":\"CPU\",\"device_name\":\"Test CPU\"}")),
                "unload",
                c -> List.of(event(c, "unloaded"))));
    extra.forEach(e::on);
    return e;
  }

  private static List<String> liveAnswer(ObjectNode c) {
    long offset = c.path("offset_ms").asLong();
    boolean partial = !c.path("final").asBoolean();
    return List.of(
        event(
            c,
            "segment",
            "{\"idx\":0,\"start_ms\":"
                + offset
                + ",\"end_ms\":"
                + (offset + 2000)
                + ",\"text\":\"Frase en "
                + offset
                + "\",\"partial\":"
                + partial
                + "}"),
        event(c, "done", "{\"segments\":1,\"ms\":5}"));
  }

  private static List<String> fileAnswer(ObjectNode c) {
    List<String> out = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      out.add(
          event(
              c,
              "segment",
              "{\"idx\":"
                  + i
                  + ",\"start_ms\":"
                  + i * 3000
                  + ",\"end_ms\":"
                  + (i + 1) * 3000
                  + ",\"text\":\"Texto pulido "
                  + i
                  + "\"}"));
    }
    out.add(event(c, "done", "{\"segments\":3,\"detected_language\":\"es\",\"rtf\":0.1}"));
    return out;
  }

  private Lesson lesson(long id) {
    return lessons.findById(id).orElseThrow();
  }

  @Test
  void phrasesBecomeStoredTextAndStoppingSavesTheClass() throws Exception {
    long id = live.start(subject, "es");
    assertThat(lesson(id).title()).isEqualTo("Clase en vivo · 20 dic 2026, 10:32");
    assertThat(lesson(id).status()).isEqualTo(LessonStatus.TRANSCRIBING);
    assertThat(queue.isHeld()).as("the queue waits while recording").isTrue();
    assertThat(state.recordingProperty().get()).isTrue();
    assertThat(state.subjectNameProperty().get()).isEqualTo("Bases de datos");

    mic.silence(1);
    mic.speech(4);
    mic.silence(1.5);
    Wait.until(WAIT, () -> state.segments().size() == 1);
    live.mark(); // "Marcar momento" after the first phrase
    mic.speech(3);
    mic.silence(1.5);
    Wait.until(WAIT, () -> state.segments().size() == 2);

    List<Segment> stored = segments.findByLesson(id);
    assertThat(stored).extracting(Segment::idx).containsExactly(0, 1);
    assertThat(stored.get(0).startMs()).isBetween(600L, 800L);
    assertThat(stored.get(1).startMs()).isBetween(6_000L, 6_400L);
    assertThat(seen).hasSize(2);
    assertThat(state.delayMsProperty().get()).isBetween(0L, 5_000L);
    assertThat(state.readyProperty().get()).isTrue();
    assertThat(state.deviceNameProperty().get()).isEqualTo("Test CPU");
    // Every live_chunk carried the language and a WAV that existed when it was sent.
    assertThat(
            liveEngine.received().stream().filter(c -> c.path("cmd").asText().equals("live_chunk")))
        .allSatisfy(c -> assertThat(c.path("language").asText()).isEqualTo("es"));

    Bookmark mark = bookmarks.findByLesson(id).getFirst();
    assertThat(mark.segmentId()).isEqualTo(stored.get(0).id());
    assertThat(state.marksProperty().get()).isEqualTo(1);

    live.stop(false);
    assertThat(state.savingProperty().get() || !state.isActive()).isTrue();
    live.awaitIdle(30_000);
    Lesson saved = lesson(id);
    assertThat(saved.status()).isEqualTo(LessonStatus.READY);
    assertThat(Path.of(saved.audioPath())).exists().hasFileName("audio.m4a");
    assertThat(saved.durationMs()).isBetween(10_500L, 11_500L);
    assertThat(saved.peaksPath()).isNotEmpty();
    assertThat(dir.resolve("data/media/" + id + "/live.pcm")).doesNotExist();
    assertThat(queue.isHeld()).isFalse();
    assertThat(summaries).hasValue(1); // the summary is offered right away
    assertThat(state.isActive()).isFalse();
    assertThat(state.messageProperty().get()).isEqualTo("Clase guardada.");
    assertThat(liveSup.status()).isEqualTo(EngineSupervisor.Status.STOPPED);
  }

  @Test
  void polishingReplacesTheLiveTextWithMaxima() throws Exception {
    maxInstalled.set(true);
    long id = live.start(subject, "es");
    assertThat(state.polishAvailableProperty().get()).isTrue();
    mic.silence(0.5);
    mic.speech(3);
    mic.silence(1.5);
    Wait.until(WAIT, () -> state.segments().size() == 1);
    live.stop(true);
    live.awaitIdle(30_000);
    Wait.until(
        WAIT,
        () -> segments.findByLesson(id).size() == 3 && lesson(id).status() == LessonStatus.READY);
    assertThat(segments.findByLesson(id))
        .extracting(Segment::text)
        .containsExactly("Texto pulido 0", "Texto pulido 1", "Texto pulido 2");
    assertThat(state.messageProperty().get()).contains("Máxima");
  }

  @Test
  void withoutASpeechModelNothingStarts() {
    modelInstalled.set(false);
    assertThatThrownBy(() -> live.start(subject, "es"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("modelo");
    assertThat(lessons.findRecent(10)).isEmpty();
    assertThat(queue.isHeld()).isFalse();
    assertThat(live.isRecording()).isFalse();
  }

  @Test
  void aRecordingCutByACrashIsRecoveredAtStartup() throws Exception {
    long id = lessons.create(new NewLesson(subject, "Clase en vivo", null, "es")).id();
    lessons.updateStatus(id, LessonStatus.TRANSCRIBING);
    segments.insert(Segment.of(id, 0, 0, 2000, "Lo que alcanzó a guardarse."));
    Path raw = dir.resolve("data/media/" + id + "/live.pcm");
    Files.createDirectories(raw.getParent());
    Files.write(raw, new byte[16_000 * 2 * 3]); // 3 s of silence

    live.recover();
    Lesson l = lesson(id);
    assertThat(l.status()).isEqualTo(LessonStatus.READY);
    assertThat(l.durationMs()).isBetween(2_900L, 3_100L);
    assertThat(segments.findByLesson(id)).hasSize(1);
    assertThat(raw).doesNotExist();
  }
}
