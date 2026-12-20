package dev.voxnote.model.domain;

import java.util.Arrays;
import java.util.Objects;

/**
 * Precomputed waveform of a lesson: the loudest sample of each slice of audio, 0..255.
 *
 * @param perSecond slices per second of audio
 * @param values one amplitude per slice, unsigned
 */
public record Peaks(int perSecond, byte[] values) {

  /** No audio yet (an empty waveform). */
  public static final Peaks EMPTY = new Peaks(50, new byte[0]);

  public Peaks {
    if (perSecond <= 0) {
      throw new IllegalArgumentException("perSecond must be > 0");
    }
    Objects.requireNonNull(values, "values");
  }

  public boolean isEmpty() {
    return values.length == 0;
  }

  /**
   * {@code count} bars of height 0..1 for drawing: each one is the loudest slice of its share of
   * the audio, scaled so the loudest bar of the lesson is 1. Short audio repeats slices.
   */
  public double[] bars(int count) {
    double[] out = new double[Math.max(0, count)];
    if (values.length == 0 || count <= 0) {
      return out;
    }
    int max = 1;
    for (byte v : values) {
      max = Math.max(max, v & 0xFF);
    }
    for (int i = 0; i < count; i++) {
      int from = (int) ((long) i * values.length / count);
      int to = (int) Math.max(from + 1, (long) (i + 1) * values.length / count);
      int peak = 0;
      for (int j = from; j < Math.min(to, values.length); j++) {
        peak = Math.max(peak, values[j] & 0xFF);
      }
      out[i] = (double) peak / max;
    }
    return out;
  }

  @Override
  public boolean equals(Object o) {
    return o instanceof Peaks p && p.perSecond == perSecond && Arrays.equals(p.values, values);
  }

  @Override
  public int hashCode() {
    return 31 * perSecond + Arrays.hashCode(values);
  }

  @Override
  public String toString() {
    return "Peaks[" + perSecond + "/s, " + values.length + "]";
  }
}
