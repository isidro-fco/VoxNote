package dev.voxnote.model.export;

import java.io.IOException;
import java.io.OutputStream;

/** Writes one lesson in one format. */
public interface Exporter {
  void write(ExportData data, OutputStream out) throws IOException;
}
