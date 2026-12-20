package dev.voxnote.model.domain;

import java.util.List;
import java.util.Objects;

/**
 * The study summary of a lesson (contracts/llm/summary.schema.json): key points, terms and
 * homework, each linked to the minute of the class where it was said.
 */
public record Summary(List<TimedText> points, List<Term> terms, List<TimedText> homework) {

  /** A sentence and where it was said. */
  public record TimedText(String text, long atMs) {
    public TimedText {
      Objects.requireNonNull(text, "text");
    }
  }

  /** A key term, its optional definition (empty if none) and where it was said. */
  public record Term(String term, String definition, long atMs) {
    public Term {
      Objects.requireNonNull(term, "term");
      definition = definition == null ? "" : definition;
    }
  }

  public Summary {
    points = List.copyOf(points);
    terms = List.copyOf(terms);
    homework = List.copyOf(homework);
  }
}
