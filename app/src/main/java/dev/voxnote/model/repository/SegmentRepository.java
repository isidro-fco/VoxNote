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
}
