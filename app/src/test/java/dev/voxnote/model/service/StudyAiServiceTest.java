package dev.voxnote.model.service;

import static dev.voxnote.model.engine.FakeEngineProcess.event;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.FakeEngineProcess;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteStudyRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.testing.Wait;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The SUMMARIZE job against a scripted voxnote-llm (ROADMAP §9.3). */
class StudyAiServiceTest {

  private static final Duration WAIT = Duration.ofSeconds(10);

  @TempDir Path dir;

  private Database db;
  private SqliteLessonRepository lessons;
  private SqliteSegmentRepository segments;
  private SqliteStudyRepository study;
  private JobQueue queue;
  private EngineSupervisor sup;
  private LlmClient llm;
  private StudyAiService service;
  private FakeEngineProcess engine;
  private long lesson;
  private final AtomicBoolean installed = new AtomicBoolean(true);
  private final AtomicInteger speechReleased = new AtomicInteger();
  private final List<String> events = new CopyOnWriteArrayList<>();

  /** What the fake engine answers to each generate: by prompt kind, in order. */
  private Function<ObjectNode, List<String>> generate = this::goodAnswer;

  @BeforeEach
  void open() {
    db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    study = new SqliteStudyRepository(db);
    queue = new JobQueue(new SqliteJobRepository(db));
    long subject = new SqliteSubjectRepository(db).create("Bases de datos", "#F59E0B").id();
    lesson = lessons.create(new NewLesson(subject, "Clase 12", "/x.mp4", "es")).id();
    for (int i = 0; i < 30; i++) { // 30 paragraphs a minute apart: 3 blocks of 10 minutes
      segments.insert(Segment.of(lesson, i, i * 60_000L, i * 60_000L + 30_000, "Párrafo " + i));
    }
    lessons.updateStatus(lesson, LessonStatus.READY);
    engine =
        new FakeEngineProcess(
                Map.of(
                    "hello",
                    c ->
                        List.of(
                            event(
                                c,
                                "ready",
                                "{\"version\":\"0.1.0\",\"engine\":\"llm\",\"backends\":[\"CPU\"]}")),
                    "ping",
                    c -> List.of(event(c, "pong")),
                    "load_model",
                    c ->
                        c.path("device").asText().equals("VULKAN")
                            ? List.of(FakeEngineProcess.error(c, "DEVICE_UNAVAILABLE", "sin GPU"))
                            : List.of(
                                event(
                                    c,
                                    "model_loaded",
                                    "{\"device\":\"CPU\",\"device_name\":\"Test CPU\"}"))))
            .on("generate", c -> generate.apply(c));
    sup =
        new EngineSupervisor(
            "voxnote-llm", () -> engine, Duration.ofSeconds(2), Duration.ofSeconds(30), s -> {});
    llm = new LlmClient(sup, Duration.ofSeconds(60));
    StudyEvents studyEvents =
        new StudyEvents() {
          @Override
          public void onStudyQueued(long id) {
            events.add("queued");
          }

          @Override
          public void onStudyReady(long id, Summary s, List<QuizItem> quiz) {
            events.add("ready:" + s.points().size() + ":" + quiz.size());
          }

          @Override
          public void onStudyFailed(long id, String message) {
            events.add("failed:" + message);
          }
        };
    service =
        new StudyAiService(
            lessons,
            segments,
            study,
            queue,
            llm,
            () ->
                installed.get()
                    ? Optional.of(
                        new LlmSettings(
                            "qwen-test",
                            Path.of("q.gguf"),
                            List.of(Device.VULKAN, Device.CPU),
                            0,
                            4096))
                    : Optional.empty(),
            speechReleased::incrementAndGet,
            LessonEvents.NONE,
            studyEvents);
    queue.register(JobKind.SUMMARIZE, service);
    queue.start();
  }

  @AfterEach
  void close() {
    queue.close();
    llm.close();
    sup.close();
    db.close();
  }

