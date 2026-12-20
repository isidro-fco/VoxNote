package dev.voxnote;

import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.LessonRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** An in-memory app context filled with sample lessons, for UI tests and screenshots. */
final class DemoData {

  private DemoData() {}

  /** Empty database. */
  static AppContext empty() {
    try {
      return AppContext.inMemory(Files.createTempDirectory("voxnote-ui"));
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  /** Four lessons; the first one is shown in the transcript panel, still transcribing. */
  static AppContext filled() {
    AppContext ctx = empty();
    String[][] lessons = {
      {"Bases de datos", "Clase 12 · Normalización", "TRANSCRIBING"},
      {"Cálculo diferencial", "Límites y continuidad", "READY"},
      {"Física", "Tiro parabólico", "READY"},
      {"Inglés", "Present perfect", "QUEUED"},
    };
    long first = 0;
    for (String[] l : lessons) {
      Subject s = ctx.subjects().findOrCreate(l[0]);
      long id =
          ctx.lessons()
              .create(new LessonRepository.NewLesson(s.id(), l[1], "/clases/x.mp4", "es"))
              .id();
      ctx.lessons().updateAudio(id, Path.of("/media/" + id + ".m4a").toString(), "", 3_120_000);
      ctx.lessons().updateStatus(id, LessonStatus.valueOf(l[2]));
      if (first == 0) {
        first = id;
      }
    }
    List<String> text =
        List.of(
            "Bueno, hoy vamos a ver normalización, que es una de las partes que más entra en el examen.",
            "La primera forma normal pide que cada columna tenga valores atómicos: nada de listas dentro de una celda.",
            "Por ejemplo, si un alumno tiene tres teléfonos, no los ponemos separados por comas en la misma columna.");
    for (int i = 0; i < text.size(); i++) {
      ctx.segments().insert(Segment.of(first, i, i * 14_000L, (i + 1) * 14_000L, text.get(i)));
    }
    ctx.home().reload();
    ctx.home().show(first);
    ctx.home().shownProgressProperty().set(0.42);
    return ctx;
  }
}
