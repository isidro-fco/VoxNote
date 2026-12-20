package dev.voxnote.model.media;

import java.nio.file.Files;
import java.nio.file.Path;
import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link AudioPlayer} on JavaFX's {@code MediaPlayer} (ROADMAP §5.6). Every call is moved to the FX
 * thread, where the player is owned; the position is read from a volatile copy.
 */
public final class FxAudioPlayer implements AudioPlayer {

  private static final Logger LOG = LoggerFactory.getLogger(FxAudioPlayer.class);

  private MediaPlayer player;
  private volatile long position;
  private volatile long pendingSeek = -1;
  private volatile double rate = 1.0;
  private volatile boolean ready;

  @Override
  public void open(Path file, Listener listener) {
    // Reset on the caller's thread, so a seek() right after open() is not lost.
    ready = false;
    pendingSeek = -1;
    position = 0;
    fx(() -> {
      disposePlayer();
      if (!Files.isRegularFile(file)) {
        listener.onError("No se encontró el audio de la clase.");
        return;
      }
      try {
        Media media = new Media(file.toUri().toString());
        MediaPlayer p = new MediaPlayer(media);
        player = p;
        p.setOnReady(() -> {
          if (player != p) {
            return;
          }
          ready = true;
          p.setRate(rate);
          if (pendingSeek >= 0) {
            p.seek(Duration.millis(pendingSeek));
            position = pendingSeek;
            pendingSeek = -1;
          }
          listener.onReady((long) media.getDuration().toMillis());
        });
        p.setOnEndOfMedia(() -> {
          p.pause();
          listener.onEnd();
        });
        p.setOnError(() -> {
          LOG.warn("Playback error for {}", file, p.getError());
          listener.onError("No se pudo reproducir el audio de la clase.");
        });
        p.currentTimeProperty()
            .addListener((obs, old, now) -> {
              if (player == p && pendingSeek < 0) {
                position = (long) now.toMillis();
              }
            });
      } catch (RuntimeException e) {
        LOG.warn("Cannot open {}", file, e);
        listener.onError("Este sistema no puede reproducir el audio de la clase.");
      }
    });
  }

  @Override
  public void play() {
    fx(() -> {
      if (player != null) {
        player.play();
      }
    });
  }

  @Override
  public void pause() {
    fx(() -> {
      if (player != null) {
        player.pause();
      }
    });
  }

  @Override
  public void seek(long ms) {
    long target = Math.max(0, ms);
    position = target;
    if (!ready) {
      pendingSeek = target;
      return;
    }
    fx(() -> {
      if (player != null) {
        player.seek(Duration.millis(target));
      }
    });
  }

  @Override
  public void setRate(double newRate) {
    rate = newRate;
    fx(() -> {
      if (player != null) {
        player.setRate(newRate);
      }
    });
  }

  @Override
  public long positionMs() {
    return pendingSeek >= 0 ? pendingSeek : position;
  }

  @Override
  public void close() {
    ready = false;
    pendingSeek = -1;
    fx(this::disposePlayer);
  }

  private void disposePlayer() {
    if (player != null) {
      player.dispose();
      player = null;
    }
  }

  private static void fx(Runnable r) {
    if (Platform.isFxApplicationThread()) {
      r.run();
    } else {
      Platform.runLater(r);
    }
  }
}
