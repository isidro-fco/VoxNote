package dev.voxnote.model.repository;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Bookmarks, notes, paragraph corrections and in-lesson search (ROADMAP §9.5). */
class StudyRepositoriesTest {

  private Database db;
  private LessonRepository lessons;
  private SegmentRepository segments;
  private BookmarkRepository bookmarks;
  private NoteRepository notes;
  private long lesson;
  private long other;
  private List<Segment> stored;

  @BeforeEach
  void open() {
    db = Database.inMemory(Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC));
    SqliteSubjectRepository subjects = new SqliteSubjectRepository(db);
    lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    bookmarks = new SqliteBookmarkRepository(db);
    notes = new SqliteNoteRepository(db);
    long bd = subjects.create("Bases de datos", "#F59E0B").id();
    long fis = subjects.create("Física", "#60A5FA").id();
    lesson = lessons.create(new NewLesson(bd, "Clase 12", "/x.mp4", "es")).id();
    other = lessons.create(new NewLesson(bd, "Clase 13", "/y.mp4", "es")).id();
    lessons.create(new NewLesson(fis, "Tiro", "/z.mp4", "es"));
    stored =
        List.of(
            segments.insert(Segment.of(lesson, 0, 0, 9000, "Hoy vemos la normalización.")),
            segments.insert(Segment.of(lesson, 1, 9000, 20000, "La primera forma normal.")),
            segments.insert(Segment.of(lesson, 2, 20000, 31000, "Valores atómicos, sin listas.")),
            segments.insert(Segment.of(other, 0, 0, 5000, "Normalización otra vez.")));
  }

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void searchIgnoresAccentsAndCaseAndStaysInTheLesson() {
    assertThat(segments.searchInLesson(lesson, "NORMALIZACION"))
        .containsExactly(stored.get(0).id());
    assertThat(segments.searchInLesson(lesson, "norm"))
        .containsExactly(stored.get(0).id(), stored.get(1).id());
    assertThat(segments.searchInLesson(lesson, "forma normal")).containsExactly(stored.get(1).id());
    assertThat(segments.searchInLesson(lesson, "atómicos")).containsExactly(stored.get(2).id());
  }

  @Test
  void searchSurvivesFtsSyntaxAndEmptyQueries() {
    assertThat(segments.searchInLesson(lesson, "\"forma\" -( *:"))
        .containsExactly(stored.get(1).id());
    assertThat(segments.searchInLesson(lesson, "  ¿?  ")).isEmpty();
    assertThat(segments.searchInLesson(lesson, null)).isEmpty();
  }

  @Test
  void aCorrectedParagraphIsMarkedEditedAndSearchable() {
    segments.updateText(stored.get(2).id(), "Valores atómicos: nada de listas.");
    Segment fixed = segments.findByLesson(lesson).get(2);
    assertThat(fixed.text()).isEqualTo("Valores atómicos: nada de listas.");
    assertThat(fixed.edited()).isTrue();
    assertThat(segments.searchInLesson(lesson, "nada")).containsExactly(fixed.id());
    assertThat(segments.searchInLesson(lesson, "sin")).isEmpty();
  }

  @Test
  void bookmarksAreOrderedByTimeAndCanBecomeExam() {
    var late = bookmarks.insert(lesson, stored.get(2).id(), 20000, BookmarkTag.MARK);
    var early = bookmarks.insert(lesson, stored.get(0).id(), 0, BookmarkTag.MARK);
    bookmarks.updateTag(late.id(), BookmarkTag.EXAM);

    assertThat(bookmarks.findByLesson(lesson))
        .extracting(b -> b.id() + ":" + b.tag())
        .containsExactly(early.id() + ":MARK", late.id() + ":EXAM");
    bookmarks.delete(early.id());
    assertThat(bookmarks.findByLesson(lesson)).hasSize(1);
  }

  @Test
  void deletingSegmentsKeepsTheBookmarkMinute() {
    bookmarks.insert(lesson, stored.get(1).id(), 9000, BookmarkTag.EXAM);
    segments.deleteByLesson(lesson);
    var kept = bookmarks.findByLesson(lesson).getFirst();
    assertThat(kept.segmentId()).isNull();
    assertThat(kept.atMs()).isEqualTo(9000);
  }

  @Test
  void notesAreOrderedEditableAndDeletable() {
    var second = notes.insert(lesson, 60_000, "Repasar 2FN");
    var first = notes.insert(lesson, 10_000, "Preguntar por la 1FN");
    notes.updateText(second.id(), "Repasar 2FN y 3FN");

    assertThat(notes.findByLesson(lesson))
        .extracting(n -> n.text())
        .containsExactly("Preguntar por la 1FN", "Repasar 2FN y 3FN");
    notes.delete(first.id());
    assertThat(notes.findByLesson(lesson)).hasSize(1);
    assertThat(notes.findByLesson(other)).isEmpty();
  }

  @Test
  void lessonsAreCountedPerSubject() {
    assertThat(lessons.countBySubject().values()).containsExactlyInAnyOrder(2, 1);
  }

  @Test
  void countsExamMarksPerLessonMostRecentFirst() {
    bookmarks.insert(lesson, stored.get(0).id(), 0, BookmarkTag.EXAM);
    bookmarks.insert(lesson, stored.get(1).id(), 9000, BookmarkTag.EXAM);
    bookmarks.insert(lesson, stored.get(2).id(), 20000, BookmarkTag.MARK);
    bookmarks.insert(other, stored.get(3).id(), 0, BookmarkTag.EXAM);
    assertThat(bookmarks.countExamMarksByLesson())
        .containsExactly(java.util.Map.entry(other, 1), java.util.Map.entry(lesson, 2));
  }
}
