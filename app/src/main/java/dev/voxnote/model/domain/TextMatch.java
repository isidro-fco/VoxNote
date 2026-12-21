package dev.voxnote.model.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Where a search's words are inside a text, with the same rules as the FTS5 search (ROADMAP §9.5):
 * accent and case insensitive, whole words, and the last word of the query may be the start of a
 * word. Used to highlight the words of a paragraph that the database already found.
 */
public final class TextMatch {

  /** Characters {@code [start, end)} of a found word. */
  public record Range(int start, int end) {}

  private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}\\p{M}]+");

  private TextMatch() {}

  /** "Normalización, ¿forma?" → [normalizacion, forma]. */
  public static List<String> terms(String query) {
    List<String> words = new ArrayList<>();
    if (query == null) {
      return words;
    }
    for (String w : fold(query).split("[^\\p{L}\\p{N}]+")) {
      if (!w.isEmpty()) {
        words.add(w);
      }
    }
    return words;
  }

  /** Lower case without accents: "Célula" → "celula". */
  public static String fold(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "")
        .toLowerCase(Locale.ROOT);
  }

  /**
   * Whether {@code text} has every word of the query (the last one may be the start of a word),
   * which is when the FTS5 search finds it. False for a blank query.
   */
  public static boolean matchesAll(String text, String query) {
    List<String> terms = terms(query);
    if (terms.isEmpty() || text == null) {
      return false;
    }
    List<String> words = new ArrayList<>();
    Matcher m = WORD.matcher(text);
    while (m.find()) {
      words.add(fold(m.group()));
    }
    String prefix = terms.getLast();
    return terms.subList(0, terms.size() - 1).stream().allMatch(words::contains)
        && words.stream().anyMatch(w -> w.startsWith(prefix));
  }

  /** The words of {@code text} that the query matches, in order; empty for a blank query. */
  public static List<Range> find(String text, String query) {
    List<String> terms = terms(query);
    List<Range> found = new ArrayList<>();
    if (terms.isEmpty() || text == null) {
      return found;
    }
    String prefix = terms.getLast();
    Matcher m = WORD.matcher(text);
    while (m.find()) {
      String word = fold(m.group());
      if (terms.contains(word) || word.startsWith(prefix)) {
        found.add(new Range(m.start(), m.end()));
      }
    }
    return found;
  }
}
