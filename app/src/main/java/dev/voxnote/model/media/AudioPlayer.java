package dev.voxnote.model.media;

import java.nio.file.Path;

/**
 * Plays a lesson's audio. {@link FxAudioPlayer} wraps JavaFX's {@code MediaPlayer}; tests use a
 * fake. Calls may come from any thread.
 */
public interface AudioPlayer {

  /** Events from the player, delivered on any thread. */
  interface Listener {
    void onReady(long durationMs);

    void onEnd();

    void onError(String message);
  }

  /** Opens a file; {@link Listener#onReady} or {@link Listener#onError} follows. */
  void open(Path file, Listener listener);

  void play();

  void pause();

  /** Moves to {@code ms}; before the player is ready it is applied once it is. */
  void seek(long ms);

  /** 0.5 to 2.0. */
  void setRate(double rate);

  long positionMs();

  /** Stops and releases the audio. The player can be opened again. */
  void close();
}
