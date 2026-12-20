package dev.voxnote.model.repository.sqlite;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds safe FTS5 MATCH expressions from what the user typed. */
final class Fts {

  private Fts() {}

  /**
   * "normalización forma" → {@code "normalizacion" "forma"*}. Punctuation and FTS operators are
   * dropped, so the query cannot be a syntax error; the last word matches as a prefix so results
   * appear while typing. Returns "" when nothing searchable is left.
   */
  static String matchExpression(String query) {
    if (query == null) {
      return "";
    }
    String plain =
        Normalizer.normalize(query, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT);
    List<String> words = new ArrayList<>();
    for (String w : plain.split("[^\\p{L}\\p{N}]+")) {
      if (!w.isEmpty()) {
        words.add('"' + w + '"');
      }
    }
    if (words.isEmpty()) {
      return "";
    }
    int last = words.size() - 1;
    words.set(last, words.get(last) + "*");
    return String.join(" ", words);
  }
}
