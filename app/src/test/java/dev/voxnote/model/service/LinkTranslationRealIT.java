package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.catalog.ModelCatalog;
import dev.voxnote.model.catalog.ModelException;
import dev.voxnote.model.catalog.ModelManager;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.ModelKind;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.link.YtDlpDownloader;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.repository.sqlite.SqliteTranslationRepository;
import dev.voxnote.testing.Wait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * The v1.2 check with the real tools (ADR-020): a link is downloaded with yt-dlp, transcribed by
 * {@code voxnote-asr} with the language detected, then translated to Spanish by {@code voxnote-llm}
 * on its own (DOWNLOAD → PREPARE_AUDIO → TRANSCRIBE → TRANSLATE). Writes both texts side by side to
 * {@code app/build/reports/translation.md} for a person to judge.
 *
 * <p>Opt-in, it uses the network and both models: {@code ./gradlew :app:test --tests
 * '*LinkTranslationRealIT' -Dvoxnote.it.translate=true -Dvoxnote.it.link=<url>
 * [-Dvoxnote.ytdlp=<bin>] [-Dvoxnote.it.context=4096]}.
 */
@EnabledIfSystemProperty(named = "voxnote.it.translate", matches = "true")
class LinkTranslationRealIT {

  @TempDir Path dir;

  @Test
  void downloadsTranscribesAndTranslatesALink() throws Exception {
    String link = System.getProperty("voxnote.it.link", "");
    assumeTrue(!link.isBlank(), "set voxnote.it.link to run");
    AppPaths models = AppPaths.detect();
    ModelManager manager =
        new ModelManager(
            models,
            ModelCatalog.bundled(),
            (url, from) -> {
              throw new ModelException("Sin red para modelos en esta prueba");
            });
    ModelInfo llmModel =
        ModelCatalog.bundled().all().stream()
            .filter(m -> m.kind() == ModelKind.LLM)
            .findFirst()
            .orElseThrow();
    assumeTrue(manager.isInstalled(llmModel), "install the study model first");
    int context = Integer.getInteger("voxnote.it.context", 4096);
    LlmSettings llmSettings =
        new LlmSettings(
            llmModel.id(),
            manager.pathOf(llmModel),
            List.of(Device.VULKAN, Device.CPU),
            0,
            context);
    AsrSettings asrSettings = ModelService.installed(models);

    List<String> failures = new CopyOnWriteArrayList<>();
    AtomicLong downloaded = new AtomicLong();
    AtomicLong transcribed = new AtomicLong();
    AtomicLong translated = new AtomicLong();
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
      var translations = new SqliteTranslationRepository(db);
      AppPaths data = new AppPaths(dir.resolve("data"));
      FfmpegService ffmpeg = new FfmpegService(FfmpegService.locate(null).orElseThrow());
      LessonEvents events =
          new LessonEvents() {
            @Override
            public void onLessonChanged(Lesson lesson) {
              if (lesson.sourcePath() != null && !lesson.sourcePath().isBlank()) {
                downloaded.compareAndSet(0, System.nanoTime());
              }
            }

            @Override
            public void onFailed(long lessonId, String message) {
              failures.add(message);
            }
          };
      TranslationEvents translationEvents =
          new TranslationEvents() {
            @Override
            public void onTranslationProgress(long id, double ratio, String step) {
              transcribed.compareAndSet(0, System.nanoTime());
              System.out.printf("[IA %.0f %%] %s%n", ratio * 100, step);
            }

            @Override
            public void onTranslationDone(long id, int missing, String message) {
              translated.set(System.nanoTime());
              System.out.println(message);
            }

            @Override
            public void onTranslationFailed(long id, String message) {
              failures.add(message);
            }
          };
      ImportService imports = new ImportService(lessons, queue, ffmpeg, data, events);
      LinkImportService links =
          new LinkImportService(
              lessons,
              queue,
              new YtDlpDownloader(null, () -> dir.resolve("tools"), ffmpeg::binary),
              data,
              events);
      AsrClient asrClient = new AsrClient(asr);
      TranscriptionService transcription =
          new TranscriptionService(
              lessons, segments, queue, asrClient, ffmpeg, imports, () -> asrSettings, events);
      TranslationService translation =
          new TranslationService(
              lessons,
              segments,
              translations,
              queue,
              llm,
              () -> Optional.of(llmSettings),
              asrClient::unload,
              translationEvents);
      transcription.setAfterTranscription(id -> {
        translation.queueAfterTranscription(id);
        return false;
      });
      queue
          .register(JobKind.DOWNLOAD, links)
          .register(JobKind.PREPARE_AUDIO, imports)
          .register(JobKind.TRANSCRIBE, transcription)
          .register(JobKind.TRANSLATE, translation);
      queue.start();
      long subject =
          new SubjectService(new SqliteSubjectRepository(db)).findOrCreate("Prueba").id();
      long id = links.importLink(link, subject, null, "es").id();

      Wait.until(Duration.ofMinutes(60), () -> translated.get() > 0 || !failures.isEmpty());
      assertThat(failures).as("errors").isEmpty();
      Lesson lesson = lessons.findById(id).orElseThrow();
      List<Segment> transcript = segments.findByLesson(id);
      Map<Long, String> spanish = translations.findTexts(id);
      assertThat(transcript).isNotEmpty();
      assertThat(spanish).hasSize(transcript.size());
      assertThat(Files.exists(Path.of(lesson.audioPath()))).isTrue();
      assertThat(lesson.sourcePath())
          .as("the download is deleted after preparing")
          .satisfies(p -> assertThat(Files.exists(Path.of(p))).isFalse());

      String report =
          report(
              link,
              lesson,
              transcript,
              spanish,
              (downloaded.get() - start) / 1e9,
              (transcribed.get() - downloaded.get()) / 1e9,
              (translated.get() - transcribed.get()) / 1e9,
              context);
      Path out = Path.of("build/reports/translation.md");
      Files.createDirectories(out.getParent());
      Files.writeString(out, report);
      System.out.println(report);
    }
  }

  private static String report(
      String link,
      Lesson lesson,
      List<Segment> transcript,
      Map<Long, String> spanish,
      double downloadSeconds,
      double asrSeconds,
      double llmSeconds,
      int context) {
    StringBuilder md = new StringBuilder("# Enlace traducido al español con IA local\n\n");
    md.append(
        String.format(
            "- Enlace: %s%n- Título: %s%n- Duración: %.1f min%n- Idioma detectado: %s%n"
                + "- Descarga: %.0f s · Transcripción: %.0f s · Traducción: %.0f s"
                + " (%.1f min por hora de clase), contexto %d tokens%n%n",
            link,
            lesson.title(),
            lesson.durationMs() / 60_000.0,
            lesson.detectedLanguage(),
            downloadSeconds,
            asrSeconds,
            llmSeconds,
            llmSeconds / 60 / Math.max(1e-9, lesson.durationMs() / 3_600_000.0),
            context));
    md.append("| Minuto | Original | Español |\n|---|---|---|\n");
    for (Segment s : transcript) {
      md.append("| ")
          .append(dev.voxnote.model.export.ExportData.time(s.startMs()))
          .append(" | ")
          .append(s.text().replace("|", "\\|"))
          .append(" | ")
          .append(spanish.getOrDefault(s.id(), "—").replace("|", "\\|"))
          .append(" |\n");
    }
    return md.toString();
  }
}
