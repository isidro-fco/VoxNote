package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.repository.LessonRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Changes to a class as a whole: rename it, move it to another subject, delete it with its audio
 * (CRUD of classes; creating one is importing or recording).
 */
public final class LessonEditService {

  private static final Logger LOG = LoggerFactory.getLogger(LessonEditService.class);

  /** Longest title accepted. */
  public static final int MAX_TITLE = 120;

  private final LessonRepository lessons;
  private final SubjectService subjects;
  private final JobQueue queue;
  private final AppPaths paths;
  private final LessonService open;
  private final Runnable libraryChanged;

  /**
   * @param open the service of the class on screen, to refresh or close it
   * @param libraryChanged reloads Inicio, the subjects and their counts
   */
  public LessonEditService(
      LessonRepository lessons,
      SubjectService subjects,
      JobQueue queue,
      AppPaths paths,
      LessonService open,
      Runnable libraryChanged) {
    this.lessons = lessons;
    this.subjects = subjects;
    this.queue = queue;
    this.paths = paths;
    this.open = open;
    this.libraryChanged = libraryChanged;
  }

  private Lesson find(long id) {
    return lessons
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("No existe la clase"));
  }

  /** New title; spaces are tidied. */
  public void rename(long lessonId, String title) {
    find(lessonId);
    String clean = title == null ? "" : title.strip().replaceAll("\\s+", " ");
    if (clean.isEmpty()) {
      throw new IllegalArgumentException("Escribe un nombre para la clase.");
    }
    if (clean.length() > MAX_TITLE) {
      throw new IllegalArgumentException(
          "El nombre es muy largo (máximo " + MAX_TITLE + " caracteres).");
    }
    lessons.rename(lessonId, clean);
    open.refreshHeader(lessonId);
    libraryChanged.run();
  }

  /** Moves the class to the subject with this name, created when it does not exist. */
  public Subject moveTo(long lessonId, String subjectName) {
    Lesson lesson = find(lessonId);
    Subject subject = subjects.findOrCreate(subjectName);
    if (subject.id() != lesson.subjectId()) {
      lessons.moveToSubject(lessonId, subject.id());
      open.refreshHeader(lessonId);
      libraryChanged.run();
    }
    return subject;
  }

  /**
   * Deletes the class: transcript, notes, bookmarks, summary, translation and its audio files. Not
   * while a job works on it: cancel that first.
   */
  public void delete(long lessonId) {
    Lesson lesson = find(lessonId);
    if (lesson.status().isBusy()) {
      throw new IllegalStateException(
          "La clase se está procesando. Cancela ese trabajo antes de eliminarla.");
    }
    queue.cancelLesson(lessonId); // a summary or translation still waiting
    if (open.openLessonId() == lessonId) {
      open.close();
    }
    lessons.delete(lessonId); // the rest goes with it (ON DELETE CASCADE)
    deleteFolder(paths.media(lessonId));
    libraryChanged.run();
  }

  private static void deleteFolder(Path dir) {
    if (!Files.isDirectory(dir)) {
      return;
    }
    try (Stream<Path> files = Files.walk(dir)) {
      files
          .sorted(Comparator.reverseOrder())
          .forEach(p -> {
            try {
              Files.deleteIfExists(p);
            } catch (IOException e) {
              LOG.warn("Could not delete {}", p, e);
            }
          });
    } catch (IOException e) {
      LOG.warn("Could not delete {}", dir, e);
    }
  }
}
