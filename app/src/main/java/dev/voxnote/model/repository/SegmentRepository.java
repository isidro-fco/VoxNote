package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Segment;
import java.util.List;

/** Persistence of transcribed segments. */
public interface SegmentRepository {

  /** Stores a segment and returns it with its id. */
  Segment insert(Segment segment);

  /** Segments of a lesson in order. */
  List<Segment> findByLesson(long lessonId);

  int countByLesson(long lessonId);

  /** Removes every segment of a lesson (a restarted job must not duplicate them). */
  void deleteByLesson(long lessonId);

  /** Replaces a paragraph's text after a correction by the user and marks it as edited. */
  void updateText(long id, String text);

  /**
   * Ids of a lesson's segments that match a search in their text or in their translation, in
   * transcript order. Accent and case insensitive; every word must appear, and the last one may be
   * the start of a word.
   */
  List<Long> searchInLesson(long lessonId, String query);

  /**
   * Paragraphs, translated paragraphs and notes of every lesson that match a search, best matches
   * first, at most {@code limit} (ROADMAP §9.7). A paragraph whose text and translation both match
   * comes twice, once of each kind. Same matching rules as {@link #searchInLesson}.
   */
  List<dev.voxnote.model.domain.SearchHit> searchAll(String query, int limit);
}
