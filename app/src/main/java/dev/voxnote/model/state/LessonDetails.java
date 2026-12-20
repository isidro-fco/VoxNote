package dev.voxnote.model.state;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.domain.Note;
import dev.voxnote.model.domain.Peaks;
import dev.voxnote.model.domain.Segment;
import java.util.List;

/** Everything the lesson screen shows when it opens, loaded in one go. */
public record LessonDetails(
    long lessonId,
    String title,
    long subjectId,
    String subjectName,
    String subjectColor,
    String meta,
    LessonStatus status,
    long durationMs,
    long lastPositionMs,
    Peaks peaks,
    List<Segment> segments,
    List<Bookmark> bookmarks,
    List<Note> notes) {

  public LessonDetails {
    segments = List.copyOf(segments);
    bookmarks = List.copyOf(bookmarks);
    notes = List.copyOf(notes);
  }
}
