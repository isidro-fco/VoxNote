package dev.voxnote.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.engine.EngineException;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.jobs.JobContext;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.jobs.JobRunner;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.StudyRepository;
import dev.voxnote.model.study.GenerationMeter;
import dev.voxnote.model.study.LlmSchemas;
import dev.voxnote.model.study.Prompts;
import dev.voxnote.model.study.StudyParser;
import dev.voxnote.model.study.StudyParser.InvalidOutputException;
import dev.voxnote.model.study.SummaryJson;
import dev.voxnote.model.study.Timeline;
import dev.voxnote.model.study.TranscriptBlocks;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Summary and review with the local LLM (ROADMAP §9.3). Runs SUMMARIZE jobs:
 *
 * <ol>
 *   <li>Frees the speech model first: never Whisper and the LLM at once (§11.2).
 *   <li>Extraction: each ~10 minute block gives points, terms and homework.
 *   <li>Union: one summary of 4–8 points, then 3–10 review cards from it.
 *   <li>Every output is checked; a failure is retried once at temperature 0, then reported.
 *   <li>Every time is snapped to a real segment before it is stored.
 * </ol>
 *
 * A failure never blocks the lesson: it stays READY with its transcript.
 */
public final class StudyAiService implements JobRunner {

  private static final Logger LOG = LoggerFactory.getLogger(StudyAiService.class);
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final int EXTRACT_TOKENS = 1200;
  private static final int SUMMARY_TOKENS = 1600;
  private static final int QUIZ_TOKENS = 1600;
  private static final double TEMPERATURE = 0.2;

  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final StudyRepository study;
  private final JobQueue queue;
  private final LlmClient llm;
  private final Supplier<Optional<LlmSettings>> settings;
  private final Runnable releaseSpeechModel;
  private final LessonEvents lessonEvents;
  private final StudyEvents events;

  public StudyAiService(
      LessonRepository lessons,
      SegmentRepository segments,
      StudyRepository study,
      JobQueue queue,
      LlmClient llm,
      Supplier<Optional<LlmSettings>> settings,
      Runnable releaseSpeechModel,
      LessonEvents lessonEvents,
      StudyEvents events) {
    this.lessons = lessons;
    this.segments = segments;
    this.study = study;
    this.queue = queue;
    this.llm = llm;
    this.settings = settings;
    this.releaseSpeechModel = releaseSpeechModel;
    this.lessonEvents = lessonEvents;
    this.events = events;
    // A summary cancelled while still queued never runs: the lesson is usable as it is.
    queue.addListener(j -> {
      if (j.kind() == JobKind.SUMMARIZE
          && j.status() == JobStatus.CANCELED
          && j.lessonId() != null) {
        lessons
            .findById(j.lessonId())
            .filter(l -> l.status() == LessonStatus.SUMMARIZING)
            .ifPresent(l -> setStatus(l.id(), LessonStatus.READY));
        events.onStudyFailed(j.lessonId(), "Se canceló el resumen.");
      }
    });
  }

  /** Whether the study model is installed. */
  public boolean available() {
    return settings.get().isPresent();
  }

  /** Queues the summary and review of a transcribed lesson ("Generar resumen", "Reintentar"). */
  public Job generate(long lessonId) {
    Lesson lesson =
        lessons
            .findById(lessonId)
            .orElseThrow(() -> new IllegalArgumentException("No existe la clase"));
    if (lesson.status().isBusy()) {
      throw new IllegalStateException("La clase todavía está en proceso");
    }
    if (!available()) {
      throw new IllegalStateException(
          "Descarga el modelo de resumen en Configuración para generar resúmenes y repasos.");
    }
    setStatus(lessonId, LessonStatus.SUMMARIZING);
    events.onStudyQueued(lessonId);
    return queue.submit(lessonId, JobKind.SUMMARIZE);
  }

  /** Called when a transcription ends: queues the summary if the study model is installed. */
  public boolean queueAfterTranscription(long lessonId) {
    if (!available()) {
      return false;
    }
    setStatus(lessonId, LessonStatus.SUMMARIZING);
    events.onStudyQueued(lessonId);
    queue.submit(lessonId, JobKind.SUMMARIZE);
    return true;
  }

