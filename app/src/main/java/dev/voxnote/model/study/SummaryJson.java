package dev.voxnote.model.study;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.domain.Summary.Term;
import dev.voxnote.model.domain.Summary.TimedText;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/** Summary ⇄ JSON in the shape of contracts/llm/summary.schema.json (column summary.json). */
public final class SummaryJson {

  private static final ObjectMapper JSON = new ObjectMapper();

  private SummaryJson() {}

  public static ObjectNode toJson(Summary s) {
    ObjectNode root = JSON.createObjectNode();
    ArrayNode points = root.putArray("points");
    s.points().forEach(p -> points.addObject().put("text", p.text()).put("at_ms", p.atMs()));
    ArrayNode terms = root.putArray("terms");
    for (Term t : s.terms()) {
      ObjectNode o = terms.addObject().put("term", t.term());
      if (!t.definition().isEmpty()) {
        o.put("definition", t.definition());
      }
      o.put("at_ms", t.atMs());
    }
    ArrayNode homework = root.putArray("homework");
    s.homework().forEach(h -> homework.addObject().put("text", h.text()).put("at_ms", h.atMs()));
    return root;
  }

  public static String write(Summary s) {
    return toJson(s).toString();
  }

  public static Summary read(String json) {
    try {
      JsonNode root = JSON.readTree(json);
      return new Summary(
          timed(root.path("points")), terms(root.path("terms")), timed(root.path("homework")));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static List<TimedText> timed(JsonNode array) {
    List<TimedText> out = new ArrayList<>();
    array.forEach(n -> out.add(new TimedText(n.path("text").asText(), n.path("at_ms").asLong())));
    return out;
  }

  private static List<Term> terms(JsonNode array) {
    List<Term> out = new ArrayList<>();
    array.forEach(n ->
        out.add(
            new Term(
                n.path("term").asText(),
                n.path("definition").asText(""),
                n.path("at_ms").asLong())));
    return out;
  }
}