  private List<String> goodAnswer(ObjectNode c) {
    String prompt = c.path("prompt").asText();
    String json;
    if (prompt.contains("Extrae de este fragmento")) {
      int t =
          prompt.contains("[t=600000]") ? 600_000 : prompt.contains("[t=1200000]") ? 1_200_000 : 0;
      json =
          "{\"points\":[{\"text\":\"Idea en "
              + t
              + "\",\"at_ms\":"
              + (t + 61_234)
              + "}],\"terms\":[{\"term\":\"1FN\",\"at_ms\":"
              + t
              + "}],\"homework\":[]}";
    } else if (prompt.contains("Escribe el resumen final")) {
      json =
          "{\"points\":[{\"text\":\"Uno\",\"at_ms\":61234},{\"text\":\"Dos\",\"at_ms\":661234},"
              + "{\"text\":\"Tres\",\"at_ms\":1261234},{\"text\":\"Cuatro\",\"at_ms\":9999999}],"
              + "\"terms\":[{\"term\":\"1FN\",\"definition\":\"Primera forma normal\",\"at_ms\":0}],"
              + "\"homework\":[{\"text\":\"Ejercicios\",\"at_ms\":1500000}]}";
    } else {
      json =
          "{\"items\":[{\"question\":\"¿Qué es 1FN?\",\"answer\":\"Primera forma\",\"at_ms\":61234},"
              + "{\"question\":\"¿Qué es 2FN?\",\"answer\":\"Segunda\",\"at_ms\":661234},"
              + "{\"question\":\"¿Qué es 3FN?\",\"answer\":\"Tercera\",\"at_ms\":1261234}]}";
    }
    return List.of(
        event(c, "done", "{\"json\":" + json + ",\"tokens\":40,\"prompt_tokens\":300,\"ms\":5}"));
  }

  private List<ObjectNode> generates() {
    return engine.received().stream()
        .filter(c -> c.path("cmd").asText().equals("generate"))
        .toList();
  }

  @Test
  void extractsEachBlockThenSummarisesThenWritesTheQuiz() {
    service.generate(lesson);
    Wait.until(WAIT, () -> events.stream().anyMatch(e -> e.startsWith("ready")));
    Wait.until(WAIT, () -> lessons.findById(lesson).orElseThrow().status() == LessonStatus.READY);

    assertThat(events).containsExactly("queued", "ready:4:3");
    assertThat(generates()).hasSize(3 + 2); // 3 blocks, summary, quiz
    assertThat(generates().getFirst().path("json_schema").toString()).doesNotContain("$ref");
    assertThat(generates().getFirst().path("temperature").asDouble()).isEqualTo(0.2);
    assertThat(speechReleased).hasValue(1); // Whisper is freed before the LLM loads

    // Fell back from the GPU to the CPU.
    List<ObjectNode> loads =
        engine.received().stream()
            .filter(c -> c.path("cmd").asText().equals("load_model"))
            .toList();
    assertThat(loads).extracting(c -> c.path("device").asText()).containsExactly("VULKAN", "CPU");
    assertThat(loads.getLast().at("/options/context_tokens").asInt()).isEqualTo(4096);

    Summary s = service.summaryOf(lesson).orElseThrow();
    // Every minute is the start of a real paragraph, even the invented 9999999.
    assertThat(s.points())
        .extracting(Summary.TimedText::atMs)
        .containsExactly(60_000L, 660_000L, 1_260_000L, 1_740_000L);
    assertThat(s.homework().getFirst().atMs()).isEqualTo(1_500_000);
    assertThat(study.findSummary(lesson).orElseThrow().promptVersion())
        .isEqualTo("extract.v1+summary.v1+quiz.v1");
    assertThat(study.findSummary(lesson).orElseThrow().modelId()).isEqualTo("qwen-test");
    assertThat(study.findQuiz(lesson))
        .extracting(QuizItem::atMs)
        .containsExactly(60_000L, 660_000L, 1_260_000L);
  }

