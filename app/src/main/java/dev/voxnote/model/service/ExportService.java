package dev.voxnote.model.service;

import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.domain.Summary;
import dev.voxnote.model.export.DocxExporter;
import dev.voxnote.model.export.ExportData;
import dev.voxnote.model.export.ExportFormat;
import dev.voxnote.model.export.Exporter;
import dev.voxnote.model.export.PdfExporter;
import dev.voxnote.model.export.SrtExporter;
import dev.voxnote.model.export.TxtExporter;
import dev.voxnote.model.repository.BookmarkRepository;
import dev.voxnote.model.repository.LessonRepository;
import dev.voxnote.model.repository.NoteRepository;
import dev.voxnote.model.repository.SegmentRepository;
import dev.voxnote.model.repository.StudyRepository;
import dev.voxnote.model.repository.SubjectRepository;
import dev.voxnote.model.study.SummaryJson;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.time.ZoneId;
import java.util.Optional;

/** Exports a lesson as PDF, DOCX, TXT or SRT (ROADMAP §9.6). */
public final class ExportService {

  private final LessonRepository lessons;
  private final SubjectRepository subjects;
  private final SegmentRepository segments;
  private final NoteRepository notes;
  private final BookmarkRepository bookmarks;
  private final StudyRepository study;
  private final ZoneId zone;

  public ExportService(
      LessonRepository lessons,
      SubjectRepository subjects,
      SegmentRepository segments,
      NoteRepository notes,
      BookmarkRepository bookmarks,
      StudyRepository study,
      ZoneId zone) {
    this.lessons = lessons;
    this.subjects = subjects;
    this.segments = segments;
    this.notes = notes;
    this.bookmarks = bookmarks;
    this.study = study;
    this.zone = zone;
  }

  /**
   * Writes the lesson to {@code target}. The file appears only once complete: a failure never
   * leaves half a document behind.
   *
   * @throws IllegalStateException with a message for the user
   */
  public void export(long lessonId, ExportFormat format, Path target) {
    ExportData data = data(lessonId);
    if (data.segments().isEmpty()) {
      throw new IllegalStateException("Esta clase todavía no tiene texto para exportar.");
    }
    Path folder = target.toAbsolutePath().getParent();
    Path tmp = null;
    try {
      tmp = Files.createTempFile(folder, ".voxnote-", ".part");
      try (OutputStream out = Files.newOutputStream(tmp)) {
        exporter(format).write(data, out);
      }
      Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException | RuntimeException e) {
      throw new IllegalStateException("No se pudo guardar el archivo: " + e.getMessage(), e);
    } finally {
      if (tmp != null) {
        try {
          Files.deleteIfExists(tmp);
        } catch (IOException ignored) {
          // nothing more to do
        }
      }
    }
  }

  /** "Bases de datos - Clase 12 Normalizacion.pdf": safe on every file system. */
  public String suggestedName(long lessonId, ExportFormat format) {
    ExportData data = data(lessonId);
    String base = data.subjectName() + " - " + data.lesson().title();
    return fileSafe(base) + "." + format.extension();
  }

  static String fileSafe(String text) {
    String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    String safe = plain.replaceAll("[\\\\/:*?\"<>|·]+", " ").replaceAll("\\s+", " ").strip();
    if (safe.length() > 100) {
      safe = safe.substring(0, 100).strip();
    }
    return safe.isEmpty() ? "clase" : safe;
  }

  ExportData data(long lessonId) {
    Lesson lesson =
        lessons
            .findById(lessonId)
            .orElseThrow(() -> new IllegalStateException("La clase ya no existe."));
    String subject = subjects.findById(lesson.subjectId()).map(Subject::name).orElse("Sin materia");
    Optional<Summary> summary = Optional.empty();
    try {
      summary = study.findSummary(lessonId).map(s -> SummaryJson.read(s.json()));
    } catch (RuntimeException e) {
      // A damaged summary does not stop the export: the transcript is what matters.
    }
    return new ExportData(
        lesson,
        subject,
        segments.findByLesson(lessonId),
        summary,
        notes.findByLesson(lessonId),
        bookmarks.findByLesson(lessonId),
        zone);
  }

  private static Exporter exporter(ExportFormat format) {
    return switch (format) {
      case PDF -> new PdfExporter();
      case DOCX -> new DocxExporter();
      case TXT -> new TxtExporter();
      case SRT -> new SrtExporter();
    };
  }
}
