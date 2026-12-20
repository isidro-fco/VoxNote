package dev.voxnote.model.service;

import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.jobs.JobContext;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.jobs.JobRunner;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.SegmentRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Transcribes lessons with {@code voxnote-asr} (ROADMAP §9.2). Runs TRANSCRIBE jobs: each segment
 * is stored as it arrives and passed on for the live view. A cancel keeps the segments obtained; a
 * restart starts over and drops partial segments so nothing is duplicated.
 */
public final class TranscriptionService implements JobRunner {

  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final JobQueue queue;
  private final AsrClient asr;
  private final FfmpegService ffmpeg;
  private final ImportService imports;
  private final Supplier<AsrSettings> settings;
  private final LessonEvents events;
  private final Consumer<String> notices;
  private final AtomicBoolean fallbackNoticed = new AtomicBoolean();

  /** Queues the study AI after a transcription; true if it did (the lesson keeps working). */
  private volatile java.util.function.LongPredicate afterTranscription = id -> false;

  public TranscriptionService(
      LessonRepository lessons,
      SegmentRepository segments,
      JobQueue queue,
      AsrClient asr,
      FfmpegService ffmpeg,
      ImportService imports,
      Supplier<AsrSettings> settings,
      LessonEvents events) {
    this(lessons, segments, queue, asr, ffmpeg, imports, settings, events, msg -> {});
  }

  /**
   * @param notices short messages for the user (a toast), e.g. the automatic device fallback
   */
  public TranscriptionService(
      LessonRepository lessons,
      SegmentRepository segments,
      JobQueue queue,
      AsrClient asr,
      FfmpegService ffmpeg,
      ImportService imports,
      Supplier<AsrSettings> settings,
      LessonEvents events,
      Consumer<String> notices) {
    this.notices = notices;
    this.lessons = lessons;
    this.segments = segments;
    this.queue = queue;
    this.asr = asr;
    this.ffmpeg = ffmpeg;
    this.imports = imports;
    this.settings = settings;
    this.events = events;
    // A job cancelled while still queued never runs: mark its lesson here.
    queue.addListener(j -> {
      if (j.status() == dev.voxnote.model.domain.JobStatus.CANCELED && j.lessonId() != null) {
        lessons
            .findById(j.lessonId())
            .filter(l -> l.status().isBusy())
            .ifPresent(l -> setStatus(l.id(), LessonStatus.CANCELED));
      }
    });
  }

  /** Called with the lesson id when a transcription ends; returns true if it queued more work. */
  public void setAfterTranscription(java.util.function.LongPredicate hook) {
    this.afterTranscription = hook;
  }

  private final java.util.Map<Long, AsrSettings> overrides =
      new java.util.concurrent.ConcurrentHashMap<>();

  /**
   * Queues a new transcription of a lesson with other settings than the chosen level, e.g. Máxima
   * to polish a live recording (ROADMAP §9.4). The old segments are replaced when it runs.
   */
  public Job startWith(long lessonId, AsrSettings settings) {
    overrides.put(lessonId, settings);
    return start(lessonId);
  }

  /** Queues a (re)transcription of a lesson whose audio is ready, e.g. "Continuar". */
  public Job start(long lessonId) {
    Lesson lesson =
        lessons
            .findById(lessonId)
            .orElseThrow(() -> new IllegalArgumentException("No existe la clase"));
    if (lesson.status().isBusy()) {
      throw new IllegalStateException("La clase ya está en proceso");
    }
    JobKind kind = lesson.audioPath().isEmpty() ? JobKind.PREPARE_AUDIO : JobKind.TRANSCRIBE;
    if (kind == JobKind.PREPARE_AUDIO && LinkImportService.needsDownload(lesson)) {
      kind = JobKind.DOWNLOAD; // a link that failed before its audio arrived (ADR-020)
    }
    lessons.updateStatus(lessonId, LessonStatus.QUEUED);
    lessons.findById(lessonId).ifPresent(events::onLessonChanged);
    return queue.submit(lessonId, kind);
  }

  public boolean cancel(long jobId) {
    return queue.cancel(jobId);
  }

  /** Cancels whatever work a lesson has queued or running; the segments obtained are kept. */
  public boolean cancelLesson(long lessonId) {
    return queue.cancelLesson(lessonId);
  }

  @Override
  public void run(Job job, JobContext context) throws Exception {
    long lessonId = Objects.requireNonNull(job.lessonId(), "lessonId");
    Lesson lesson = lessons.findById(lessonId).orElse(null);
    if (lesson == null) {
      return;
    }
    AsrSettings override = overrides.remove(lessonId);
    AsrSettings s = override != null ? override : settings.get();
    Path wav = imports.wavFor(lessonId);
    try {
      setStatus(lessonId, LessonStatus.TRANSCRIBING);
      segments.deleteByLesson(lessonId); // start over: no duplicates after a restart
      if (!Files.isRegularFile(wav)) {
        // The WAV is temporary; rebuild it from the playback copy (e.g. after a restart).
        ffmpeg.prepare(
            Path.of(lesson.audioPath()),
            wav,
            wav.resolveSibling("lesson-" + lessonId + "-replay.m4a"),
            r -> {},
            context::isCancelled);
        Files.deleteIfExists(wav.resolveSibling("lesson-" + lessonId + "-replay.m4a"));
      }
      AsrClient.Loaded loaded = asr.load(s.model(), s.devices(), s.threads(), s.gpuIndex());
      // ROADMAP §7.5: tell the user once per session that the graphics card was skipped.
      if (loaded.fellBack() && fallbackNoticed.compareAndSet(false, true)) {
        notices.accept("La tarjeta gráfica no está disponible; se transcribe con el procesador.");
      }
      if (context.isCancelled()) {
        throw new CancellationException();
      }
      AsrClient.Transcription t =
          asr.transcribe(
              wav,
              new AsrClient.Options(
                  lesson.language(), s.vadModel() != null, s.vadModel(), s.beamSize()),
              new AsrClient.Listener() {
                @Override
                public void onProgress(double ratio) {
                  context.progress(ratio);
                  events.onProgress(lessonId, ratio);
                }

                @Override
                public void onSegment(int idx, long startMs, long endMs, String text) {
                  Segment stored =
                      segments.insert(
                          Segment.of(lessonId, idx, startMs, Math.max(startMs, endMs), text));
                  events.onSegment(stored);
                }
              });
      context.onCancel(t::cancel);
      AsrClient.Result result;
      try {
        result = t.result().get();
      } catch (ExecutionException e) {
        throw e.getCause() instanceof Exception cause ? cause : e;
      }
      if (result.canceled()) {
        throw new CancellationException();
      }
      lessons.updateTranscription(
          lessonId, s.modelId(), loaded.device(), result.detectedLanguage());
      Files.deleteIfExists(wav);
      // Summary and review come next when the study model is installed (ROADMAP §9.2).
      if (!afterTranscription.test(lessonId)) {
        setStatus(lessonId, LessonStatus.READY);
      }
    } catch (CancellationException e) {
      setStatus(lessonId, context.isShuttingDown() ? LessonStatus.QUEUED : LessonStatus.CANCELED);
      throw e;
    } catch (Exception e) {
      setStatus(lessonId, LessonStatus.FAILED);
      events.onFailed(lessonId, e.getMessage());
      throw e;
    }
  }

  private void setStatus(long lessonId, LessonStatus status) {
    lessons.updateStatus(lessonId, status);
    lessons.findById(lessonId).ifPresent(events::onLessonChanged);
  }
}
