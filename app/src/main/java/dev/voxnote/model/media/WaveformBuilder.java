package dev.voxnote.model.media;

import dev.voxnote.model.domain.Peaks;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Computes waveform peaks from the 16 kHz mono WAV made for the engines and stores them next to the
 * playback audio, so the lesson screen never decodes audio to draw the wave.
 *
 * <p>File format ({@code peaks.bin}, little endian): magic {@code VXPK}, int32 version (1), int32
 * slices per second, int32 count, then {@code count} unsigned bytes.
 */
public final class WaveformBuilder {

  /** 20 ms per slice: enough detail to zoom on a 1920 px wide window. */
  public static final int PER_SECOND = 50;

  private static final byte[] MAGIC = "VXPK".getBytes(StandardCharsets.US_ASCII);
  private static final int VERSION = 1;
  private static final int HEADER = 16;

  private WaveformBuilder() {}

  /** Reads a 16-bit PCM mono WAV and returns its peaks. */
  public static Peaks fromWav(Path wav) throws MediaException {
    try (InputStream in = new BufferedInputStream(Files.newInputStream(wav), 1 << 16)) {
      DataInputStream data = new DataInputStream(in);
      int sampleRate = seekData(data, wav);
      int perSlice = Math.max(1, sampleRate / PER_SECOND);
      java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
      byte[] buf = new byte[perSlice * 2];
      while (true) {
        int n = data.readNBytes(buf, 0, buf.length);
        if (n < 2) {
          break;
        }
        int peak = 0;
        for (int i = 0; i + 1 < n; i += 2) {
          int sample = (short) ((buf[i] & 0xFF) | (buf[i + 1] << 8));
          peak = Math.max(peak, Math.abs(sample));
        }
        out.write(Math.min(255, peak * 255 / 32767));
        if (n < buf.length) {
          break;
        }
      }
      return new Peaks(PER_SECOND, out.toByteArray());
    } catch (IOException e) {
      throw new MediaException("No se pudo leer el audio para la onda", e);
    }
  }

  /** Writes {@code peaks} atomically (a temp file renamed into place). */
  public static void write(Peaks peaks, Path file) throws IOException {
    Files.createDirectories(file.toAbsolutePath().getParent());
    Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
    ByteBuffer header = ByteBuffer.allocate(HEADER).order(ByteOrder.LITTLE_ENDIAN);
    header.put(MAGIC).putInt(VERSION).putInt(peaks.perSecond()).putInt(peaks.values().length);
    try (OutputStream out = Files.newOutputStream(tmp)) {
      out.write(header.array());
      out.write(peaks.values());
    }
    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }

  /** Reads a file written by {@link #write}. */
  public static Peaks read(Path file) throws IOException {
    byte[] all = Files.readAllBytes(file);
    if (all.length < HEADER) {
      throw new IOException("Archivo de onda incompleto");
    }
    ByteBuffer b = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
    byte[] magic = new byte[4];
    b.get(magic);
    int version = b.getInt();
    int perSecond = b.getInt();
    int count = b.getInt();
    if (!java.util.Arrays.equals(magic, MAGIC)
        || version != VERSION
        || count != all.length - HEADER) {
      throw new IOException("Archivo de onda no válido");
    }
    byte[] values = new byte[count];
    b.get(values);
    return new Peaks(perSecond, values);
  }

  /** Skips to the samples of the "data" chunk and returns the sample rate. */
  private static int seekData(DataInputStream in, Path wav) throws IOException {
    byte[] id = new byte[4];
    in.readFully(id);
    if (!"RIFF".equals(new String(id, StandardCharsets.US_ASCII))) {
      throw new IOException(wav.getFileName() + " no es un WAV");
    }
    in.skipNBytes(4);
    in.readFully(id);
    int sampleRate = 16000;
    try {
      while (true) {
        in.readFully(id);
        long size = Integer.toUnsignedLong(Integer.reverseBytes(in.readInt()));
        String chunk = new String(id, StandardCharsets.US_ASCII);
        if (chunk.equals("fmt ")) {
          byte[] fmt = in.readNBytes((int) size);
          ByteBuffer f = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN);
          short channels = f.getShort(2);
          sampleRate = f.getInt(4);
          short bits = f.getShort(14);
          if (channels != 1 || bits != 16) {
            throw new IOException("Se esperaba un WAV mono de 16 bits");
          }
          if ((size & 1) == 1) {
            in.skipNBytes(1);
          }
        } else if (chunk.equals("data")) {
          return sampleRate;
        } else {
          in.skipNBytes(size + (size & 1));
        }
      }
    } catch (EOFException e) {
      throw new IOException("El WAV no tiene datos de audio", e);
    }
  }
}
