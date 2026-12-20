package dev.voxnote.model.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real ffmpeg; skipped where it is not installed. */
class FfmpegServiceTest {

  private static FfmpegService ffmpeg;

  @TempDir Path dir;

  @BeforeAll
  static void locate() {
    ffmpeg = FfmpegService.locate(null).map(FfmpegService::new).orElse(null);
  }

  /** A video with a 3 s tone, made by ffmpeg itself. */
  private Path sampleVideo(String name, double seconds) throws Exception {
    assumeTrue(ffmpeg != null, "ffmpeg not installed");
    Path out = dir.resolve(name);
    Process p =
        new ProcessBuilder(
                ffmpeg.binary().toString(),
                "-loglevel",
                "error",
                "-y",
                "-f",
                "lavfi",
                "-i",
                "sine=frequency=440:duration=" + seconds + ":sample_rate=44100",
                "-f",
                "lavfi",
                "-i",
                "color=c=gray:s=64x64:d=" + seconds,
                "-ac",
                "2",
                "-shortest",
                out.toString())
            .redirectErrorStream(true)
            .start();
    assertThat(p.waitFor()).isZero();
    return out;
  }

  @Test
  void convertsAVideoToA16kMonoWavAndAPlaybackCopy() throws Exception {
    Path video = sampleVideo("clase.mp4", 3);
    List<Double> progress = new CopyOnWriteArrayList<>();
    FfmpegService.Prepared prepared =
        ffmpeg.prepare(
            video,
            dir.resolve("tmp/a.wav"),
            dir.resolve("media/a.m4a"),
            progress::add,
            () -> false);

    assertThat(prepared.durationMs()).isBetween(2900L, 3100L);
    assertThat(prepared.playback()).isNotEmptyFile();
    byte[] header = Files.readAllBytes(prepared.wav());
    assertThat(new String(header, 0, 4)).isEqualTo("RIFF");
    // fmt chunk: channels at 22, sample rate at 24
    assertThat(header[22]).isEqualTo((byte) 1);
    assertThat((header[24] & 0xff) | (header[25] & 0xff) << 8).isEqualTo(16000);
    assertThat(progress).isNotEmpty().last().isEqualTo(1.0);
  }

  @Test
  void cancellingStopsAndDeletesTheOutputs() throws Exception {
    Path video = sampleVideo("larga.mp4", 120);
    Path wav = dir.resolve("b.wav");
    Path m4a = dir.resolve("b.m4a");
    assertThatThrownBy(() -> ffmpeg.prepare(video, wav, m4a, r -> {}, () -> true))
        .isInstanceOf(CancellationException.class);
    assertThat(wav).doesNotExist();
    assertThat(m4a).doesNotExist();
  }

  @Test
  void aFileWithoutAudioGivesAClearMessage() throws Exception {
    assumeTrue(ffmpeg != null, "ffmpeg not installed");
    Path text = Files.writeString(dir.resolve("notas.mp3"), "esto no es audio");
    assertThatThrownBy(() ->
            ffmpeg.prepare(text, dir.resolve("c.wav"), dir.resolve("c.m4a"), r -> {}, () -> false))
        .isInstanceOf(MediaException.class)
        .hasMessageContaining("notas.mp3");
  }

  @Test
  void knowsTheSupportedExtensions() {
    assertThat(FfmpegService.isSupported(Path.of("Clase 1.MP4"))).isTrue();
    assertThat(FfmpegService.isSupported(Path.of("audio.opus"))).isTrue();
    assertThat(FfmpegService.isSupported(Path.of("notas.pdf"))).isFalse();
    assertThat(FfmpegService.isSupported(Path.of("sinextension"))).isFalse();
  }
}
