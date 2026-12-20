package dev.voxnote.model.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.domain.Peaks;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WaveformBuilderTest {

  @TempDir Path dir;

  /** One second of silence, then one second at half volume, with an extra LIST chunk. */
  @Test
  void peaksFollowTheLoudnessOfEachSlice() throws Exception {
    short[] samples = new short[32000];
    for (int i = 16000; i < 32000; i++) {
      samples[i] = (short) ((i % 2 == 0 ? 1 : -1) * 16384);
    }
    Path wav = writeWav(dir.resolve("a.wav"), samples);

    Peaks peaks = WaveformBuilder.fromWav(wav);

    assertThat(peaks.perSecond()).isEqualTo(50);
    assertThat(peaks.values()).hasSize(100);
    assertThat(peaks.values()[0] & 0xFF).isZero();
    assertThat(peaks.values()[99] & 0xFF).isBetween(126, 128);
    double[] bars = peaks.bars(4);
    assertThat(bars).containsExactly(0, 0, 1, 1);
  }

  @Test
  void peaksSurviveAWriteAndRead() throws Exception {
    Peaks peaks = new Peaks(50, new byte[] {0, 10, (byte) 200, (byte) 255});
    Path file = dir.resolve("m/peaks.bin");
    WaveformBuilder.write(peaks, file);
    assertThat(WaveformBuilder.read(file)).isEqualTo(peaks);
  }

  @Test
  void aDamagedFileIsRejected() throws Exception {
    Path file = dir.resolve("bad.bin");
    Files.write(file, new byte[] {'V', 'X', 'P', 'K', 1, 0, 0, 0, 50, 0, 0, 0, 9, 0, 0, 0, 1});
    assertThatThrownBy(() -> WaveformBuilder.read(file)).isInstanceOf(IOException.class);
  }

  @Test
  void barsOfAShortAudioRepeatSlices() {
    assertThat(new Peaks(50, new byte[] {64, (byte) 128}).bars(4)).containsExactly(0.5, 0.5, 1, 1);
    assertThat(Peaks.EMPTY.bars(3)).containsExactly(0, 0, 0);
  }

  static Path writeWav(Path file, short[] samples) throws IOException {
    byte[] list = "LIST\4\0\0\0abcd".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    ByteBuffer b =
        ByteBuffer.allocate(12 + 24 + list.length + 8 + samples.length * 2)
            .order(ByteOrder.LITTLE_ENDIAN);
    b.put("RIFF".getBytes()).putInt(b.capacity() - 8).put("WAVE".getBytes());
    b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1);
    b.putInt(16000).putInt(32000).putShort((short) 2).putShort((short) 16);
    b.put(list);
    b.put("data".getBytes()).putInt(samples.length * 2);
    for (short s : samples) {
      b.putShort(s);
    }
    Files.write(file, b.array());
    return file;
  }
}
