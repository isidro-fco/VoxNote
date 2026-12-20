package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.PcmSource;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.LiveState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Phase 5 acceptance check with the real {@code voxnote-asr}: a recorded class is played into
 * the live session at the speed of a real microphone, and the delay from the end of each phrase to
 * its text is measured. Writes {@code app/build/reports/live.md}.
 *
 * <p>Opt-in: {@code ./gradlew :app:test --tests '*LiveRealIT' -Dvoxnote.it.media=/ruta/clase.mp4
 * [-Dvoxnote.it.minutes=30]} (the audio repeats to reach the minutes asked).
 */
class LiveRealIT {

  @TempDir Path dir;

  /** A microphone that plays a PCM file in real time, repeating it until {@code totalMs}. */
  static final class PacedFile implements PcmSource {
    private final byte[] pcm;
    private final long totalSamples;
    private final long startNanos = System.nanoTime();
    private long sent;
    private volatile boolean closed;

    PacedFile(Path raw, long totalMs) throws IOException {
      this.pcm = Files.readAllBytes(raw);
      this.totalSamples = totalMs * SAMPLE_RATE / 1000;
    }

    @Override
    public int read(short[] buffer) throws IOException {
      if (closed || sent >= totalSamples) {
        return -1;
      }
      int n = (int) Math.min(buffer.length, totalSamples - sent);
      long dueNanos = startNanos + (sent + n) * 1_000_000_000L / SAMPLE_RATE;
      long wait = dueNanos - System.nanoTime();
      if (wait > 0) {
        try {
          Thread.sleep(wait / 1_000_000, (int) (wait % 1_000_000));
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          return -1;
        }
      }
      int samplesInFile = pcm.length / 2;
      for (int i = 0; i < n; i++) {
        int at = (int) ((sent + i) % samplesInFile) * 2;
        buffer[i] = (short) ((pcm[at] & 0xff) | (pcm[at + 1] << 8));
      }
      sent += n;
      return n;
    }

    @Override
    public String name() {
      return "Archivo a ritmo real";
    }

    @Override
    public void close() {
      closed = true;
    }
  }

