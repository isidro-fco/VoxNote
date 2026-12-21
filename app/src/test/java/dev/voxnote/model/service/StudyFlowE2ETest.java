package dev.voxnote.model.service;

import static dev.voxnote.model.engine.FakeEngineProcess.event;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.SearchGroup;
import dev.voxnote.model.domain.SearchHit;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.FakeEngineProcess;
import dev.voxnote.model.engine.LlmClient;
import dev.voxnote.model.export.ExportFormat;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteStudyRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.testing.Wait;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The study flows of §9 end to end, with scripted engines and the real ffmpeg and SQLite: import
 * (§9.2) → transcription → summary and review (§9.3) → bookmark and note (§9.5) → global search
 * (§9.7) → export in every format (§9.6).
 */
class StudyFlowE2ETest {

  private static final Duration WAIT = Duration.ofSeconds(30);

  @TempDir Path dir;

  private static final String[] TEXT = {
    "Hoy vamos a ver normalización de bases de datos.",
    "La primera forma normal pide valores atómicos.",
    "La segunda forma normal quita dependencias parciales.",
    "Esto viene en el examen del viernes."
  };

  private static List<String> transcribe(ObjectNode c) {
    List<String> out = new ArrayList<>();
    for (int i = 0; i < TEXT.length; i++) {
      out.add(
          event(
              c,
              "segment",
              "{\"idx\":"
                  + i
                  + ",\"start_ms\":"
                  + i * 500
                  + ",\"end_ms\":"
                  + (i + 1) * 500
                  + ",\"text\":\""
                  + TEXT[i]
                  + "\"}"));
    }
    out.add(event(c, "done", "{\"segments\":4,\"detected_language\":\"es\",\"rtf\":0.1}"));
    return out;
  }

  private static List<String> generate(ObjectNode c) {
    String prompt = c.path("prompt").asText();
    String json;
    if (prompt.contains("Extrae de este fragmento")) {
      json =
          "{\"points\":[{\"text\":\"La 1FN exige valores atómicos\",\"at_ms\":500}],"
              + "\"terms\":[{\"term\":\"1FN\",\"at_ms\":500}],\"homework\":[]}";
    } else if (prompt.contains("Escribe el resumen final")) {
      json =
          "{\"points\":[{\"text\":\"Normalización\",\"at_ms\":0},"
              + "{\"text\":\"La 1FN exige valores atómicos\",\"at_ms\":500},"
              + "{\"text\":\"La 2FN quita dependencias parciales\",\"at_ms\":1000},"
              + "{\"text\":\"Examen el viernes\",\"at_ms\":1500}],"
              + "\"terms\":[{\"term\":\"1FN\",\"definition\":\"Primera forma normal\",\"at_ms\":500}],"
              + "\"homework\":[{\"text\":\"Estudiar para el viernes\",\"at_ms\":1500}]}";
    } else {
      json =
          "{\"items\":[{\"question\":\"¿Qué pide la 1FN?\",\"answer\":\"Valores atómicos\",\"at_ms\":500},"
              + "{\"question\":\"¿Qué quita la 2FN?\",\"answer\":\"Dependencias parciales\",\"at_ms\":1000},"
              + "{\"question\":\"¿Cuándo es el examen?\",\"answer\":\"El viernes\",\"at_ms\":1500}]}";
    }
    return List.of(
        event(c, "done", "{\"json\":" + json + ",\"tokens\":40,\"prompt_tokens\":300,\"ms\":5}"));
  }

  private static FakeEngineProcess engine(String kind, String cmd, FakeEngineProcess.Script s) {
    return new FakeEngineProcess(
            Map.of(
                "hello",
                c ->
                    List.of(
                        event(
                            c,
                            "ready",
                            "{\"version\":\"0.1.0\",\"engine\":\""
                                + kind
                                + "\",\"backends\":[\"CPU\"]}")),
                "ping",
                c -> List.of(event(c, "pong")),
                "load_model",
                c ->
                    List.of(
                        event(c, "model_loaded", "{\"device\":\"CPU\",\"device_name\":\"CPU\"}")),
                "unload",
                c -> List.of(event(c, "unloaded"))))
        .on(cmd, s);
  }

