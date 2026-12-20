package dev.voxnote.model.service;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.repository.BookmarkRepository;
import java.util.List;
import java.util.Optional;

/** Marks paragraphs (M) and "Viene en el examen" (E), anchored to a segment (ROADMAP §9.8). */
public final class BookmarkService {

  private final BookmarkRepository bookmarks;

  public BookmarkService(BookmarkRepository bookmarks) {
    this.bookmarks = bookmarks;
  }

  public List<Bookmark> list(long lessonId) {
    return bookmarks.findByLesson(lessonId);
  }

  /** Marks a paragraph, or removes its mark (of either kind) when it already has one. */
  public Optional<Bookmark> toggle(Segment segment) {
    Optional<Bookmark> current = find(segment);
    if (current.isPresent()) {
      bookmarks.delete(current.get().id());
      return Optional.empty();
    }
    return Optional.of(
        bookmarks.insert(segment.lessonId(), segment.id(), segment.startMs(), BookmarkTag.MARK));
  }

  /**
   * Toggles "Viene en el examen": a plain mark becomes an exam mark, an unmarked paragraph gets
   * one, and an exam mark goes back to a plain mark.
   */
  public Optional<Bookmark> toggleExam(Segment segment) {
    Optional<Bookmark> current = find(segment);
    if (current.isEmpty()) {
      return Optional.of(
          bookmarks.insert(segment.lessonId(), segment.id(), segment.startMs(), BookmarkTag.EXAM));
    }
    BookmarkTag next =
        current.get().tag() == BookmarkTag.EXAM ? BookmarkTag.MARK : BookmarkTag.EXAM;
    bookmarks.updateTag(current.get().id(), next);
    return bookmarks.findById(current.get().id());
  }

  public void delete(long bookmarkId) {
    bookmarks.delete(bookmarkId);
  }

  private Optional<Bookmark> find(Segment segment) {
    return bookmarks.findByLesson(segment.lessonId()).stream()
        .filter(b -> b.segmentId() != null && b.segmentId() == segment.id())
        .findFirst();
  }

  /** Every bookmark with its class and paragraph; only "Viene en el examen" when asked. */
  public List<dev.voxnote.model.domain.BookmarkEntry> all(boolean examOnly) {
    return bookmarks.findAllWithContext().stream()
        .filter(e -> !examOnly || e.bookmark().tag() == BookmarkTag.EXAM)
        .toList();
  }
}
