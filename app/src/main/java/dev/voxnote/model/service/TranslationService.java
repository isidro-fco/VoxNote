package dev.voxnote.model.service;

import com.fasterxml.jackson.databind.JsonNode;
import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Translation;
import dev.voxnote.model.engine.EngineException;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.jobs.JobContext;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.jobs.JobRunner;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.TranslationRepository;
import dev.voxnote.model.study.Languages;
import dev.voxnote.model.study.Prompts;
import dev.voxnote.model.study.StudyParser.InvalidOutputException;
import dev.voxnote.model.study.TranslationBatches;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Translates a transcript to Spanish with the local LLM (ADR-020). Runs TRANSLATE jobs:
 *
 * <ol>
 *   <li>Frees the speech model first: never Whisper and the LLM at once (ROADMAP §11.2).
 *   <li>Paragraphs go in numbered batches of about 1,600 characters; the output schema asks for
 *       exactly that many items, and each comes back with its number.
 *   <li>A wrong answer is retried at temperature 0; if it still fails, the batch is translated one
 *       paragraph at a time, and a paragraph that keeps failing is left for later.
 *   <li>Each batch is stored as soon as it is done: a cancelled or interrupted translation goes on
 *       where it stopped, and a corrected paragraph is the only one translated again.
 * </ol>
 *
 * The lesson stays usable (READY) while it is translated.
 */
public final class TranslationService implements JobRunner {

  private static final Logger LOG = LoggerFactory.getLogger(TranslationService.class);
  private static final double TEMPERATURE = 0.2;

  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final TranslationRepository translations;
  private final JobQueue queue;
  private final LlmClient llm;
  private final Supplier<Optional<LlmSettings>> settings;
  private final Runnable releaseSpeechModel;
  private final TranslationEvents events;
  private final Set<Long> active = ConcurrentHashMap.newKeySet();

  public TranslationService(
      LessonRepository lessons,
      SegmentRepository segments,
      TranslationRepository translations,
      JobQueue queue,
      LlmClient llm,
      Supplier<Optional<LlmSettings>> settings,
      Runnable releaseSpeechModel,
      TranslationEvents events) {
    this.lessons = lessons;
    this.segments = segments;
    this.translations = translations;
    this.queue = queue;
    this.llm = llm;
    this.settings = settings;
    this.releaseSpeechModel = releaseSpeechModel;
    this.events = events;
    queue.addListener(j -> {
      if (j.kind() != JobKind.TRANSLATE || j.lessonId() == null) {
        return;
      }
      if (j.status() == JobStatus.CANCELED && active.remove(j.lessonId())) {
        events.onTranslationFailed(j.lessonId(), "Se canceló la traducción.");
      } else if (j.status() == JobStatus.DONE || j.status() == JobStatus.FAILED) {
        active.remove(j.lessonId());
      }
    });
  }

  /** Whether the AI model the translation needs is installed. */
  public boolean available() {
    return settings.get().isPresent();
  }

  /** Whether the lesson is queued or being translated. */
  public boolean isActive(long lessonId) {
    return active.contains(lessonId);
  }

  /** The language a lesson is in: the one detected, else the one chosen at import. */
  static String sourceLanguage(Lesson lesson) {
    String detected = lesson.detectedLanguage();
    return detected != null && !detected.isBlank() ? detected : lesson.language();
  }

  /**
   * Queues the translation of a transcribed lesson to Spanish ("Traducir al español", "Traducir lo
   * que falta").
   *
   * @param fresh true to drop the stored translation and translate everything again
   * @throws IllegalStateException with a message for the user when it cannot be translated
   */
  public Job translate(long lessonId, boolean fresh) {
    Lesson lesson =
        lessons
            .findById(lessonId)
            .orElseThrow(() -> new IllegalArgumentException("No existe la clase"));
    if (lesson.status().isBusy()) {
      throw new IllegalStateException("Espera a que termine la transcripción para traducir.");
    }
    if (segments.countByLesson(lessonId) == 0) {
      throw new IllegalStateException("La clase no tiene texto para traducir.");
    }
    if (Languages.isSpanish(sourceLanguage(lesson))) {
      throw new IllegalStateException("La clase ya está en español.");
    }
    if (!available()) {
      throw new IllegalStateException(
          "Descarga el modelo de IA de estudio en Configuración para traducir clases.");
    }
    if (!active.add(lessonId)) {
      throw new IllegalStateException("La traducción de esta clase ya está en la cola.");
    }
    if (fresh) {
      translations.delete(lessonId);
    }
    events.onTranslationQueued(lessonId);
    return queue.submit(lessonId, JobKind.TRANSLATE);
  }

