package dev.voxnote.model.service;

import dev.voxnote.model.media.AudioPlayer;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.state.LessonState;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Plays the open lesson (ROADMAP §5.6, §9.5): play, pause, seek, ±10 s and speed. While playing it
 * reads the position every 200 ms, which moves the active paragraph, and stores it in {@code
 * last_position_ms} every 5 s, on pause and when the lesson is left ("Ibas en 12:30").
 */
public final class PlaybackService implements AutoCloseable {

  /** Speeds offered, slowest first; {@code [} and {@code ]} step through them. */
  public static final double[] RATES = {0.75, 1.0, 1.25, 1.5, 1.75, 2.0};

  public static final long JUMP_MS = 10_000;
  static final long SAVE_EVERY_MS = 5_000;

  private final AudioPlayer player;
  private final LessonRepository lessons;
  private final LessonState state;
  private final Duration tickEvery;
  private ScheduledExecutorService ticker;
  private ScheduledFuture<?> ticking;

  private long lessonId;
  private boolean playing;
  private long durationMs;
  private long savedMs = -1;
  private long sinceSaveMs;
  private double rate = 1.0;

  /**
   * @param tickEvery how often to read the position while playing; null to tick by hand ({@link
   *     #tick()}), for tests
   */
  public PlaybackService(
      AudioPlayer player, LessonRepository lessons, LessonState state, Duration tickEvery) {
    this.player = player;
    this.lessons = lessons;
    this.state = state;
    this.tickEvery = tickEvery;
  }

  /** Opens a lesson's audio at {@code fromMs}, paused. */
  public synchronized void load(long lessonId, Path audio, long durationMs, long fromMs) {
    unload();
    this.lessonId = lessonId;
    this.durationMs = durationMs;
    this.savedMs = fromMs;
    this.sinceSaveMs = 0;
    this.rate = 1.0;
    state.setPlayerError("");
    player.open(
        audio,
        new AudioPlayer.Listener() {
          @Override
          public void onReady(long ms) {
            synchronized (PlaybackService.this) {
              if (ms > 0) {
                PlaybackService.this.durationMs = ms;
              }
            }
            state.setDuration(ms);
          }

          @Override
          public void onEnd() {
            synchronized (PlaybackService.this) {
              setPlaying(false);
              save(player.positionMs());
            }
          }

          @Override
          public void onError(String message) {
            synchronized (PlaybackService.this) {
              setPlaying(false);
            }
            state.setPlayerError(message);
          }
        });
    player.setRate(rate);
    player.seek(fromMs);
    state.setRate(rate);
    state.setPosition(fromMs);
  }

  public synchronized boolean isLoaded() {
    return lessonId > 0;
  }

  public synchronized boolean isPlaying() {
    return playing;
  }

  public synchronized void play() {
    if (lessonId > 0 && !playing) {
      player.play();
      setPlaying(true);
    }
  }

  public synchronized void pause() {
    if (playing) {
      player.pause();
      setPlaying(false);
      tick();
      save(player.positionMs());
    }
  }

  public synchronized void toggle() {
    if (playing) {
      pause();
    } else {
      play();
    }
  }

  /** Jumps to {@code ms} (clamped to the audio) and shows it right away. */
  public synchronized void seek(long ms) {
    if (lessonId == 0) {
      return;
    }
    long target = clamp(ms);
    player.seek(target);
    state.setPosition(target);
    if (!playing) {
      save(target);
    }
  }

  public synchronized void back10() {
    seek(player.positionMs() - JUMP_MS);
  }

  public synchronized void forward10() {
    seek(player.positionMs() + JUMP_MS);
  }

  public synchronized void setRate(double value) {
    rate = Math.max(RATES[0], Math.min(RATES[RATES.length - 1], value));
    player.setRate(rate);
    state.setRate(rate);
  }

  public synchronized double rate() {
    return rate;
  }

  public synchronized void faster() {
    for (double r : RATES) {
      if (r > rate + 1e-9) {
        setRate(r);
        return;
      }
    }
  }

  public synchronized void slower() {
    for (int i = RATES.length - 1; i >= 0; i--) {
      if (RATES[i] < rate - 1e-9) {
        setRate(RATES[i]);
        return;
      }
    }
  }

  /** Reads the position into the state; every 5 s of playback it is also stored. */
  public synchronized void tick() {
    if (lessonId == 0) {
      return;
    }
    long pos = clamp(player.positionMs());
    state.setPosition(pos);
    if (playing) {
      sinceSaveMs += tickEvery == null ? 200 : tickEvery.toMillis();
      if (sinceSaveMs >= SAVE_EVERY_MS) {
        save(pos);
      }
    }
  }

  /** Stores the position and releases the audio (the lesson screen was left). */
  public synchronized void unload() {
    if (lessonId == 0) {
      return;
    }
    if (playing) {
      player.pause();
    }
    setPlaying(false);
    save(clamp(player.positionMs()));
    player.close();
    lessonId = 0;
  }

  @Override
  public synchronized void close() {
    unload();
    if (ticker != null) {
      ticker.shutdownNow();
      ticker = null;
    }
  }

  private void setPlaying(boolean value) {
    playing = value;
    state.setPlaying(value);
    if (tickEvery == null) {
      return;
    }
    if (value && ticking == null) {
      if (ticker == null) {
        ticker =
            Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("voxnote-playback").factory());
      }
      long ms = tickEvery.toMillis();
      ticking = ticker.scheduleAtFixedRate(this::tick, ms, ms, TimeUnit.MILLISECONDS);
    } else if (!value && ticking != null) {
      ticking.cancel(false);
      ticking = null;
    }
  }

  private void save(long ms) {
    sinceSaveMs = 0;
    if (lessonId > 0 && ms != savedMs) {
      lessons.updateLastPosition(lessonId, ms);
      savedMs = ms;
    }
  }

  private long clamp(long ms) {
    long max = durationMs > 0 ? durationMs : Long.MAX_VALUE;
    return Math.max(0, Math.min(max, ms));
  }
}
