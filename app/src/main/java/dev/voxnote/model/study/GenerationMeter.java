package dev.voxnote.model.study;

import java.util.function.LongSupplier;

/**
 * Real progress of one LLM generation, from the engine's events (ADR-015): while it reads the
 * prompt, the share read; while it writes, the tokens written against the expected length. Gives
 * the fraction of the step done, a line for the user and the last words written. Not thread safe.
 */
public final class GenerationMeter {

  /** Share of a step given to reading the prompt; writing is the rest. */
  static final double READING = 0.3;

  private final int expectedTokens;
  private final LongSupplier clock;
  private final JsonTextTail tail = new JsonTextTail(110);
  private double read;
  private int tokens;
  private long firstTokenAt = -1;

  /**
   * @param expectedTokens a typical length of the answer, for the progress bar
   * @param clock milliseconds (replaceable in tests)
   */
  public GenerationMeter(int expectedTokens, LongSupplier clock) {
    this.expectedTokens = Math.max(1, expectedTokens);
    this.clock = clock;
  }

  /** A progress event of the engine: share of the prompt read. */
  public void onRead(double ratio) {
    read = Math.max(read, Math.min(1, Math.max(0, ratio)));
  }

  /** A token event of the engine. */
  public void onToken(String text) {
    if (tokens == 0) {
      firstTokenAt = clock.getAsLong();
      read = 1;
    }
    tokens++;
    tail.feed(text);
  }

  public int tokens() {
    return tokens;
  }

  /** Share of the step done, 0..0.98 (only the end of the step reaches 1). */
  public double fraction() {
    if (tokens == 0) {
      return READING * read;
    }
    return Math.min(0.98, READING + (1 - READING) * Math.min(1, (double) tokens / expectedTokens));
  }

  /** "Leyendo el texto · 45 %" or "Escribiendo · 120 palabras · 38 por minuto". */
  public String activity() {
    if (tokens == 0) {
      return "Leyendo el texto · " + Math.round(read * 100) + " %";
    }
    int words = tail.words();
    StringBuilder sb =
        new StringBuilder("Escribiendo · ")
            .append(words)
            .append(words == 1 ? " palabra" : " palabras");
    double minutes = (clock.getAsLong() - firstTokenAt) / 60_000.0;
    if (words > 1 && minutes >= 5 / 60.0) {
      sb.append(" · ").append(Math.round(words / minutes)).append(" por minuto");
    }
    return sb.toString();
  }

  /** The last words written, readable (without the JSON). */
  public String preview() {
    return tail.tail();
  }
}
