package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.catalog.ModelCatalog;
import dev.voxnote.model.catalog.ModelException;
import dev.voxnote.model.catalog.ModelManager;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.ModelKind;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteStudyRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.study.Prompts;
import dev.voxnote.testing.Wait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Phase 4 check with the real engines: a class is transcribed with {@code voxnote-asr}, then
 * {@code voxnote-llm} writes its summary and review cards on its own (TRANSCRIBE → SUMMARIZE).
 * Every output must be valid and every minute must be the start of a real paragraph. Writes the
 * result to {@code app/build/reports/study.md} for a person to judge (are the points right, do the
 * minutes lead to the right place, are the questions useful).
 *
 * <p>Opt-in, since it needs both engines and both models: {@code ./gradlew :app:test --tests
 * '*StudyAiRealIT' -Dvoxnote.it.media=/path/clase.mp4 [-Dvoxnote.it.context=8192]}.
 */
class StudyAiRealIT {

  @TempDir Path dir;

  @Test
  void transcribesThenSummarisesARealClass() throws Exception {
    String media = System.getProperty("voxnote.it.media", "");
    assumeTrue(!media.isBlank(), "set voxnote.it.media to run");
    AppPaths models = AppPaths.detect();
    ModelManager manager =
        new ModelManager(
            models,
            ModelCatalog.bundled(),
            (url, from) -> {
              throw new ModelException("Sin red en esta prueba");
            });
    ModelInfo llmModel =
        ModelCatalog.bundled().all().stream()
            .filter(m -> m.kind() == ModelKind.LLM)
            .findFirst()
            .orElseThrow();
    assumeTrue(manager.isInstalled(llmModel), "install the study model first");
    int context = Integer.getInteger("voxnote.it.context", LlmSettings.DEFAULT_CONTEXT);
    LlmSettings llmSettings =
        new LlmSettings(
            llmModel.id(),
            manager.pathOf(llmModel),
            List.of(Device.VULKAN, Device.CPU),
            0,
            context);
    AsrSettings asrSettings = ModelService.installed(models);

    List<String> failures = new CopyOnWriteArrayList<>();
    AtomicLong transcribed = new AtomicLong();
    long start = System.nanoTime();
    try (Database db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
        EngineSupervisor asr =
            EngineSupervisor.withDefaults(
                "voxnote-asr",
                OsEngineProcess.launcher(EngineLocator.find("voxnote-asr").orElseThrow()),
                s -> {});
        EngineSupervisor llmEngine =
            EngineSupervisor.withDefaults(
                "voxnote-llm",
                OsEngineProcess.launcher(EngineLocator.find("voxnote-llm").orElseThrow()),
                s -> {});
        LlmClient llm = new LlmClient(llmEngine, Duration.ofSeconds(60));
        JobQueue queue = new JobQueue(new SqliteJobRepository(db))) {
      var lessons = new SqliteLessonRepository(db);
      var segments = new SqliteSegmentRepository(db);
      var study = new SqliteStudyRepository(db);
      FfmpegService ffmpeg = new FfmpegService(FfmpegService.locate(null).orElseThrow());
      LessonEvents events =
          new LessonEvents() {
            @Override
            public void onLessonChanged(dev.voxnote.model.domain.Lesson lesson) {
              if (lesson.status() == LessonStatus.SUMMARIZING) {
                transcribed.compareAndSet(0, System.nanoTime());
              }
            }
          };
      StudyEvents studyEvents =
          new StudyEvents() {
            @Override
            public void onStudyProgress(long id, double ratio, String step) {
              System.out.printf("[IA %.0f %%] %s%n", ratio * 100, step);
            }

            @Override
            public void onStudyFailed(long id, String message) {
              failures.add(message);
            }
          };
      ImportService imports =
          new ImportService(lessons, queue, ffmpeg, new AppPaths(dir.resolve("data")), events);
      AsrClient asrClient = new AsrClient(asr);
      TranscriptionService transcription =
          new TranscriptionService(
              lessons, segments, queue, asrClient, ffmpeg, imports, () -> asrSettings, events);
      StudyAiService studyAi =
          new StudyAiService(
              lessons,
              segments,
              study,
              queue,
              llm,
              () -> Optional.of(llmSettings),
              asrClient::unload,
              events,
              studyEvents);
      transcription.setAfterTranscription(studyAi::queueAfterTranscription);
      queue
          .register(JobKind.PREPARE_AUDIO, imports)
          .register(JobKind.TRANSCRIBE, transcription)
          .register(JobKind.SUMMARIZE, studyAi);
      queue.start();
      long subject =
          new SubjectService(new SqliteSubjectRepository(db)).findOrCreate("Prueba").id();
      long id =
          imports
              .importFiles(List.of(Path.of(media)), subject, new ImportService.Options("es"))
              .queued()
              .getFirst()
              .id();

      Wait.until(
          Duration.ofMinutes(90),
          () -> transcribed.get() > 0 && !lessons.findById(id).orElseThrow().status().isBusy());
      long end = System.nanoTime();
      assertThat(failures).as("study AI errors").isEmpty();
      assertThat(lessons.findById(id).orElseThrow().status()).isEqualTo(LessonStatus.READY);

      List<Segment> transcript = segments.findByLesson(id);
      Set<Long> starts = transcript.stream().map(Segment::startMs).collect(Collectors.toSet());
      Summary summary = studyAi.summaryOf(id).orElseThrow();
      List<QuizItem> quiz = study.findQuiz(id);
      assertThat(summary.points()).hasSizeBetween(4, 8);
      assertThat(quiz).hasSizeBetween(3, 10);
      summary.points().forEach(p -> assertThat(starts).contains(p.atMs()));
      summary.terms().forEach(t -> assertThat(starts).contains(t.atMs()));
      quiz.forEach(q -> assertThat(starts).contains(q.atMs()));
      assertThat(study.findSummary(id).orElseThrow().promptVersion()).isEqualTo(Prompts.VERSION);

      long durationMs = lessons.findById(id).orElseThrow().durationMs();
      double asrSeconds = (transcribed.get() - start) / 1e9;
      double llmSeconds = (end - transcribed.get()) / 1e9;
      String report = report(media, durationMs, asrSeconds, llmSeconds, context, summary, quiz);
      Path out = Path.of("build/reports/study.md");
      Files.createDirectories(out.getParent());
      Files.writeString(out, report);
      System.out.println(report);
    }
  }

