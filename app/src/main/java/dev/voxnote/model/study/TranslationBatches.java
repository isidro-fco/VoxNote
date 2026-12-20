package dev.voxnote.model.study;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.study.StudyParser.InvalidOutputException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits a transcript into batches the LLM translates in one go, and checks each answer (ADR-020):
 * every paragraph keeps its number, so a translation can never land on the wrong paragraph.
 */
public final class TranslationBatches {

  /** About 400 tokens of source text: the answer fits the output budget with room to spare. */
  public static final int MAX_CHARS = 1600;

  /** Never more paragraphs than the schema allows. */
  public static final int MAX_ITEMS = 20;

  private TranslationBatches() {}

  /** Consecutive segments, each batch under {@link #MAX_CHARS} (a longer paragraph goes alone). */
  public static List<List<Segment>> split(List<Segment> segments) {
    List<List<Segment>> batches = new ArrayList<>();
    List<Segment> current = new ArrayList<>();
    int chars = 0;
    for (Segment s : segments) {
      if (s.text().isBlank()) {
        continue;
      }
      int len = s.text().length();
      if (!current.isEmpty() && (chars + len > MAX_CHARS || current.size() >= MAX_ITEMS)) {
        batches.add(current);
        current = new ArrayList<>();
        chars = 0;
      }
      current.add(s);
      chars += len;
    }
    if (!current.isEmpty()) {
      batches.add(current);
    }
    return batches;
  }

  /** The numbered lines of a batch: "[1] text". */
  public static String paragraphs(List<Segment> batch) {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < batch.size(); i++) {
      text.append('[').append(i + 1).append("] ").append(batch.get(i).text().strip()).append('\n');
    }
    return text.toString().stripTrailing();
  }

  /** The translate schema narrowed to exactly {@code count} items numbered 1..count. */
  public static JsonNode schema(int count) {
    ObjectNode schema = (ObjectNode) LlmSchemas.translate();
    ObjectNode items = (ObjectNode) schema.path("properties").path("items");
    items.put("minItems", count);
    items.put("maxItems", count);
    ((ObjectNode) items.path("items").path("properties").path("n")).put("maximum", count);
    return schema;
  }

  /**
   * The translated text of each segment of the batch, by segment id.
   *
   * @throws InvalidOutputException when a number is missing, repeated, out of range or empty
   */
  public static Map<Long, String> parse(JsonNode json, List<Segment> batch) {
    JsonNode items = json.path("items");
    if (!items.isArray()) {
      throw new InvalidOutputException("no items");
    }
    Map<Integer, String> byNumber = new LinkedHashMap<>();
    for (JsonNode item : items) {
      int n = item.path("n").asInt(0);
      String text = item.path("text").asText("").strip();
      if (n < 1 || n > batch.size()) {
        throw new InvalidOutputException("number out of range: " + n);
      }
      if (text.isEmpty()) {
        throw new InvalidOutputException("empty translation for " + n);
      }
      if (byNumber.put(n, text) != null) {
        throw new InvalidOutputException("repeated number " + n);
      }
    }
    if (byNumber.size() != batch.size()) {
      throw new InvalidOutputException(
          "got " + byNumber.size() + " of " + batch.size() + " paragraphs");
    }
    Map<Long, String> out = new LinkedHashMap<>();
    for (int i = 0; i < batch.size(); i++) {
      out.put(batch.get(i).id(), byNumber.get(i + 1));
    }
    return out;
  }
}
