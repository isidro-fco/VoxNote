package dev.voxnote.model.media;

import java.io.IOException;

/** A stream of 16 kHz mono 16-bit samples, e.g. the microphone (ROADMAP §9.4). */
public interface PcmSource extends AutoCloseable {

  int SAMPLE_RATE = 16_000;

  /**
   * Blocks until some samples arrive and copies them into {@code buffer}.
   *
   * @return how many samples were read, or -1 at the end of the stream
   */
  int read(short[] buffer) throws IOException;

  /** A name to show, e.g. the microphone's. */
  String name();

  @Override
  void close();
}