  public boolean cancel(long lessonId) {
    return queue.cancelLesson(lessonId);
  }

  @Override
  public void run(Job job, JobContext context) throws Exception {
    long lessonId = job.lessonId();
    Lesson lesson = lessons.findById(lessonId).orElse(null);
    if (lesson == null) {
      return;
    }
    try {
      LlmSettings s =
          settings
              .get()
              .orElseThrow(() ->
                  new IllegalStateException(
                      "Descarga el modelo de resumen en Configuración para generar resúmenes."));
      List<Segment> transcript = segments.findByLesson(lessonId);
      if (transcript.isEmpty()) {
        throw new IllegalStateException("La clase no tiene texto para resumir.");
      }
      setStatus(lessonId, LessonStatus.SUMMARIZING);
      List<String> blocks = TranscriptBlocks.split(transcript);
      int steps = blocks.size() + 2;
      progress(lessonId, context, 0, steps, "Preparando el modelo de resumen…");
      events.onStudyActivity(lessonId, "Cargando el modelo de IA en memoria", "");

      releaseSpeechModel.run();
      llm.load(s.model(), s.devices(), s.threads(), s.contextTokens());
      check(context);

      Timeline timeline = new Timeline(transcript);
      String title = lesson.title();
      ArrayNode extracts = JSON.createArrayNode();
      for (int i = 0; i < blocks.size(); i++) {
        progress(
            lessonId,
            context,
            i,
            steps,
            "Leyendo la clase (" + (i + 1) + " de " + blocks.size() + ")…");
        String prompt =
            Prompts.render(Prompts.EXTRACT, Map.of("title", title, "transcript", blocks.get(i)));
        Summary part =
            ask(
                context,
                new Step(
                    lessonId,
                    i,
                    steps,
                    "Leyendo la clase (" + (i + 1) + " de " + blocks.size() + ")…"),
                prompt,
                LlmSchemas.extract(),
                EXTRACT_TOKENS,
                json -> StudyParser.extract(json, timeline));
        extracts.add(SummaryJson.toJson(part));
      }

      progress(lessonId, context, blocks.size(), steps, "Escribiendo el resumen…");
      String summaryPrompt =
          Prompts.render(
              Prompts.SUMMARY, Map.of("title", title, "extracts", extracts.toPrettyString()));
      Summary summary =
          ask(
              context,
              new Step(lessonId, blocks.size(), steps, "Escribiendo el resumen…"),
              summaryPrompt,
              LlmSchemas.summary(),
              SUMMARY_TOKENS,
              json -> StudyParser.summary(json, timeline));

      progress(lessonId, context, blocks.size() + 1, steps, "Preparando las preguntas de repaso…");
      String quizPrompt =
          Prompts.render(
              Prompts.QUIZ,
              Map.of("title", title, "summary", SummaryJson.toJson(summary).toPrettyString()));
      List<QuizItem> quiz =
          ask(
              context,
              new Step(lessonId, blocks.size() + 1, steps, "Preparando las preguntas de repaso…"),
              quizPrompt,
              LlmSchemas.quiz(),
              QUIZ_TOKENS,
              json -> StudyParser.quiz(json, lessonId, timeline));

      study.save(lessonId, SummaryJson.write(summary), s.modelId(), Prompts.VERSION, quiz);
      context.progress(1);
      events.onStudyReady(lessonId, summary, study.findQuiz(lessonId));
      setStatus(lessonId, LessonStatus.READY);
    } catch (CancellationException e) {
      setStatus(lessonId, context.isShuttingDown() ? LessonStatus.SUMMARIZING : LessonStatus.READY);
      if (!context.isShuttingDown()) {
        events.onStudyFailed(lessonId, "Se canceló el resumen.");
      }
      throw e;
    } catch (Exception e) {
      LOG.warn("Summary of lesson {} failed", lessonId, e);
      setStatus(lessonId, LessonStatus.READY);
      events.onStudyFailed(lessonId, failureMessage(e));
      throw e;
    } finally {
      llm.releaseLater();
    }
  }

