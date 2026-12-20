package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Subject;
import java.util.List;
import java.util.Optional;

/** Persistence of subjects. */
public interface SubjectRepository {
  Subject create(String name, String color);

  Optional<Subject> findById(long id);

  Optional<Subject> findByName(String name);

  /** All subjects, alphabetically. */
  List<Subject> findAll();

  void rename(long id, String name);

  void recolor(long id, String color);

  /** Deletes the subject and, in cascade, its lessons. */
  void delete(long id);
}
