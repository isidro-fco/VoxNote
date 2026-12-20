package dev.voxnote.model.study;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Versioned prompts in {@code resources/dev/voxnote/prompts/} (ROADMAP §9.3, step 5). The version
 * travels with the result, so a summary can be regenerated when a prompt improves.
 */
public final class Prompts {

  public static final String EXTRACT = "extract.v1";
  public static final String SUMMARY = "summary.v1";
  public static final String QUIZ = "quiz.v1";
  public static final String TRANSLATE = "translate.v1";

  /** Stored in summary.prompt_version. */
  public static final String VERSION = EXTRACT + "+" + SUMMARY + "+" + QUIZ;

  private Prompts() {}

  /** The prompt with each {@code {{key}}} replaced. */
  public static String render(String name, Map<String, String> values) {
    String text = load(name);
    for (Map.Entry<String, String> v : values.entrySet()) {
      text = text.replace("{{" + v.getKey() + "}}", v.getValue());
    }
    if (text.contains("{{")) {
      throw new IllegalArgumentException("Unfilled placeholder in prompt " + name);
    }
    return text;
  }

  static String load(String name) {
    String path = "/dev/voxnote/prompts/" + name + ".txt";
    try (InputStream in = Prompts.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("Missing prompt " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
