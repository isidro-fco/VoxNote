package dev.voxnote.model.study;

import com.fasterxml.jackson.databind.JsonNode;
import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.domain.Summary.Term;
import dev.voxnote.model.domain.Summary.TimedText;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Turns LLM output into domain objects. The grammar already enforces the schema's shape; this
 * re-checks the counts the UI relies on (ROADMAP §9.3, step 4), drops blank or duplicate entries
 * and snaps every time to a real segment.
 */
public final class StudyParser {

  /** The output broke a rule of the contract; the caller retries once with temperature 0. */
  public static final class InvalidOutputException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public InvalidOutputException(String message) {
      super(message);
    }
  }

  private StudyParser() {}

  /** One block of the extraction phase (contracts/llm/extract.schema.json). */
  public static Summary extract(JsonNode json, Timeline timeline) {
    return new Summary(
        timed(json.path("points"), timeline, 8),
        terms(json.path("terms"), timeline, 12),
        timed(json.path("homework"), timeline, 5));
  }

  /** The final summary (contracts/llm/summary.schema.json): 4 to 8 points. */
  public static Summary summary(JsonNode json, Timeline timeline) {
    Summary s =
        new Summary(
            timed(json.path("points"), timeline, 8),
            terms(json.path("terms"), timeline, 15),
            timed(json.path("homework"), timeline, 5));
    if (s.points().size() < 4) {
      throw new InvalidOutputException(
          "El resumen tiene " + s.points().size() + " puntos; se esperaban de 4 a 8");
    }
    return s;
  }

  /** The review cards (contracts/llm/quiz.schema.json): 3 to 10. */
  public static List<QuizItem> quiz(JsonNode json, long lessonId, Timeline timeline) {
    List<QuizItem> items = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (JsonNode q : json.path("items")) {
      String question = q.path("question").asText("").strip();
      String answer = q.path("answer").asText("").strip();
      if (question.length() < 5 || answer.isEmpty() || !seen.add(key(question))) {
        continue;
      }
      items.add(QuizItem.of(lessonId, question, answer, timeline.snap(q.path("at_ms").asLong(0))));
      if (items.size() == 10) {
        break;
      }
    }
    if (items.size() < 3) {
      throw new InvalidOutputException(
          "El repaso tiene " + items.size() + " preguntas; se esperaban de 3 a 10");
    }
    return items;
  }

  private static List<TimedText> timed(JsonNode array, Timeline timeline, int max) {
    List<TimedText> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (JsonNode n : array) {
      String text = n.path("text").asText("").strip();
      if (!text.isEmpty() && seen.add(key(text)) && out.size() < max) {
        out.add(new TimedText(text, timeline.snap(n.path("at_ms").asLong(0))));
      }
    }
    return out;
  }

  private static List<Term> terms(JsonNode array, Timeline timeline, int max) {
    List<Term> out = new ArrayList<>();
    Set<String> seen = new HashSet<>();
    for (JsonNode n : array) {
      String term = n.path("term").asText("").strip();
      if (!term.isEmpty() && seen.add(key(term)) && out.size() < max) {
        out.add(
            new Term(
                term,
                n.path("definition").asText("").strip(),
                timeline.snap(n.path("at_ms").asLong(0))));
      }
    }
    return out;
  }

  private static String key(String text) {
    return text.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
  }
}
