package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.media.MediaException;
import dev.voxnote.model.media.PcmSource;
import dev.voxnote.model.media.PhraseDetector;
import dev.voxnote.model.media.WavFiles;
import dev.voxnote.model.media.WaveformBuilder;
import dev.voxnote.model.repository.BookmarkRepository;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.SubjectRepository;
import dev.voxnote.model.state.LiveState;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongPredicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Live recording (ROADMAP §9.4): microphone → phrases of 2–15 s (Java VAD) → {@code live_chunk} →
 * text on screen within seconds. Stopping saves the whole recording as a lesson, optionally
 * polishes it with Máxima and queues the summary.
 *
 * <p>Live has priority (§11.2): the job queue is held while recording, and live phrases go to their
 * own {@code voxnote-asr} process, so a file being transcribed never blocks them.
 */
public final class LiveSessionService {

  private static final Logger LOG = LoggerFactory.getLogger(LiveSessionService.class);
  private static final DateTimeFormatter TITLE =
      DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.forLanguageTag("es-MX"));

  /** A partial update of the phrase in progress every 3 s keeps long phrases readable. */
  static final int PARTIAL_EVERY_MS = 3000;

  /** The longest a phrase may take to transcribe, so its text arrives within ~3 s. */
  static final double PHRASE_BUDGET_MS = 2_300;

  /** Partials only when the engine has spare time: under 0.12 s per second of audio. */
  static final double PARTIALS_BELOW = 0.12;

  /** Before the first phrase: a processor running small (Fase 3 benchmark, RTF 0.25 short). */
  static final double FIRST_GUESS = 0.25;

  /** Opens the microphone (a file in tests). */
  @FunctionalInterface
  public interface SourceFactory {
    PcmSource open() throws MediaException;
  }

  private final LessonRepository lessons;
  private final SegmentRepository segments;
  private final SubjectRepository subjects;
  private final BookmarkRepository bookmarks;
  private final JobQueue queue;
  private final AsrClient asr;
  private final Runnable releaseEngine;
  private final FfmpegService ffmpeg;
  private final ImportService imports;
  private final TranscriptionService transcription;
  private final Supplier<AsrSettings> liveSettings;
  private final Supplier<Optional<AsrSettings>> polishSettings;
  private final AppPaths paths;
  private final SourceFactory sources;
  private final LessonEvents events;
  private final LiveState state;
  private final Clock clock;
  private final ZoneId zone;
  private volatile LongPredicate afterTranscription = id -> false;

  private Session session;

  public LiveSessionService(
      LessonRepository lessons,
      SegmentRepository segments,
      SubjectRepository subjects,
      BookmarkRepository bookmarks,
      JobQueue queue,
      AsrClient asr,
      Runnable releaseEngine,
      FfmpegService ffmpeg,
      ImportService imports,
      TranscriptionService transcription,
      Supplier<AsrSettings> liveSettings,
      Supplier<Optional<AsrSettings>> polishSettings,
      AppPaths paths,
      SourceFactory sources,
      LessonEvents events,
      LiveState state,
      Clock clock,
      ZoneId zone) {
    this.lessons = lessons;
    this.segments = segments;
    this.subjects = subjects;
    this.bookmarks = bookmarks;
    this.queue = queue;
    this.asr = asr;
    this.releaseEngine = releaseEngine;
    this.ffmpeg = ffmpeg;
    this.imports = imports;
    this.transcription = transcription;
    this.liveSettings = liveSettings;
    this.polishSettings = polishSettings;
    this.paths = paths;
    this.sources = sources;
    this.events = events;
    this.state = state;
    this.clock = clock;
    this.zone = zone;
  }

  /** Called with the lesson id once it is saved; returns true if it queued the summary. */
  public void setAfterTranscription(LongPredicate hook) {
    this.afterTranscription = hook;
  }

  public synchronized boolean isRecording() {
    return session != null && !session.stopping;
  }

  /** The lesson being recorded, or 0. */
  public synchronized long lessonId() {
    return session == null ? 0 : session.lessonId;
  }

  /**
   * Starts recording a class of {@code subjectId} in {@code language} (null: detect).
   *
   * @return the new lesson's id
   * @throws IllegalStateException with a message for the user
   */
  public synchronized long start(long subjectId, String language) {
    if (session != null) {
      throw new IllegalStateException("Ya hay una grabación en curso.");
    }
    AsrSettings settings = liveSettings.get(); // throws when no speech model is installed
    try {
      // Raw audio is 115 MB an hour; room for a long class plus its AAC copy.
      dev.voxnote.model.DiskSpace.require(paths.root(), 300_000_000L, "grabar la clase");
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e.getMessage(), e);
    }
    PcmSource source;
    try {
      source = sources.open();
    } catch (MediaException e) {
      throw new IllegalStateException(e.getMessage(), e);
    }
    String title = "Clase en vivo · " + TITLE.format(clock.instant().atZone(zone));
    Lesson lesson = lessons.create(new NewLesson(subjectId, title, null, language));
    lessons.updateStatus(lesson.id(), LessonStatus.TRANSCRIBING);
    lessons.findById(lesson.id()).ifPresent(events::onLessonChanged);
    String subject =
        subjects.findAll().stream()
            .filter(s -> s.id() == subjectId)
            .map(Subject::name)
            .findFirst()
            .orElse("");
    queue.hold();
    session = new Session(lesson.id(), language, source, settings);
    state.started(lesson.id(), title, subject, polishSettings.get().isPresent());
    session.begin();
    return lesson.id();
  }

  /** "Marcar momento" (Espacio): a bookmark at the current minute of the recording. */
  public synchronized void mark() {
    if (session == null || session.stopping) {
      return;
    }
    Session s = session;
    long at = s.detector.positionMs();
    Long segmentId = s.lastSegmentId;
    bookmarks.insert(s.lessonId, segmentId, at, BookmarkTag.MARK);
    state.marked(s.marks.incrementAndGet());
  }

  /**
   * Stops recording; the rest runs in the background: the last phrases are transcribed, the audio
   * is saved and, if asked and installed, the class is polished with Máxima.
   */
  public synchronized void stop(boolean polish) {
    if (session == null || session.stopping) {
      return;
    }
    Session s = session;
    s.stopping = true;
    state.stopping();
    Thread.ofPlatform().name("voxnote-live-save").daemon().start(() -> finish(s, polish));
  }

  /** Waits until a stop finished saving; for tests and shutdown. */
  public void awaitIdle(long timeoutMs) throws InterruptedException {
    long end = System.currentTimeMillis() + timeoutMs;
    while (System.currentTimeMillis() < end) {
      synchronized (this) {
        if (session == null) {
          return;
        }
      }
      Thread.sleep(50);
    }
  }

  /**
   * Live recordings interrupted by a crash or power loss: the raw audio on disk becomes the
   * lesson's audio, with the text that was already saved. Call once at startup.
   */
  public void recover() {
    for (Lesson l : lessons.findRecent(Integer.MAX_VALUE)) {
      Path raw = paths.media(l.id()).resolve("live.pcm");
      if (l.status() == LessonStatus.TRANSCRIBING && l.audioPath().isEmpty() && Files.exists(raw)) {
        LOG.info("Recovering interrupted live recording {}", l.id());
        try {
          saveAudio(l.id(), raw);
          setStatus(l.id(), LessonStatus.READY);
        } catch (Exception e) {
          LOG.warn("Could not recover live recording {}", l.id(), e);
          setStatus(l.id(), LessonStatus.FAILED);
        }
      }
    }
  }

  // ---- stopping ----

  private void finish(Session s, boolean polish) {
    String message;
    try {
      s.end();
      saveAudio(s.lessonId, s.raw);
      Optional<AsrSettings> polishWith = polish ? polishSettings.get() : Optional.empty();
      queue.release();
      if (polishWith.isPresent()) {
        lessons.updateStatus(s.lessonId, LessonStatus.READY); // not busy, so it can be queued
        transcription.startWith(s.lessonId, polishWith.get());
        message = "Clase guardada. Se está puliendo el texto con el nivel Máxima.";
      } else if (!s.modelReady) {
        // The speech model never loaded during the recording: transcribe the whole audio now.
        lessons.updateStatus(s.lessonId, LessonStatus.READY);
        transcription.start(s.lessonId);
        message = "Clase guardada. Se está transcribiendo.";
      } else {
        Files.deleteIfExists(imports.wavFor(s.lessonId));
        if (!afterTranscription.test(s.lessonId)) {
          setStatus(s.lessonId, LessonStatus.READY);
        }
        message = "Clase guardada.";
      }
    } catch (Exception e) {
      LOG.warn("Saving live recording {} failed", s.lessonId, e);
      queue.release();
      setStatus(s.lessonId, LessonStatus.FAILED);
      events.onFailed(s.lessonId, "No se pudo guardar la grabación: " + e.getMessage());
      message = "No se pudo guardar la grabación: " + e.getMessage();
    } finally {
      releaseEngine.run();
      synchronized (this) {
        session = null;
      }
    }
    state.finished(message);
  }

  /** raw PCM → WAV for the engine (kept for a polish pass) + AAC copy + waveform. */
  private void saveAudio(long lessonId, Path raw) throws IOException, MediaException {
    Path folder = paths.media(lessonId);
    Path recording = folder.resolve("live.wav");
    WavFiles.wrapRaw(raw, recording);
    Path playback = folder.resolve("audio.m4a");
    FfmpegService.Prepared prepared =
        ffmpeg.prepare(recording, imports.wavFor(lessonId), playback, r -> {}, () -> false);
    String peaks = "";
    try {
      Path file = folder.resolve("peaks.bin");
      WaveformBuilder.write(WaveformBuilder.fromWav(prepared.wav()), file);
      peaks = file.toString();
    } catch (Exception e) {
      LOG.warn("Could not build the waveform of live lesson {}", lessonId, e);
    }
    lessons.updateAudio(lessonId, playback.toString(), peaks, prepared.durationMs());
    Files.deleteIfExists(recording);
    Files.deleteIfExists(raw);
  }

  private void setStatus(long lessonId, LessonStatus status) {
    lessons.updateStatus(lessonId, status);
    lessons.findById(lessonId).ifPresent(events::onLessonChanged);
  }

  // ---- one recording ----

  private final class Session {
    final long lessonId;
    final String language;
    final PcmSource source;
    final AsrSettings settings;
    final Path raw;
    final PhraseDetector detector;
    final ExecutorService phrases =
        Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("voxnote-live-asr").daemon().factory());
    final AtomicInteger pending = new AtomicInteger();
    final AtomicInteger marks = new AtomicInteger();
    final AtomicInteger chunkSeq = new AtomicInteger();
    volatile boolean stopping;
    volatile Long lastSegmentId;
    volatile boolean modelReady;
    int nextIdx;
    Thread capture;
    OutputStream rawOut;

    Session(long lessonId, String language, PcmSource source, AsrSettings settings) {
      this.lessonId = lessonId;
      this.language = language;
      this.source = source;
      this.settings = settings;
      this.raw = paths.media(lessonId).resolve("live.pcm");
      this.detector = new PhraseDetector(this::onPhrase, 0);
      applyLimits();
    }

    /** ms of work per ms of audio, smoothed over the last phrases. */
    private double speed = FIRST_GUESS;

    private boolean measured;

    /** Fits the phrase length and the partials to the engine's speed (ROADMAP §9.4: ≤ 3 s). */
    void adapt(double sample) {
      speed = measured ? 0.7 * speed + 0.3 * sample : sample;
      measured = true;
      applyLimits();
    }

    private void applyLimits() {
      int maxMs = (int) Math.clamp(PHRASE_BUDGET_MS / speed, 6_000, 15_000);
      detector.setLimits(maxMs, speed < PARTIALS_BELOW ? PARTIAL_EVERY_MS : 0);
    }

    void begin() {
      // The model loads while the first words are already being captured.
      phrases.execute(() -> {
        try {
          AsrClient.Loaded loaded =
              asr.load(
                  settings.model(), settings.devices(), settings.threads(), settings.gpuIndex());
          modelReady = true;
          state.modelReady(loaded.deviceName());
        } catch (RuntimeException e) {
          LOG.warn("Live model failed to load", e);
          state.say(
              "No se pudo cargar el modelo de voz: "
                  + e.getMessage()
                  + ". La grabación sigue; el texto se obtendrá al detenerla.");
        }
      });
      capture = Thread.ofPlatform().name("voxnote-live-capture").daemon().start(this::captureLoop);
    }

    private void captureLoop() {
      short[] buffer = new short[PcmSource.SAMPLE_RATE / 10]; // 100 ms
      try {
        Files.createDirectories(raw.getParent());
        rawOut = new BufferedOutputStream(Files.newOutputStream(raw), 1 << 16);
        long lastTick = 0;
        while (!stopping) {
          int n = source.read(buffer);
          if (n < 0) {
            break;
          }
          if (n == 0) {
            continue;
          }
          rawOut.write(WavFiles.bytes(buffer, n));
          detector.feed(buffer, n);
          long now = detector.positionMs();
          if (now - lastTick >= 200) {
            lastTick = now;
            rawOut.flush(); // a crash loses at most a fraction of a second
            state.tick(now, meter(detector.levelDb()));
          }
        }
        detector.flush();
      } catch (IOException e) {
        LOG.warn("Live capture failed", e);
        state.say("Se perdió la entrada del micrófono: " + e.getMessage());
      } finally {
        try {
          if (rawOut != null) {
            rawOut.close();
          }
        } catch (IOException e) {
          LOG.warn("Could not close the live recording", e);
        }
      }
    }

    private void onPhrase(long startMs, short[] samples, boolean complete) {
      if (!complete && (pending.get() > 0 || !modelReady)) {
        return; // a partial is only useful when it can be shown right away
      }
      long endedAt = System.nanoTime();
      pending.incrementAndGet();
      phrases.execute(() -> {
        try {
          transcribe(startMs, samples, complete, endedAt);
        } finally {
          pending.decrementAndGet();
        }
      });
    }

    private void transcribe(long startMs, short[] samples, boolean complete, long endedAt) {
      if (!modelReady) {
        return; // the model never loaded; the text comes when the recording is polished
      }
      Path wav =
          paths.tmp().resolve("live-" + lessonId + "-" + chunkSeq.incrementAndGet() + ".wav");
      try {
        WavFiles.write(wav, samples, 0, samples.length);
        long began = System.nanoTime();
        List<AsrClient.LiveSegment> result =
            asr.liveChunk(wav, startMs, complete, language).get(60, TimeUnit.SECONDS);
        long audioMs = samples.length * 1000L / PcmSource.SAMPLE_RATE;
        if (complete && audioMs > 0) {
          adapt((System.nanoTime() - began) / 1e6 / audioMs);
        }
        if (!complete) {
          state.setPartial(
              String.join(" ", result.stream().map(AsrClient.LiveSegment::text).toList()));
          return;
        }
        long delay = (System.nanoTime() - endedAt) / 1_000_000;
        List<Segment> stored = new ArrayList<>();
        for (AsrClient.LiveSegment ls : result) {
          if (ls.text().isBlank()) {
            continue;
          }
          Segment seg =
              segments.insert(Segment.of(lessonId, nextIdx++, ls.startMs(), ls.endMs(), ls.text()));
          stored.add(seg);
          lastSegmentId = seg.id();
        }
        for (Segment seg : stored) {
          events.onSegment(seg);
        }
        if (stored.isEmpty()) {
          state.setPartial("");
        } else {
          state.addPhrase(stored, delay);
        }
      } catch (Exception e) {
        LOG.warn("Live phrase at {} ms failed: {}", startMs, e.toString());
      } finally {
        try {
          Files.deleteIfExists(wav);
        } catch (IOException e) {
          LOG.debug("Could not delete {}", wav, e);
        }
      }
    }

    /** Stops capturing and waits for the phrases still being transcribed. */
    void end() throws InterruptedException {
      source.close();
      if (capture != null) {
        capture.join(5000);
      }
      phrases.shutdown();
      if (!phrases.awaitTermination(2, TimeUnit.MINUTES)) {
        phrases.shutdownNow();
      }
    }
  }

  /** dBFS → [0, 1] for the meter: -60 dB is silent, -10 dB is full. */
  static double meter(double db) {
    return Math.clamp((db + 60) / 50, 0, 1);
  }
}