  /**
   * Called when a transcription ends: queues the translation when the lesson asked for one at
   * import and it is not in Spanish. Never changes the lesson's status.
   */
  public void queueAfterTranscription(long lessonId) {
    Lesson lesson = lessons.findById(lessonId).orElse(null);
    if (lesson == null
        || lesson.translateTo() == null
        || Languages.isSpanish(sourceLanguage(lesson))
        || !available()
        || !active.add(lessonId)) {
      return;
    }
    translations.delete(lessonId); // a new transcript: the old translation no longer matches
    events.onTranslationQueued(lessonId);
    queue.submit(lessonId, JobKind.TRANSLATE);
  }

  public boolean cancel(long lessonId) {
    return queue.cancelLesson(lessonId);
  }

  @Override
  public void run(Job job, JobContext context) throws Exception {
    long lessonId = job.lessonId();
    active.add(lessonId); // also after a restart, when the job was restored from the database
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
                      "Descarga el modelo de IA de estudio en Configuración para traducir."));
      String source = sourceLanguage(lesson);
      Optional<Translation> before = translations.find(lessonId);
      if (before.isPresent() && !before.get().promptVersion().equals(Prompts.TRANSLATE)) {
        translations.delete(lessonId);
      }
      List<Segment> transcript = segments.findByLesson(lessonId);
      Map<Long, String> done = translations.findTexts(lessonId);
      List<Segment> todo =
          transcript.stream()
              .filter(seg -> !seg.text().isBlank() && !done.containsKey(seg.id()))
              .toList();
      List<List<Segment>> batches = TranslationBatches.split(todo);
      int missing = 0;
      if (!batches.isEmpty()) {
        progress(lessonId, context, 0, batches.size(), "Preparando el modelo de IA…");
        releaseSpeechModel.run();
        llm.load(s.model(), s.devices(), s.threads(), s.contextTokens());
        String sourceName = Languages.name(source);
        for (int i = 0; i < batches.size(); i++) {
          check(context);
          progress(
              lessonId,
              context,
              i,
              batches.size(),
              "Traduciendo (" + (i + 1) + " de " + batches.size() + ")…");
          List<Segment> batch = batches.get(i);
          Map<Long, String> texts = translateBatch(context, lesson.title(), sourceName, batch);
          missing += batch.size() - texts.size();
          if (!texts.isEmpty()) {
            translations.saveTexts(lessonId, texts);
            events.onTranslated(lessonId, texts);
          }
        }
      }
      translations.saveInfo(
          new Translation(
              lessonId, Languages.SPANISH, source, s.modelId(), Prompts.TRANSLATE, null));
      context.progress(1);
      String message =
          missing == 0
              ? "Clase traducida al español."
              : (missing == 1
                      ? "Se tradujo la clase, pero faltó 1 párrafo."
                      : "Se tradujo la clase, pero faltaron " + missing + " párrafos.")
                  + " Usa «Traducir lo que falta» para intentarlo de nuevo.";
      events.onTranslationDone(lessonId, missing, message);
    } catch (CancellationException e) {
      if (!context.isShuttingDown()) {
        active.remove(lessonId);
        events.onTranslationFailed(lessonId, "Se canceló la traducción. Lo traducido se conserva.");
      }
      throw e;
    } catch (Exception e) {
      LOG.warn("Translation of lesson {} failed", lessonId, e);
      active.remove(lessonId);
      events.onTranslationFailed(lessonId, failureMessage(e));
      throw e;
    } finally {
      llm.releaseLater();
    }
  }

  /** The batch in one go; on failure, paragraph by paragraph. Untranslatable ones are left out. */
  private Map<Long, String> translateBatch(
      JobContext context, String title, String sourceName, List<Segment> batch) {
    try {
      return ask(context, title, sourceName, batch);
    } catch (InvalidOutputException | EngineException e) {
      if (e instanceof EngineException ee && !ee.retryable()) {
        throw ee;
      }
      if (batch.size() == 1) {
        LOG.info("Paragraph {} left untranslated: {}", batch.getFirst().id(), e.getMessage());
        return Map.of();
      }
      LOG.info("Batch failed ({}); translating its paragraphs one by one", e.getMessage());
      Map<Long, String> out = new LinkedHashMap<>();
      for (Segment seg : batch) {
        out.putAll(translateBatch(context, title, sourceName, List.of(seg)));
      }
      return out;
    }
  }

  /** One batch, retried once at temperature 0 when the answer is wrong. */
  private Map<Long, String> ask(
      JobContext context, String title, String sourceName, List<Segment> batch) {
    String prompt =
        Prompts.render(
            Prompts.TRANSLATE,
            Map.of(
                "source",
                sourceName,
                "title",
                title,
                "paragraphs",
                TranslationBatches.paragraphs(batch)));
    JsonNode schema = TranslationBatches.schema(batch.size());
    int chars = batch.stream().mapToInt(seg -> seg.text().length()).sum();
    int maxTokens = Math.max(256, chars + 40 * batch.size());
    RuntimeException first = null;
    for (double temperature : new double[] {TEMPERATURE, 0}) {
      check(context);
      LlmClient.Pending pending = llm.generate(prompt, schema, maxTokens, temperature);
      context.onCancel(pending::cancel);
      try {
        LlmClient.Generation g = await(pending);
        LOG.info(
            "LLM translate: {} paragraphs, {} prompt tokens, {} generated, {} ms",
            batch.size(),
            g.promptTokens(),
            g.tokens(),
            g.ms());
        return TranslationBatches.parse(g.json(), batch);
      } catch (InvalidOutputException e) {
        first = first == null ? e : first;
      } catch (EngineException e) {
        if (e.code() == EngineException.Code.CANCELED || context.isCancelled()) {
          throw new CancellationException();
        }
        if (!e.retryable()) {
          throw e;
        }
        first = first == null ? e : first;
      }
    }
    throw first;
  }

  private static LlmClient.Generation await(LlmClient.Pending pending) {
    try {
      return pending.result().get();
    } catch (ExecutionException e) {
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

  private void progress(long lessonId, JobContext context, int done, int steps, String step) {
    double ratio = steps == 0 ? 0 : (double) done / steps;
    context.progress(ratio);
    events.onTranslationProgress(lessonId, ratio, step);
  }

  private static String failureMessage(Exception e) {
    if (e instanceof IllegalStateException) {
      return e.getMessage();
    }
    if (e instanceof EngineException ee
        && (ee.code() == EngineException.Code.OUT_OF_MEMORY
            || ee.code() == EngineException.Code.DEVICE_UNAVAILABLE)) {
      return "No se pudo traducir la clase: " + ee.getMessage();
    }
    return "No se pudo traducir la clase. Lo traducido se conserva.";
  }

  /** Used by tests and the lesson screen: the stored translation, by segment id. */
  public Map<Long, String> textsOf(long lessonId) {
    return translations.findTexts(lessonId);
  }

  /** Ids of a lesson's paragraphs still without translation. */
  public Set<Long> untranslated(long lessonId) {
    Map<Long, String> done = translations.findTexts(lessonId);
    Set<Long> out = new HashSet<>();
    for (Segment seg : segments.findByLesson(lessonId)) {
      if (!seg.text().isBlank() && !done.containsKey(seg.id())) {
        out.add(seg.id());
      }
    }
    return out;
  }
}
