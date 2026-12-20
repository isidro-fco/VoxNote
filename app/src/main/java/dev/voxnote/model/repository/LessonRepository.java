package dev.voxnote.model.repository;

import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import java.util.List;
import java.util.Optional;

/** Persistence of lessons. */
public interface LessonRepository {

  /** Data needed to create a lesson. {@code language} null means "detect". */
  record NewLesson(long subjectId, String title, String sourcePath, String language) {}

  Lesson create(NewLesson lesson);

  Optional<Lesson> findById(long id);

  List<Lesson> findBySubject(long subjectId);

  /** Most recently created lessons first. */
  List<Lesson> findRecent(int limit);

  void updateStatus(long id, LessonStatus status);

  void updateAudio(long id, String audioPath, String peaksPath, long durationMs);

  void updateTranscription(long id, String modelId, Device device, String detectedLanguage);

  void updateLastPosition(long id, long positionMs);

  void delete(long id);

  /** Number of lessons of each subject that has any, by subject id. */
  java.util.Map<Long, Integer> countBySubject();
}
