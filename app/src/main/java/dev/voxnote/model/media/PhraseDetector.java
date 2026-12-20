package dev.voxnote.model.media;

import java.util.Arrays;

/**
 * Energy-based voice activity detection that cuts live audio into phrases of 2 to 15 s (ROADMAP
 * §9.4). Feed it samples in order; it calls back with each phrase, and with a partial snapshot
 * every few seconds while a long phrase is still being spoken, so the text can show up early.
 *
 * <p>Works on 30 ms frames. A frame is speech when its level is clearly above the background noise,
 * which is tracked while nobody speaks. A phrase starts after 90 ms of speech (with 300 ms of audio
 * before it, so the first syllable is not cut) and ends after 600 ms of silence once it lasts at
 * least 2 s, or at 15 s.
 */
public final class PhraseDetector {

  /** Receives phrases; called on the thread that feeds the detector. */
  public interface Listener {
    /**
     * A phrase, or a partial snapshot of one still in progress.
     *
     * @param startMs where the phrase starts in the recording
     * @param samples the phrase audio (a copy)
     * @param complete false for a partial snapshot; the complete phrase follows later
     */
    void onPhrase(long startMs, short[] samples, boolean complete);
  }

  static final int FRAME = 480; // 30 ms
  static final int START_FRAMES = 3; // 90 ms of speech opens a phrase
  static final int PRE_ROLL_FRAMES = 10; // 300 ms kept before it
  static final int END_SILENCE_FRAMES = 20; // 600 ms of silence closes it
  static final int LONG_SILENCE_FRAMES = 67; // 2 s: drop a too-short phrase
  static final int MIN_PHRASE_FRAMES = 67; // 2 s
  static final int MAX_PHRASE_FRAMES = 500; // 15 s: the buffer, and the default limit
  static final int MIN_LIMIT_FRAMES = 200; // 6 s: the shortest limit setLimits accepts
  static final int SHORT_PAUSE_FRAMES = 8; // 240 ms: enough to cut a phrase past 60 % of the limit
  static final int MIN_SPEECH_FRAMES = 17; // 0.5 s of speech for a phrase to count
  static final double MARGIN_DB = 10;
  static final double ABSOLUTE_MIN_DB = -55;

  private final Listener listener;
  private volatile int partialEveryFrames;
  private volatile int limitFrames = MAX_PHRASE_FRAMES;

  private final short[] frame = new short[FRAME];
  private int frameFill;
  private long framesSeen;

  private final short[] preRoll = new short[FRAME * PRE_ROLL_FRAMES];
  private int preRollFrames;

  private final short[] phrase = new short[FRAME * MAX_PHRASE_FRAMES];
  private int phraseFrames;
  private long phraseStartFrame = -1;
  private int speechFrames;
  private int silenceRun;
  private int speechRun;
  private int framesSincePartial;

  private double noiseDb = -60;
  private volatile double levelDb = -90;

  /**
   * @param partialEveryMs how often to send partial snapshots of a phrase in progress; 0 for never
   */
  public PhraseDetector(Listener listener, int partialEveryMs) {
    this.listener = listener;
    this.partialEveryFrames = partialEveryMs <= 0 ? Integer.MAX_VALUE : partialEveryMs / 30;
  }

  /**
   * Adjusts to how fast the engine is (any thread): phrases are cut at {@code maxPhraseMs} (6–15 s)
   * and partials sent every {@code partialEveryMs} (0 for none).
   */
  public void setLimits(int maxPhraseMs, int partialEveryMs) {
    limitFrames = Math.clamp(maxPhraseMs / 30, MIN_LIMIT_FRAMES, MAX_PHRASE_FRAMES);
    partialEveryFrames = partialEveryMs <= 0 ? Integer.MAX_VALUE : partialEveryMs / 30;
  }

  /** The current phrase limit in ms. */
  public int maxPhraseMs() {
    return limitFrames * 30;
  }

  /** The level of the last frame in dBFS, for a microphone meter. */
  public double levelDb() {
    return levelDb;
  }

  /** How much audio has been fed, in ms. */
  public long positionMs() {
    return (framesSeen * FRAME + frameFill) * 1000 / PcmSource.SAMPLE_RATE;
  }

