package dev.voxnote.model.service;

import dev.voxnote.model.domain.SearchGroup;
import dev.voxnote.model.domain.SearchHit;
import dev.voxnote.model.repository.SegmentRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

  /** At most this many matches in all: enough to scan, never a slow screen. */
  public static final int MAX_HITS = 200;

  /**
   * Global search (ROADMAP §9.7): matches grouped by lesson, the lesson with the best match first,
   * and inside each lesson in the order of the class.
   */
  public List<SearchGroup> searchAll(String query) {
    if (query == null || query.isBlank()) {
      return List.of();
    }
    Map<Long, List<SearchHit>> byLesson = new LinkedHashMap<>();
    for (SearchHit h : segments.searchAll(query, MAX_HITS)) {
      byLesson.computeIfAbsent(h.lessonId(), id -> new ArrayList<>()).add(h);
    }
    List<SearchGroup> groups = new ArrayList<>();
    for (List<SearchHit> hits : byLesson.values()) {
      hits.sort(Comparator.comparingLong(SearchHit::atMs));
      SearchHit first = hits.getFirst();
      groups.add(
          new SearchGroup(
              first.lessonId(),
              first.lessonTitle(),
              first.subjectName(),
              first.subjectColor(),
              hits));
    }
    return groups;
  }
}