  @Test
  void aLiveClassKeepsTheTextWithinSeconds() throws Exception {
    String media = System.getProperty("voxnote.it.media", "");
    assumeTrue(!media.isBlank(), "set voxnote.it.media to run");
    double minutes = Double.parseDouble(System.getProperty("voxnote.it.minutes", "5"));
    AsrSettings settings = ModelService.installed(AppPaths.detect());
    Path engine = EngineLocator.find("voxnote-asr").orElseThrow();
    Path ffmpegBin = FfmpegService.locate(null).orElseThrow();

    Path raw = dir.resolve("class.pcm");
    Process p =
        new ProcessBuilder(
                ffmpegBin.toString(),
                "-v",
                "error",
                "-i",
                media,
                "-ac",
                "1",
                "-ar",
                "16000",
                "-f",
                "s16le",
                raw.toString())
            .inheritIO()
            .start();
    assertThat(p.waitFor()).isZero();

    LiveState state = new LiveState(FxDispatcher.direct());
    long start = System.nanoTime();
    try (Database db = Database.open(dir.resolve("voxnote.db"), Clock.systemUTC());
        EngineSupervisor liveSup =
            EngineSupervisor.withDefaults(
                "voxnote-asr-live", OsEngineProcess.launcher(engine), s -> {});
        EngineSupervisor fileSup =
            EngineSupervisor.withDefaults(
                "voxnote-asr", OsEngineProcess.launcher(engine), s -> {});
        JobQueue queue = new JobQueue(new SqliteJobRepository(db))) {
      var lessons = new SqliteLessonRepository(db);
      var segments = new SqliteSegmentRepository(db);
      var subjects = new SqliteSubjectRepository(db);
      FfmpegService ffmpeg = new FfmpegService(ffmpegBin);
      AppPaths paths = new AppPaths(dir.resolve("data"));
      LessonEvents events =
          new LessonEvents() {
            @Override
            public void onSegment(Segment s) {
              System.out.printf("[%5.1f] %s%n", s.startMs() / 1000.0, s.text());
            }
          };
      ImportService imports = new ImportService(lessons, queue, ffmpeg, paths, events);
      TranscriptionService transcription =
          new TranscriptionService(
              lessons,
              segments,
              queue,
              new AsrClient(fileSup),
              ffmpeg,
              imports,
              () -> settings,
              events);
      queue.register(JobKind.PREPARE_AUDIO, imports).register(JobKind.TRANSCRIBE, transcription);
      queue.start();
      long totalMs = (long) (minutes * 60_000);
      LiveSessionService live =
          new LiveSessionService(
              lessons,
              segments,
              subjects,
              new SqliteBookmarkRepository(db),
              queue,
              new AsrClient(liveSup),
              liveSup::stop,
              ffmpeg,
              imports,
              transcription,
              () -> settings,
              Optional::empty,
              paths,
              () -> {
                try {
                  return new PacedFile(raw, totalMs);
                } catch (IOException e) {
                  throw new java.io.UncheckedIOException(e);
                }
              },
              events,
              state,
              Clock.systemUTC(),
              ZoneId.systemDefault());
      long subject = subjects.create("Prueba en vivo", "#F59E0B").id();

      long id = live.start(subject, "es");
      while (state.elapsedMsProperty().get() < totalMs - 300) {
        Thread.sleep(500);
      }
      live.stop(false);
      live.awaitIdle(300_000);
      double wall = (System.nanoTime() - start) / 1e9;

      Lesson lesson = lessons.findById(id).orElseThrow();
      List<Segment> stored = segments.findByLesson(id);
      List<Long> sorted = new ArrayList<>(state.phraseDelays());
      Collections.sort(sorted);
      long p50 = sorted.get(sorted.size() / 2);
      long p95 = sorted.get(Math.min(sorted.size() - 1, (int) (sorted.size() * 0.95)));
      long max = sorted.getLast();
      String report =
          String.format(
              """
              # Grabación en vivo con el motor real (LiveRealIT)

              | Dato | Valor |
              |---|---|
              | Audio | %.1f min (%s) |
              | Modelo | %s · %s |
              | Párrafos guardados | %d |
              | Retraso desde el fin de la frase: mediana | %.1f s |
              | Retraso: percentil 95 | %.1f s |
              | Retraso: máximo | %.1f s |
              | Frases con más de 3 s | %d de %d |
              | Duración guardada | %.1f min · estado %s |
              | Tiempo total | %.1f min |

              El retraso cuenta desde que el detector cierra la frase (0.6 s de silencio después de
              la última palabra) hasta que su texto está guardado y en pantalla.
              """,
              minutes,
              Path.of(media).getFileName(),
              settings.modelId(),
              state.deviceNameProperty().get(),
              stored.size(),
              p50 / 1000.0,
              p95 / 1000.0,
              max / 1000.0,
              sorted.stream().filter(d -> d > 3000).count(),
              sorted.size(),
              lesson.durationMs() / 60_000.0,
              lesson.status(),
              wall / 60);
      report +=
          "\nRetraso de cada frase, en orden (s): "
              + String.join(
                  " ",
                  state.phraseDelays().stream()
                      .map(d -> String.format(java.util.Locale.ROOT, "%.1f", d / 1000.0))
                      .toList())
              + "\n";
      Path out = Path.of("build/reports/live.md");
      Files.createDirectories(out.getParent());
      Files.writeString(out, report);
      System.out.println(report);

      assertThat(lesson.status()).isEqualTo(LessonStatus.READY);
      assertThat(lesson.durationMs()).isBetween(totalMs - 2_000, totalMs + 2_000);
      assertThat(stored).hasSizeGreaterThan((int) minutes * 4);
      assertThat(p50).as("median delay").isLessThanOrEqualTo(3_000);
    }
  }
}