  public void feed(short[] samples, int length) {
    for (int i = 0; i < length; i++) {
      frame[frameFill++] = samples[i];
      if (frameFill == FRAME) {
        onFrame();
        frameFill = 0;
      }
    }
  }

  /** Ends the stream: the phrase in progress is sent if it has enough speech. */
  public void flush() {
    if (phraseStartFrame >= 0 && speechFrames >= MIN_SPEECH_FRAMES) {
      emit(true);
    }
    reset();
  }

  private void onFrame() {
    double db = levelDb(frame);
    levelDb = db;
    boolean speech = db > Math.max(noiseDb + MARGIN_DB, ABSOLUTE_MIN_DB);
    if (!speech || phraseStartFrame < 0) {
      // Follow the background quickly down, slowly up.
      noiseDb = db < noiseDb ? noiseDb * 0.9 + db * 0.1 : noiseDb * 0.995 + db * 0.005;
    }
    framesSeen++;

    if (phraseStartFrame < 0) {
      speechRun = speech ? speechRun + 1 : 0;
      keepPreRoll();
      if (speechRun >= START_FRAMES) {
        // Open the phrase with the pre-roll (which already holds the speech frames).
        phraseFrames = 0;
        System.arraycopy(preRoll, 0, phrase, 0, preRollFrames * FRAME);
        phraseFrames = preRollFrames;
        phraseStartFrame = framesSeen - preRollFrames;
        speechFrames = speechRun;
        silenceRun = 0;
        framesSincePartial = 0;
        preRollFrames = 0;
      }
      return;
    }

    System.arraycopy(frame, 0, phrase, phraseFrames * FRAME, FRAME);
    phraseFrames++;
    framesSincePartial++;
    if (speech) {
      speechFrames++;
      silenceRun = 0;
    } else {
      silenceRun++;
    }

    int limit = limitFrames;
    if (phraseFrames >= limit) {
      emit(true);
      reset();
    } else if (phraseFrames >= limit * 6 / 10
        && silenceRun >= SHORT_PAUSE_FRAMES
        && speechFrames >= MIN_SPEECH_FRAMES) {
      emit(true); // a long phrase ends at a shorter pause rather than mid-word at the limit
      reset();
    } else if (silenceRun >= END_SILENCE_FRAMES
        && phraseFrames >= MIN_PHRASE_FRAMES
        && speechFrames >= MIN_SPEECH_FRAMES) {
      emit(true);
      reset();
    } else if (silenceRun >= LONG_SILENCE_FRAMES) {
      // A short burst followed by a long pause: a phrase if it had real speech, else noise.
      if (speechFrames >= MIN_SPEECH_FRAMES) {
        emit(true);
      }
      reset();
    } else if (framesSincePartial >= partialEveryFrames && silenceRun < END_SILENCE_FRAMES) {
      framesSincePartial = 0;
      emit(false);
    }
  }

  private void keepPreRoll() {
    if (preRollFrames == PRE_ROLL_FRAMES) {
      System.arraycopy(preRoll, FRAME, preRoll, 0, (PRE_ROLL_FRAMES - 1) * FRAME);
      preRollFrames--;
    }
    System.arraycopy(frame, 0, preRoll, preRollFrames * FRAME, FRAME);
    preRollFrames++;
  }

  private void emit(boolean complete) {
    // Trailing silence is not sent: it only costs time and invites made-up words.
    int frames =
        complete
            ? Math.max(1, phraseFrames - Math.min(silenceRun, phraseFrames - 1))
            : phraseFrames;
    frames = Math.min(phraseFrames, frames + (complete && silenceRun > 0 ? 7 : 0)); // keep 200 ms
    long startMs = phraseStartFrame * FRAME * 1000 / PcmSource.SAMPLE_RATE;
    listener.onPhrase(startMs, Arrays.copyOf(phrase, frames * FRAME), complete);
  }

  private void reset() {
    phraseStartFrame = -1;
    phraseFrames = 0;
    speechFrames = 0;
    silenceRun = 0;
    speechRun = 0;
    framesSincePartial = 0;
    preRollFrames = 0;
  }

  static double levelDb(short[] samples) {
    double sum = 0;
    for (short s : samples) {
      sum += (double) s * s;
    }
    double rms = Math.sqrt(sum / samples.length);
    return rms < 1 ? -90 : 20 * Math.log10(rms / 32768.0);
  }
}
