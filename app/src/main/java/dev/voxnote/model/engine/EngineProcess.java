package dev.voxnote.model.engine;

import java.io.IOException;

/** A running engine: lines in, lines out. Real processes and test fakes implement it. */
public interface EngineProcess extends AutoCloseable {

  /** Writes one line (a command) to the engine's stdin. */
  void send(String line) throws IOException;

  /** Blocks for the next stdout line; null at end of stream (the engine exited). */
  String readLine() throws IOException;

  boolean isAlive();

  /** Kills the engine if it is still running. */
  @Override
  void close();

  /** Starts engine processes. */
  @FunctionalInterface
  interface Launcher {
    EngineProcess start() throws IOException;
  }
}