  /**
   * Generates and parses; on invalid output or a retryable engine error it tries once more at
   * temperature 0 (ROADMAP §9.3, step 4).
   */
  private <T> T ask(
      JobContext context,
      Step step,
      String prompt,
      JsonNode schema,
      int maxTokens,
      Function<JsonNode, T> parse) {
    RuntimeException first = null;
    for (double temperature : new double[] {TEMPERATURE, 0}) {
      check(context);
      GenerationMeter meter = new GenerationMeter(maxTokens / 2, System::currentTimeMillis);
      long[] lastShown = {0};
      LlmClient.Pending pending =
          llm.generate(
              prompt,
              schema,
              maxTokens,
              temperature,
              e -> {
                if ("progress".equals(e.event())) {
                  meter.onRead(e.doubleValue("ratio"));
                } else if ("token".equals(e.event())) {
                  meter.onToken(e.text("text"));
                } else {
                  return;
                }
                // A few updates a second are enough to see it move.
                long now = System.currentTimeMillis();
                if (now - lastShown[0] >= ACTIVITY_EVERY_MS) {
                  lastShown[0] = now;
                  progress(
                      step.lessonId(),
                      context,
                      step.done() + meter.fraction(),
                      step.steps(),
                      step.name());
                  events.onStudyActivity(step.lessonId(), meter.activity(), meter.preview());
                }
              });
      context.onCancel(pending::cancel);
      try {
        LlmClient.Generation g = await(pending);
        LOG.info(
            "LLM: {} prompt tokens, {} generated, {} ms", g.promptTokens(), g.tokens(), g.ms());
        return parse.apply(g.json());
      } catch (InvalidOutputException e) {
        first = first == null ? e : first;
        LOG.info("Invalid LLM output ({}); retrying at temperature 0", e.getMessage());
      } catch (EngineException e) {
        if (e.code() == EngineException.Code.CANCELED || context.isCancelled()) {
          throw new CancellationException();
        }
        if (!e.retryable()) {
          throw e;
        }
        first = first == null ? e : first;
        LOG.info("LLM error ({}); retrying at temperature 0", e.getMessage());
      }
    }
    throw first;
  }

  private static LlmClient.Generation await(LlmClient.Pending pending) {
    try {
      return pending.result().get();
    } catch (java.util.concurrent.ExecutionException e) {
      if (e.getCause() instanceof EngineException ee) {
        throw ee;
      }
      throw new EngineException(EngineException.Code.INTERNAL, String.valueOf(e.getCause()), true);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new CancellationException();
    }
  }

  private static void check(JobContext context) {
    if (context.isCancelled()) {
      throw new CancellationException();
    }
  }

  /** One generation of the summary job, for its progress: step {@code done} of {@code steps}. */
  private record Step(long lessonId, int done, int steps, String name) {}

  /** Minimum time between two progress updates from the engine's events. */
  private static final long ACTIVITY_EVERY_MS = 250;

  private void progress(long lessonId, JobContext context, double done, int steps, String step) {
    double ratio = done / steps;
    context.progress(ratio);
    events.onStudyProgress(lessonId, ratio, step);
  }

  private static String failureMessage(Exception e) {
    if (e instanceof IllegalStateException) {
      return e.getMessage();
    }
    if (e instanceof EngineException ee
        && (ee.code() == EngineException.Code.OUT_OF_MEMORY
            || ee.code() == EngineException.Code.DEVICE_UNAVAILABLE)) {
      return "No se pudo generar el resumen: " + ee.getMessage();
    }
    return "No se pudo generar el resumen.";
  }

  private void setStatus(long lessonId, LessonStatus status) {
    lessons.updateStatus(lessonId, status);
    lessons.findById(lessonId).ifPresent(lessonEvents::onLessonChanged);
  }

  /** Used by tests and tools: the material stored for a lesson. */
  public Optional<Summary> summaryOf(long lessonId) {
    return study.findSummary(lessonId).map(s -> SummaryJson.read(s.json()));
  }
}
