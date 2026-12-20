package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Note;
import java.util.List;
import java.util.Optional;

/** Persistence of notes. */
public interface NoteRepository {

  Note insert(long lessonId, long atMs, String text);

  Optional<Note> findById(long id);

  /** Notes of a lesson ordered by time. */
  List<Note> findByLesson(long lessonId);

  void updateText(long id, String text);

  void delete(long id);
}
