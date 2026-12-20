package dev.voxnote.model.export;

import dev.voxnote.model.domain.Segment;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** Only the text: one paragraph per line, a blank line between them (ROADMAP §9.6). */
public final class TxtExporter implements Exporter {

  @Override
  public void write(ExportData data, OutputStream out) throws IOException {
    StringBuilder text = new StringBuilder();
    for (Segment s : data.segments()) {
      if (!text.isEmpty()) {
        text.append(System.lineSeparator()).append(System.lineSeparator());
      }
      text.append(s.text().strip());
    }
    text.append(System.lineSeparator());
    out.write(text.toString().getBytes(StandardCharsets.UTF_8));
  }
}
