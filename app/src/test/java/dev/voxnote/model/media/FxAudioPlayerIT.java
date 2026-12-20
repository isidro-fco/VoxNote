package dev.voxnote.model.media;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.testing.Fx;
import dev.voxnote.testing.Wait;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * Opt-in: plays the AAC copy that ffmpeg makes with JavaFX's MediaPlayer, the real playback path.
 * Run with {@code -Dvoxnote.it.media=/path/clase.mp4}.
 */
@EnabledIfSystemProperty(named = "voxnote.it.media", matches = ".+")
class FxAudioPlayerIT {

  @TempDir Path dir;

  @Test
  void playsSeeksAndChangesSpeed() throws Exception {
    Fx.start();
    Path source = Path.of(System.getProperty("voxnote.it.media"));
    FfmpegService ffmpeg = new FfmpegService(FfmpegService.locate(null).orElse(Path.of("ffmpeg")));
    FfmpegService.Prepared prepared =
        ffmpeg.prepare(
            source, dir.resolve("a.wav"), dir.resolve("audio.m4a"), r -> {}, () -> false);

    FxAudioPlayer player = new FxAudioPlayer();
    AtomicLong duration = new AtomicLong(-1);
    AtomicReference<String> error = new AtomicReference<>();
    player.open(
        prepared.playback(),
        new AudioPlayer.Listener() {
          @Override
          public void onReady(long ms) {
            duration.set(ms);
          }

          @Override
          public void onEnd() {}

          @Override
          public void onError(String message) {
            error.set(message);
          }
        });
    player.seek(60_000); // before ready: applied once it is
    Wait.until(Duration.ofSeconds(15), () -> duration.get() >= 0 || error.get() != null);
    assertThat(error.get()).isNull();
    assertThat(duration.get())
        .isCloseTo(prepared.durationMs(), org.assertj.core.data.Offset.offset(500L));

    player.setRate(1.5);
    player.play();
    Thread.sleep(2_000);
    long pos = player.positionMs();
    System.out.println("position after 2 s at 1.5x from 60 s: " + pos);
    assertThat(pos).isBetween(61_500L, 64_500L);
    player.pause();
    player.seek(10_000); // after the first play, seeks apply right away
    Thread.sleep(500);
    assertThat(player.positionMs()).isBetween(9_500L, 10_500L);
    player.close();
  }
}
