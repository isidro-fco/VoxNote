package dev.voxnote.model.domain;

import java.util.List;

/** The matches of the global search inside one lesson, in the order of the class. */
public record SearchGroup(
    long lessonId,
    String lessonTitle,
    String subjectName,
    String subjectColor,
    List<SearchHit> hits) {

  public SearchGroup {
    hits = List.copyOf(hits);
  }
}
