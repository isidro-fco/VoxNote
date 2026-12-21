package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.TextMatch;
import java.util.ArrayList;
import java.util.List;

/** Builds safe FTS5 MATCH expressions from what the user typed. */
final class Fts {

  private Fts() {}

  /**
   * "normalización forma" → {@code "normalizacion" "forma"*}. Punctuation and FTS operators are
   * dropped, so the query cannot be a syntax error; the last word matches as a prefix so results
   * appear while typing. Returns "" when nothing searchable is left.
   */
  static String matchExpression(String query) {
    List<String> words = new ArrayList<>();
    for (String w : TextMatch.terms(query)) {
      words.add('"' + w + '"');
    }
    if (words.isEmpty()) {
      return "";
    }
    int last = words.size() - 1;
    words.set(last, words.get(last) + "*");
    return String.join(" ", words);
  }
}
