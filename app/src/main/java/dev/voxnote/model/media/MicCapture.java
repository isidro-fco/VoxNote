package dev.voxnote.model.media;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

/** The default microphone at 16 kHz mono 16-bit, through javax.sound (ROADMAP §9.4). */
public final class MicCapture implements PcmSource {

  private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

  private final TargetDataLine line;
  private byte[] bytes = new byte[0];
  private volatile boolean closed;

  private MicCapture(TargetDataLine line) {
    this.line = line;
  }

  /** Opens the default microphone. */
  public static MicCapture open() throws MediaException {
    DataLine.Info info = new DataLine.Info(TargetDataLine.class, FORMAT);
    if (!AudioSystem.isLineSupported(info)) {
      throw new MediaException("No se encontró un micrófono compatible.");
    }
    try {
      TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
      line.open(FORMAT, SAMPLE_RATE / 5 * 2); // 200 ms buffer
      line.start();
      return new MicCapture(line);
    } catch (LineUnavailableException | SecurityException | IllegalArgumentException e) {
      throw new MediaException(
          "No se pudo abrir el micrófono. Revisa que no lo esté usando otra aplicación y que"
              + " VoxNote tenga permiso.",
          e);
    }
  }

  @Override
  public int read(short[] buffer) throws IOException {
    if (closed) {
      return -1;
    }
    int need = buffer.length * 2;
    if (bytes.length < need) {
      bytes = new byte[need];
    }
    int n = line.read(bytes, 0, need);
    if (n <= 0) {
      return closed ? -1 : 0;
    }
    ByteBuffer.wrap(bytes, 0, n)
        .order(ByteOrder.LITTLE_ENDIAN)
        .asShortBuffer()
        .get(buffer, 0, n / 2);
    return n / 2;
  }

  @Override
  public String name() {
    return line.getLineInfo().toString();
  }

  @Override
  public void close() {
    closed = true;
    line.stop();
    line.flush();
    line.close();
  }
}
