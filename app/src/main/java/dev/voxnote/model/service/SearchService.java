package dev.voxnote.model.service;

import dev.voxnote.model.repository.SegmentRepository;
import java.util.List;

/** Full-text search with FTS5, accent insensitive (ROADMAP §9.5, §9.7). */
public final class SearchService {

  private final SegmentRepository segments;

  public SearchService(SegmentRepository segments) {
    this.segments = segments;
  }

  /** Ids of the matching paragraphs of a lesson, in order; empty for a blank query. */
  public List<Long> searchLesson(long lessonId, String query) {
    if (query == null || query.isBlank()) {
      return List.of();
    }
    return segments.searchInLesson(lessonId, query);
  }
}