  @Test
  void aClassGoesFromFileToSummarySearchAndExports() throws Exception {
    Path ffmpegBin = FfmpegService.locate(null).orElse(null);
    assumeTrue(ffmpegBin != null, "ffmpeg not installed");
    Path audio = dir.resolve("clase-12-normalizacion.wav");
    Process p =
        new ProcessBuilder(
                ffmpegBin.toString(),
                "-loglevel",
                "error",
                "-y",
                "-f",
                "lavfi",
                "-i",
                "sine=frequency=300:duration=2",
                audio.toString())
            .start();
    assertThat(p.waitFor()).isZero();

    try (Database db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
        EngineSupervisor asrSup =
            new EngineSupervisor(
                "voxnote-asr",
                () -> engine("asr", "transcribe", StudyFlowE2ETest::transcribe),
                Duration.ofSeconds(2),
                Duration.ofSeconds(30),
                s -> {});
        EngineSupervisor llmSup =
            new EngineSupervisor(
                "voxnote-llm",
                () -> engine("llm", "generate", StudyFlowE2ETest::generate),
                Duration.ofSeconds(2),
                Duration.ofSeconds(30),
                s -> {});
        JobQueue queue = new JobQueue(new SqliteJobRepository(db))) {
      var lessons = new SqliteLessonRepository(db);
      var segments = new SqliteSegmentRepository(db);
      var subjects = new SqliteSubjectRepository(db);
      var bookmarks = new SqliteBookmarkRepository(db);
      var notes = new SqliteNoteRepository(db);
      var study = new SqliteStudyRepository(db);
      FfmpegService ffmpeg = new FfmpegService(ffmpegBin);
      AppPaths paths = new AppPaths(dir.resolve("data"));
      ImportService imports = new ImportService(lessons, queue, ffmpeg, paths, LessonEvents.NONE);
      AsrClient asr = new AsrClient(asrSup);
      TranscriptionService transcription =
          new TranscriptionService(
              lessons,
              segments,
              queue,
              asr,
              ffmpeg,
              imports,
              () ->
                  new AsrSettings(
                      "whisper-test", Path.of("m.bin"), List.of(Device.CPU), 2, null, 1),
              LessonEvents.NONE);
      LlmClient llm = new LlmClient(llmSup, Duration.ofSeconds(60));
      StudyAiService studyAi =
          new StudyAiService(
              lessons,
              segments,
              study,
              queue,
              llm,
              () ->
                  Optional.of(
                      new LlmSettings(
                          "qwen-test", Path.of("q.gguf"), List.of(Device.CPU), 0, 4096)),
              asr::unload,
              LessonEvents.NONE,
              StudyEvents.NONE);
      transcription.setAfterTranscription(studyAi::queueAfterTranscription);
      queue
          .register(JobKind.PREPARE_AUDIO, imports)
          .register(JobKind.TRANSCRIBE, transcription)
          .register(JobKind.SUMMARIZE, studyAi);
      queue.start();

      // §9.2: import and transcribe; §9.3: the summary is queued by itself.
      long subject = new SubjectService(subjects).findOrCreate("Bases de datos").id();
      long id =
          imports
              .importFiles(List.of(audio), subject, new ImportService.Options("es"))
              .queued()
              .getFirst()
              .id();
      Wait.until(
          WAIT,
          () ->
              lessons.findById(id).orElseThrow().status() == LessonStatus.READY
                  && study.findSummary(id).isPresent());
      assertThat(segments.findByLesson(id)).extracting(Segment::text).containsExactly(TEXT);
      assertThat(study.findQuiz(id)).hasSize(3);
      assertThat(lessons.findById(id).orElseThrow().audioPath()).endsWith("audio.m4a");

      // §9.5: mark the exam paragraph and write a note.
      BookmarkService marks = new BookmarkService(bookmarks);
      Segment exam = segments.findByLesson(id).get(3);
      marks.toggleExam(exam);
      new NoteService(notes).add(id, 1_200, "Preguntar si entra la tercera forma");
      assertThat(marks.all(true))
          .singleElement()
          .satisfies(e -> assertThat(e.text()).isEqualTo(TEXT[3]));

      // §9.7: one search finds the paragraph and the note, accents and case aside.
      List<SearchGroup> groups = new SearchService(segments).searchAll("FORMA");
      assertThat(groups)
          .singleElement()
          .satisfies(g -> {
            assertThat(g.lessonTitle()).isEqualTo("clase-12-normalizacion");
            assertThat(g.hits())
                .extracting(SearchHit::kind)
                .containsExactly(
                    SearchHit.Kind.SEGMENT, SearchHit.Kind.SEGMENT, SearchHit.Kind.NOTE);
          });
      assertThat(new SearchService(segments).searchAll("normalizacion")).hasSize(1);

      // §9.6: every format (the Spanish ones need a translation: ExportScreenTest covers them).
      ExportService exports =
          new ExportService(lessons, subjects, segments, notes, bookmarks, study, ZoneId.of("UTC"));
      for (ExportFormat f : ExportFormat.values()) {
        if (f.translated()) {
          continue;
        }
        Path out = dir.resolve(exports.suggestedName(id, f));
        exports.export(id, f, out);
        assertThat(out).exists();
      }
      Path pdf = dir.resolve(exports.suggestedName(id, ExportFormat.PDF));
      try (var doc = Loader.loadPDF(pdf.toFile())) {
        assertThat(new PDFTextStripper().getText(doc))
            .contains("Resumen")
            .contains("La 2FN quita dependencias parciales")
            .contains("Preguntar si entra la tercera forma")
            .contains("Viene en el examen: Esto viene en el examen del viernes.");
      }
      assertThat(Files.readString(dir.resolve(exports.suggestedName(id, ExportFormat.TXT))))
          .startsWith(TEXT[0]);
      assertThat(Files.readString(dir.resolve(exports.suggestedName(id, ExportFormat.SRT))))
          .contains("00:00:00,000 --> 00:00:00,500")
          .contains("00:00:01,500 --> 00:00:02,300");
      llm.close();
    }
  }
}
