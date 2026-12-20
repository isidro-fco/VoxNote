package dev.voxnote.model.export;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Summary;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Everything an exporter may need about one lesson. */
public record ExportData(
    Lesson lesson,
    String subjectName,
    List<Segment> segments,
    Optional<Summary> summary,
    List<Note> notes,
    List<Bookmark> bookmarks,
    ZoneId zone) {

  private static final DateTimeFormatter DATE =
      DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-MX"));

  public ExportData {
    segments = List.copyOf(segments);
    notes = List.copyOf(notes);
    bookmarks = List.copyOf(bookmarks);
  }

  /** When the class was recorded; imported files without that date use when they were added. */
  public java.time.Instant when() {
    return lesson.recordedAt() != null ? lesson.recordedAt() : lesson.createdAt();
  }

  /** "20 de diciembre de 2026". */
  public String date() {
    return DATE.format(when().atZone(zone));
  }

  /** The paragraph a bookmark points at, or the one playing at its minute. */
  public String textAt(Bookmark b) {
    if (b.segmentId() != null) {
      for (Segment s : segments) {
        if (s.id() == b.segmentId()) {
          return s.text();
        }
      }
    }
    Segment last = null;
    for (Segment s : segments) {
      if (s.startMs() > b.atMs()) {
        break;
      }
      last = s;
    }
    return last == null ? "" : last.text();
  }

  public static String label(BookmarkTag tag) {
    return tag == BookmarkTag.EXAM ? "Viene en el examen" : "Marcador";
  }

  /** 754000 → "12:34"; an hour or more → "1:02:03". */
  public static String time(long ms) {
    long total = Math.max(0, ms) / 1000;
    long h = total / 3600;
    long m = (total % 3600) / 60;
    long s = total % 60;
    return h > 0
        ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        : String.format(Locale.ROOT, "%02d:%02d", m, s);
  }
}
