package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import java.util.List;
import java.util.Optional;

/** Persistence of bookmarks. */
public interface BookmarkRepository {

  Bookmark insert(long lessonId, Long segmentId, long atMs, BookmarkTag tag);

  Optional<Bookmark> findById(long id);

  /** Bookmarks of a lesson ordered by time. */
  List<Bookmark> findByLesson(long lessonId);

  /**
   * Lessons with "Viene en el examen" marks and how many each has, the most recently marked first.
   */
  java.util.LinkedHashMap<Long, Integer> countExamMarksByLesson();

  void updateTag(long id, BookmarkTag tag);

  void delete(long id);
}
