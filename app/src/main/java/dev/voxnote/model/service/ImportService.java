package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.jobs.JobContext;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.jobs.JobRunner;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.WaveformBuilder;
import dev.voxnote.model.repository.LessonRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Imports audio and video files: creates the lessons and queues their work (ROADMAP §9.2). Also
 * runs PREPARE_AUDIO jobs: ffmpeg makes the WAV for the engine and the playback copy, then the
 * transcription is queued.
 */
public final class ImportService implements JobRunner {

  private static final Logger LOG = LoggerFactory.getLogger(ImportService.class);

  /**
   * Import options.
   *
   * @param language ISO 639-1 code, or null to detect it
   * @param translateTo language to translate the transcript to when it ends (es), or null
   */
  public record Options(String language, String translateTo) {

    public Options(String language) {
      this(language, null);
    }
  }

  /** The outcome of an import: lessons queued and files skipped with the reason. */
  public record Result(List<Lesson> queued, List<String> skipped) {}

  private final LessonRepository lessons;
  private final JobQueue queue;
  private final FfmpegService ffmpeg;
  private final AppPaths paths;
  private final LessonEvents events;

  public ImportService(
      LessonRepository lessons,
      JobQueue queue,
      FfmpegService ffmpeg,
      AppPaths paths,
      LessonEvents events) {
    this.lessons = lessons;
    this.queue = queue;
    this.ffmpeg = ffmpeg;
    this.paths = paths;
    this.events = events;
  }

  /** Creates one lesson per supported file and queues it; files are processed in this order. */
  public Result importFiles(List<Path> files, long subjectId, Options options) {
    List<Lesson> queued = new ArrayList<>();
    List<String> skipped = new ArrayList<>();
    for (Path file : files) {
      if (!Files.isRegularFile(file)) {
        skipped.add(file.getFileName() + ": no se encontró el archivo");
        continue;
      }
      if (!FfmpegService.isSupported(file)) {
        skipped.add(file.getFileName() + ": formato no soportado");
        continue;
      }
      try {
        // The 16 kHz WAV and the AAC copy: about the original's size, never less than 100 MB.
        dev.voxnote.model.DiskSpace.require(
            paths.root(), Math.max(Files.size(file), 100_000_000L), "importar la clase");
      } catch (java.io.IOException e) {
        skipped.add(file.getFileName() + ": " + e.getMessage());
        continue;
      }
      Lesson lesson =
          lessons.create(
              new LessonRepository.NewLesson(
                  subjectId,
                  titleOf(file),
                  file.toAbsolutePath().toString(),
                  options.language(),
                  null,
                  options.translateTo()));
      queue.submit(lesson.id(), JobKind.PREPARE_AUDIO);
      events.onLessonChanged(lesson);
      queued.add(lesson);
    }
    return new Result(queued, skipped);
  }

  /** "clase_10-normalizacion.mp4" → "clase 10 normalizacion". */
  static String titleOf(Path file) {
    String name = file.getFileName().toString();
    int dot = name.lastIndexOf('.');
    String base = dot > 0 ? name.substring(0, dot) : name;
    String title = base.replace('_', ' ').replaceAll("\\s+", " ").strip();
    return title.isEmpty() ? "Clase sin título" : title;
  }

  /** The temporary WAV the engine reads for a lesson. */
  public Path wavFor(long lessonId) {
    return paths.tmp().resolve("lesson-" + lessonId + ".wav");
  }

  @Override
  public void run(Job job, JobContext context) throws Exception {
    long lessonId = Objects.requireNonNull(job.lessonId(), "lessonId");
    Lesson lesson = lessons.findById(lessonId).orElse(null);
    if (lesson == null) {
      return; // deleted while queued
    }
    setStatus(lessonId, LessonStatus.PREPARING);
    try {
      Path source = Path.of(lesson.sourcePath());
      Path playback = paths.media(lessonId).resolve("audio.m4a");
      FfmpegService.Prepared prepared =
          ffmpeg.prepare(
              source,
              wavFor(lessonId),
              playback,
              r -> {
                context.progress(r);
                events.onProgress(lessonId, r);
              },
              context::isCancelled);
      lessons.updateAudio(
          lessonId,
          playback.toString(),
          buildPeaks(prepared.wav(), lessonId),
          prepared.durationMs());
    } catch (java.util.concurrent.CancellationException e) {
      setStatus(lessonId, context.isShuttingDown() ? LessonStatus.QUEUED : LessonStatus.CANCELED);
      throw e;
    } catch (Exception e) {
      setStatus(lessonId, LessonStatus.FAILED);
      events.onFailed(lessonId, e.getMessage());
      throw e;
    }
    if (lesson.fromLink()) {
      dropDownload(lesson);
    }
    setStatus(lessonId, LessonStatus.QUEUED);
    queue.submit(lessonId, JobKind.TRANSCRIBE);
  }

  /**
   * A downloaded file is only needed to make the audio: once the playback copy exists it is deleted
   * to save space (a link can be downloaded again).
   */
  private void dropDownload(Lesson lesson) {
    if (lesson.sourcePath() == null || lesson.sourcePath().isBlank()) {
      return;
    }
    Path source = Path.of(lesson.sourcePath()).toAbsolutePath().normalize();
    Path dir = paths.media(lesson.id()).toAbsolutePath().normalize();
    if (source.startsWith(dir) && source.getFileName().toString().startsWith("download.")) {
      try {
        Files.deleteIfExists(source);
      } catch (IOException e) {
        LOG.warn("Could not delete the download of lesson {}", lesson.id(), e);
      }
    }
  }

  /** Writes the waveform peaks; a failure only costs the drawing, so it is not fatal. */
  private String buildPeaks(Path wav, long lessonId) {
    Path file = paths.media(lessonId).resolve("peaks.bin");
    try {
      WaveformBuilder.write(WaveformBuilder.fromWav(wav), file);
      return file.toString();
    } catch (Exception e) {
      LOG.warn("Could not build the waveform of lesson {}", lessonId, e);
      return "";
    }
  }

  /** Removes a lesson's media folder and temporary WAV. */
  public void deleteFiles(long lessonId) throws IOException {
    Files.deleteIfExists(wavFor(lessonId));
    Path dir = paths.media(lessonId);
    if (Files.isDirectory(dir)) {
      try (var files = Files.list(dir)) {
        for (Path f : files.toList()) {
          Files.deleteIfExists(f);
        }
      }
      Files.deleteIfExists(dir);
    }
  }

  private void setStatus(long lessonId, LessonStatus status) {
    lessons.updateStatus(lessonId, status);
    lessons.findById(lessonId).ifPresent(events::onLessonChanged);
  }
}
