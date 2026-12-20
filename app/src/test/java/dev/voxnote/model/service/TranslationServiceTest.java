package dev.voxnote.model.service;

import static dev.voxnote.model.engine.FakeEngineProcess.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.FakeEngineProcess;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.repository.sqlite.SqliteTranslationRepository;
import dev.voxnote.testing.Wait;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The TRANSLATE job against a scripted voxnote-llm (ADR-020). */
class TranslationServiceTest {

  private static final Duration WAIT = Duration.ofSeconds(10);
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Pattern LINE = Pattern.compile("^\\[(\\d+)] (.*)$", Pattern.MULTILINE);

  @TempDir Path dir;

  private Database db;
  private SqliteLessonRepository lessons;
  private SqliteSegmentRepository segments;
  private SqliteTranslationRepository translations;
  private JobQueue queue;
  private EngineSupervisor sup;
  private LlmClient llm;
  private TranslationService service;
  private FakeEngineProcess engine;
  private long subject;
  private long lesson;
  private final AtomicBoolean installed = new AtomicBoolean(true);
  private final AtomicInteger speechReleased = new AtomicInteger();
  private final List<String> events = new CopyOnWriteArrayList<>();
  private Function<ObjectNode, List<String>> generate = this::translateAll;

  @BeforeEach
  void open() {
    db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    translations = new SqliteTranslationRepository(db);
    queue = new JobQueue(new SqliteJobRepository(db));
    subject = new SqliteSubjectRepository(db).create("Inglés", "#34D399").id();
    lesson = englishLesson(30);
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
                        List.of(
                            event(
                                c,
                                "model_loaded",
                                "{\"device\":\"CPU\",\"device_name\":\"Test CPU\"}"))))
            .on("generate", c -> generate.apply(c));
    sup =
        new EngineSupervisor(
            "voxnote-llm", () -> engine, Duration.ofSeconds(2), Duration.ofSeconds(30), s -> {});
    llm = new LlmClient(sup, Duration.ofSeconds(60));
    TranslationEvents listener =
        new TranslationEvents() {
          @Override
          public void onTranslationQueued(long id) {
            events.add("queued");
          }

          @Override
          public void onTranslationDone(long id, int missing, String message) {
            events.add("done:" + missing);
          }

          @Override
          public void onTranslationFailed(long id, String message) {
            events.add("failed:" + message);
          }
        };
    service =
        new TranslationService(
            lessons,
            segments,
            translations,
            queue,
            llm,
            () ->
                installed.get()
                    ? Optional.of(
                        new LlmSettings(
                            "qwen-test", Path.of("q.gguf"), List.of(Device.CPU), 0, 4096))
                    : Optional.empty(),
            speechReleased::incrementAndGet,
            listener);
    queue.register(JobKind.TRANSLATE, service);
    queue.start();
  }

  @AfterEach
  void close() {
    queue.close();
    llm.close();
    sup.close();
    db.close();
  }

  /** A transcribed English lesson with {@code count} paragraphs of about 100 characters. */
  private long englishLesson(int count) {
    long id = lessons.create(new NewLesson(subject, "Lecture 3", "/x.mp4", "en")).id();
    for (int i = 0; i < count; i++) {
      segments.insert(
          Segment.of(
              id,
              i,
              i * 10_000L,
              i * 10_000L + 9_000,
              "Paragraph "
                  + i
                  + " talks about databases and how normal forms avoid repeated data."));
    }
    lessons.updateStatus(id, LessonStatus.READY);
    return id;
  }

  /** Answers with "ES <source>" for every numbered line of the prompt. */
  private List<String> translateAll(ObjectNode c) {
    return answer(c, n -> true);
  }

  private List<String> answer(ObjectNode c, java.util.function.Predicate<String> keep) {
    ObjectNode json = JSON.createObjectNode();
    ArrayNode items = json.putArray("items");
    Matcher m = LINE.matcher(c.path("prompt").asText());
    while (m.find()) {
      if (keep.test(m.group(2))) {
        items.addObject().put("n", Integer.parseInt(m.group(1))).put("text", "ES " + m.group(2));
      }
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
  void translatesEveryParagraphInNumberedBatches() {
    service.translate(lesson, false);
    Wait.until(WAIT, () -> events.contains("done:0"));

    assertThat(events).containsExactly("queued", "done:0");
    assertThat(speechReleased).hasValue(1);
    List<ObjectNode> calls = generates();
    assertThat(calls).hasSize(2); // 30 × ~90 characters in batches of at most 1,600
    ObjectNode schema = (ObjectNode) calls.getFirst().path("json_schema");
    int first = schema.at("/properties/items/minItems").asInt();
    assertThat(schema.at("/properties/items/maxItems").asInt()).isEqualTo(first);
    assertThat(calls.getFirst().path("prompt").asText()).contains("clase en inglés");

    Map<Long, String> texts = translations.findTexts(lesson);
    List<Segment> all = segments.findByLesson(lesson);
    assertThat(texts).hasSize(30);
    assertThat(texts.get(all.get(7).id())).isEqualTo("ES " + all.get(7).text());
    assertThat(translations.find(lesson).orElseThrow().promptVersion()).isEqualTo("translate.v1");
    assertThat(translations.find(lesson).orElseThrow().sourceLanguage()).isEqualTo("en");
    assertThat(lessons.findById(lesson).orElseThrow().status()).isEqualTo(LessonStatus.READY);
  }

  @Test
  void aBrokenBatchFallsBackToSingleParagraphsAndMissingOnesCanBeRetried() {
    // Paragraph 4 never comes back: the batch is retried, then split; only paragraph 4 is missing.
    generate = c -> answer(c, text -> !text.startsWith("Paragraph 4 "));
    service.translate(lesson, false);
    Wait.until(WAIT, () -> events.contains("done:1"));
    Segment fourth = segments.findByLesson(lesson).get(4);
    assertThat(service.untranslated(lesson)).containsExactly(fourth.id());
    List<ObjectNode> firstBatch =
        generates().stream()
            .filter(c -> c.path("prompt").asText().contains("[1] Paragraph 0 "))
            .filter(c -> c.path("prompt").asText().contains("[2] Paragraph 1 "))
            .toList();
    assertThat(firstBatch)
        .extracting(c -> c.path("temperature").asDouble())
        .containsExactly(0.2, 0.0);

    int before = generates().size();
    generate = this::translateAll;
    service.translate(lesson, false); // "Traducir lo que falta"
    Wait.until(WAIT, () -> events.contains("done:0"));
    assertThat(generates()).hasSize(before + 1);
    assertThat(generates().getLast().path("prompt").asText())
        .contains("[1] Paragraph 4 ")
        .doesNotContain("[2]");
    assertThat(service.untranslated(lesson)).isEmpty();

    // A corrected paragraph is the only one translated again.
    segments.updateText(fourth.id(), "Paragraph 4 was corrected by hand.");
    assertThat(service.untranslated(lesson)).containsExactly(fourth.id());
  }

  @Test
  void refusesWhatCannotBeTranslated() {
    long spanish = lessons.create(new NewLesson(subject, "Clase", "/y.mp4", "es")).id();
    segments.insert(Segment.of(spanish, 0, 0, 1000, "Hola"));
    lessons.updateStatus(spanish, LessonStatus.READY);
    assertThatThrownBy(() -> service.translate(spanish, false))
        .hasMessage("La clase ya está en español.");

    installed.set(false);
    assertThatThrownBy(() -> service.translate(lesson, false))
        .hasMessageContaining("Descarga el modelo de IA de estudio");
  }

  @Test
  void queuesAfterTheTranscriptionOnlyWhenAskedAtImport() {
    service.queueAfterTranscription(lesson); // imported without "traducir"
    long asked =
        lessons.create(new NewLesson(subject, "Lecture 4", "/z.mp4", null, null, "es")).id();
    segments.insert(Segment.of(asked, 0, 0, 1000, "Hello everyone"));
    lessons.updateTranscription(asked, "whisper-small", Device.CPU, "en");
    lessons.updateStatus(asked, LessonStatus.READY);
    service.queueAfterTranscription(asked);
    Wait.until(WAIT, () -> events.contains("done:0"));
    assertThat(translations.findTexts(lesson)).isEmpty();
    assertThat(translations.findTexts(asked).values()).containsExactly("ES Hello everyone");
  }
}