  @Test
  void invalidOutputIsRetriedOnceAtTemperatureZero() {
    AtomicInteger summaryCalls = new AtomicInteger();
    generate =
        c -> {
          if (c.path("prompt").asText().contains("Escribe el resumen final")
              && summaryCalls.getAndIncrement() == 0) {
            return List.of(
                event(
                    c,
                    "done",
                    "{\"json\":{\"points\":[{\"text\":\"Solo uno\",\"at_ms\":0}],\"terms\":[],"
                        + "\"homework\":[]},\"tokens\":5,\"prompt_tokens\":9,\"ms\":1}"));
          }
          return goodAnswer(c);
        };
    service.generate(lesson);
    Wait.until(WAIT, () -> events.stream().anyMatch(e -> e.startsWith("ready")));

    List<ObjectNode> summaries =
        generates().stream()
            .filter(c -> c.path("prompt").asText().contains("Escribe el resumen final"))
            .toList();
    assertThat(summaries)
        .extracting(c -> c.path("temperature").asDouble())
        .containsExactly(0.2, 0.0);
  }

  @Test
  void aSecondFailureIsReportedAndTheLessonStaysUsable() {
    generate =
        c ->
            c.path("prompt").asText().contains("tipo tarjeta")
                ? List.of(FakeEngineProcess.error(c, "INTERNAL", "salida rota"))
                : goodAnswer(c);
    service.generate(lesson);
    Wait.until(WAIT, () -> events.stream().anyMatch(e -> e.startsWith("failed")));
    Wait.until(WAIT, () -> lessons.findById(lesson).orElseThrow().status() == LessonStatus.READY);

    assertThat(events.getLast()).isEqualTo("failed:No se pudo generar el resumen.");
    assertThat(study.findSummary(lesson)).isEmpty(); // nothing half-stored
    assertThat(segments.findByLesson(lesson)).hasSize(30);
  }

  @Test
  void cancellingStopsTheGenerationAndKeepsTheLessonReady() {
    List<ObjectNode> held = new ArrayList<>();
    generate =
        c -> {
          synchronized (held) {
            held.add(c);
          }
          return List.of(); // hangs until cancelled
        };
    engine.on(
        "cancel",
        c -> {
          String t = c.path("target_id").asText();
          return List.of(
              "{\"v\":1,\"id\":\"" + t + "\",\"event\":\"canceled\",\"target_id\":\"" + t + "\"}");
        });
    service.generate(lesson);
    Wait.until(WAIT, () -> !generates().isEmpty());
    assertThat(service.cancel(lesson)).isTrue();
    Wait.until(WAIT, () -> events.stream().anyMatch(e -> e.startsWith("failed")));
    Wait.until(WAIT, () -> lessons.findById(lesson).orElseThrow().status() == LessonStatus.READY);
    assertThat(events.getLast()).isEqualTo("failed:Se canceló el resumen.");
    assertThat(engine.received()).anyMatch(c -> c.path("cmd").asText().equals("cancel"));
  }

  @Test
  void transcriptionHandsOverOnlyWhenTheModelIsInstalled() {
    installed.set(false);
    assertThat(service.queueAfterTranscription(lesson)).isFalse();
    assertThat(lessons.findById(lesson).orElseThrow().status()).isEqualTo(LessonStatus.READY);

    installed.set(true);
    assertThat(service.queueAfterTranscription(lesson)).isTrue();
    Wait.until(WAIT, () -> events.stream().anyMatch(e -> e.startsWith("ready")));
    Wait.until(WAIT, () -> lessons.findById(lesson).orElseThrow().status() == LessonStatus.READY);
  }

  @Test
  void theEngineIsStoppedWhenIdle() throws Exception {
    LlmClient quick = new LlmClient(sup, Duration.ofMillis(50));
    quick.load(Path.of("q.gguf"), List.of(Device.CPU), 0, 2048);
    assertThat(sup.status()).isEqualTo(EngineSupervisor.Status.READY);
    quick.releaseLater();
    Wait.until(WAIT, () -> sup.status() == EngineSupervisor.Status.STOPPED);
    quick.close();
  }
}
