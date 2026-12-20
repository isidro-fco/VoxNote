package dev.voxnote.model.media;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Small helpers for 16 kHz mono 16-bit WAV and raw PCM files. */
public final class WavFiles {

  private WavFiles() {}

  /** Writes {@code samples} as a WAV file the engine can read. */
  public static void write(Path file, short[] samples, int offset, int length) throws IOException {
    Files.createDirectories(file.toAbsolutePath().getParent());
    ByteBuffer data = ByteBuffer.allocate(44 + length * 2).order(ByteOrder.LITTLE_ENDIAN);
    header(data, length * 2L);
    for (int i = 0; i < length; i++) {
      data.putShort(samples[offset + i]);
    }
    Files.write(file, data.array());
  }

  /** Turns a raw little-endian PCM file into a WAV file next to it. */
  public static void wrapRaw(Path raw, Path wav) throws IOException {
    long size = Files.size(raw) & ~1L;
    ByteBuffer head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
    header(head, size);
    try (OutputStream out = Files.newOutputStream(wav);
        FileChannel in = FileChannel.open(raw, StandardOpenOption.READ)) {
      out.write(head.array());
      ByteBuffer buf = ByteBuffer.allocate(1 << 16);
      long left = size;
      while (left > 0) {
        buf.clear();
        if (left < buf.capacity()) {
          buf.limit((int) left);
        }
        int n = in.read(buf);
        if (n < 0) {
          break;
        }
        out.write(buf.array(), 0, n);
        left -= n;
      }
    }
  }

  /** Little-endian bytes of samples, for appending to a raw PCM file. */
  public static byte[] bytes(short[] samples, int length) {
    ByteBuffer b = ByteBuffer.allocate(length * 2).order(ByteOrder.LITTLE_ENDIAN);
    for (int i = 0; i < length; i++) {
      b.putShort(samples[i]);
    }
    return b.array();
  }

  private static void header(ByteBuffer b, long dataBytes) {
    b.put(new byte[] {'R', 'I', 'F', 'F'});
    b.putInt((int) (36 + dataBytes));
    b.put(new byte[] {'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
    b.putInt(16);
    b.putShort((short) 1); // PCM
    b.putShort((short) 1); // mono
    b.putInt(PcmSource.SAMPLE_RATE);
    b.putInt(PcmSource.SAMPLE_RATE * 2);
    b.putShort((short) 2);
    b.putShort((short) 16);
    b.put(new byte[] {'d', 'a', 't', 'a'});
    b.putInt((int) dataBytes);
  }
}
