package dev.voxnote.model.export;

import dev.voxnote.model.domain.Segment;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Subtitles with the times of each paragraph (ROADMAP §9.6). Long paragraphs are split into cues of
 * at most two lines of 42 characters, with the time shared by length, as players expect.
 */
public final class SrtExporter implements Exporter {

  static final int LINE = 42;
  static final int MIN_CUE_MS = 800;

  @Override
  public void write(ExportData data, OutputStream out) throws IOException {
    StringBuilder srt = new StringBuilder();
    int n = 1;
    List<Segment> segments = data.segments();
    for (int i = 0; i < segments.size(); i++) {
      Segment s = segments.get(i);
      List<String> cues = cues(s.text().strip());
      if (cues.isEmpty()) {
        continue;
      }
      // Very short paragraphs get time to be read, but never overlap the next one.
      long limit = i + 1 < segments.size() ? segments.get(i + 1).startMs() : Long.MAX_VALUE;
      long span =
          Math.max(
              s.endMs() - s.startMs(),
              Math.min((long) MIN_CUE_MS * cues.size(), limit - s.startMs()));
      int chars = cues.stream().mapToInt(String::length).sum();
      long at = s.startMs();
      int done = 0;
      for (String cue : cues) {
        done += cue.length();
        long end = s.startMs() + span * done / chars;
        srt.append(n++).append("\r\n");
        srt.append(stamp(at)).append(" --> ").append(stamp(end)).append("\r\n");
        srt.append(cue).append("\r\n\r\n");
        at = end;
      }
    }
    out.write(srt.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** "01:02:03,456". */
  static String stamp(long ms) {
    ms = Math.max(0, ms);
    return String.format(
        Locale.ROOT,
        "%02d:%02d:%02d,%03d",
        ms / 3_600_000,
        ms / 60_000 % 60,
        ms / 1000 % 60,
        ms % 1000);
  }

  /** Splits text into cues of up to two lines; lines break between words. */
  static List<String> cues(String text) {
    List<String> lines = new ArrayList<>();
    StringBuilder line = new StringBuilder();
    for (String word : text.split("\\s+")) {
      if (word.isEmpty()) {
        continue;
      }
      if (!line.isEmpty() && line.length() + 1 + word.length() > LINE) {
        lines.add(line.toString());
        line.setLength(0);
      }
      if (!line.isEmpty()) {
        line.append(' ');
      }
      line.append(word);
    }
    if (!line.isEmpty()) {
      lines.add(line.toString());
    }
    List<String> cues = new ArrayList<>();
    for (int i = 0; i < lines.size(); i += 2) {
      cues.add(i + 1 < lines.size() ? lines.get(i) + "\r\n" + lines.get(i + 1) : lines.get(i));
    }
    return cues;
  }
}
