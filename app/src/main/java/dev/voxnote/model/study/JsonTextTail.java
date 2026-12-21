package dev.voxnote.model.study;

/**
 * Follows the JSON an LLM is writing, piece by piece, and keeps only the text of its string values
 * (not keys, numbers or punctuation), so the user can watch the words appear. Pure; not thread
 * safe.
 */
public final class JsonTextTail {

  private final int keep;
  private final StringBuilder text = new StringBuilder();
  // Parser state: one char per open container ('{' or '['), and whether a key is expected next.
  private final StringBuilder containers = new StringBuilder();
  private boolean expectKey;
  private boolean inString;
  private boolean stringIsValue;
  private boolean escape;
  private int unicodeLeft;
  private int unicodeValue;
  private int words;
  private boolean inWord;

  /**
   * @param keep how many characters of text to remember (the end is what is shown)
   */
  public JsonTextTail(int keep) {
    this.keep = keep;
  }

  public void feed(String piece) {
    for (int i = 0; i < piece.length(); i++) {
      char c = piece.charAt(i);
      if (inString) {
        string(c);
      } else {
        structure(c);
      }
    }
    // Bounded memory, always more than what tail() shows, so it can start at a whole word.
    if (text.length() > keep * 4) {
      text.delete(0, text.length() - keep * 2);
    }
  }

  private void string(char c) {
    if (unicodeLeft > 0) { // "\\u00f3" → "ó"
      unicodeValue = unicodeValue * 16 + Math.max(0, Character.digit(c, 16));
      if (--unicodeLeft == 0 && stringIsValue) {
        add((char) unicodeValue);
      }
      return;
    }
    if (escape) {
      escape = false;
      if (c == 'u') {
        unicodeLeft = 4;
        unicodeValue = 0;
      } else if (stringIsValue) {
        add(c == 'n' || c == 't' || c == 'r' ? ' ' : c);
      }
      return;
    }
    if (c == '\\') {
      escape = true;
    } else if (c == '"') {
      inString = false;
      if (stringIsValue) {
        text.append(" · ");
        inWord = false;
      }
    } else if (stringIsValue) {
      add(c);
    }
  }

  private void add(char c) {
    text.append(c);
    boolean letter = Character.isLetterOrDigit(c);
    if (letter && !inWord) {
      words++;
    }
    inWord = letter || (inWord && (c == '-' || c == '\''));
  }

  /** Words written so far in string values. */
  public int words() {
    return words;
  }

  private void structure(char c) {
    switch (c) {
      case '{' -> {
        containers.append('{');
        expectKey = true;
      }
      case '[' -> {
        containers.append('[');
        expectKey = false;
      }
      case '}', ']' -> {
        if (!containers.isEmpty()) {
          containers.setLength(containers.length() - 1);
        }
        expectKey = false;
      }
      case ',' -> expectKey = inObject();
      case ':' -> expectKey = false;
      case '"' -> {
        inString = true;
        stringIsValue = !(inObject() && expectKey);
      }
      default -> {}
    }
  }

  private boolean inObject() {
    return !containers.isEmpty() && containers.charAt(containers.length() - 1) == '{';
  }

  /** The last words written, at most {@code keep} characters, starting at a word. */
  public String tail() {
    String all = text.toString().replaceAll("\\s+", " ").strip();
    if (all.endsWith("·")) {
      all = all.substring(0, all.length() - 1).strip();
    }
    if (all.length() <= keep) {
      return all;
    }
    String end = all.substring(all.length() - keep);
    int space = end.indexOf(' ');
    return "…" + (space >= 0 && space < 20 ? end.substring(space + 1) : end);
  }
}