  private static String report(
      String media,
      long durationMs,
      double asrSeconds,
      double llmSeconds,
      int context,
      Summary s,
      List<QuizItem> quiz) {
    StringBuilder md = new StringBuilder("# Resumen y repaso con IA local\n\n");
    md.append(
        String.format(
            "- Archivo: `%s`%n- Duración: %.1f min%n- Transcripción: %.0f s%n"
                + "- Resumen y repaso: %.0f s (%.2f min por hora de clase), contexto %d tokens%n"
                + "- Prompts: %s%n%n",
            Path.of(media).getFileName(),
            durationMs / 60_000.0,
            asrSeconds,
            llmSeconds,
            llmSeconds / 60 / (durationMs / 3_600_000.0),
            context,
            Prompts.VERSION));
    md.append("## Puntos clave\n\n");
    s.points()
        .forEach(p ->
            md.append("- [").append(time(p.atMs())).append("] ").append(p.text()).append('\n'));
    md.append("\n## Términos\n\n");
    s.terms()
        .forEach(t ->
            md.append("- [")
                .append(time(t.atMs()))
                .append("] **")
                .append(t.term())
                .append("**")
                .append(t.definition().isEmpty() ? "" : ": " + t.definition())
                .append('\n'));
    md.append("\n## Tareas y avisos\n\n");
    s.homework()
        .forEach(h ->
            md.append("- [").append(time(h.atMs())).append("] ").append(h.text()).append('\n'));
    md.append("\n## Preguntas de repaso\n\n");
    quiz.forEach(q ->
        md.append("- [")
            .append(time(q.atMs()))
            .append("] ")
            .append(q.question())
            .append("\n  - ")
            .append(q.answer())
            .append('\n'));
    md.append("\n## Revisión a mano\n\n")
        .append("- [ ] Los puntos clave son correctos y no inventan nada.\n")
        .append("- [ ] Cada minuto lleva al lugar donde se explica.\n")
        .append("- [ ] Las preguntas sirven para estudiar.\n");
    return md.toString();
  }

  private static String time(long ms) {
    long s = ms / 1000;
    return String.format("%02d:%02d", s / 60, s % 60);
  }
}
