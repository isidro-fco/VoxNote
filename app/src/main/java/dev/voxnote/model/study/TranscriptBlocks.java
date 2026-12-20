package dev.voxnote.model.study;

import dev.voxnote.model.domain.Segment;
import java.util.ArrayList;
import java.util.List;

/**
 * Splits a transcript into blocks of about ten minutes for the extraction phase (ROADMAP §9.3).
 * Each line is {@code [t=<start ms>] text}, so the model can copy real times into {@code at_ms}.
 */
public final class TranscriptBlocks {

  /** ~10 minutes of class per block. */
  public static final long BLOCK_MS = 10 * 60_000;

  /** Upper bound per block so the prompt fits an 8k context with room for the answer. */
  public static final int MAX_CHARS = 16_000;

  private TranscriptBlocks() {}

  public static List<String> split(List<Segment> segments) {
    return split(segments, BLOCK_MS, MAX_CHARS);
  }

  static List<String> split(List<Segment> segments, long blockMs, int maxChars) {
    List<String> blocks = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    long blockStart = -1;
    for (Segment s : segments) {
      String text = s.text().strip();
      if (text.isEmpty()) {
        continue;
      }
      String line = "[t=" + s.startMs() + "] " + text + "\n";
      boolean tooLong = s.startMs() - blockStart >= blockMs;
      boolean tooBig = current.length() + line.length() > maxChars;
      if (blockStart >= 0 && (tooLong || tooBig) && !current.isEmpty()) {
        blocks.add(current.toString());
        current.setLength(0);
        blockStart = -1;
      }
      if (blockStart < 0) {
        blockStart = s.startMs();
      }
      current.append(line.length() > maxChars ? line.substring(0, maxChars - 1) + "\n" : line);
    }
    if (!current.isEmpty()) {
      blocks.add(current.toString());
    }
    return blocks;
  }
}
