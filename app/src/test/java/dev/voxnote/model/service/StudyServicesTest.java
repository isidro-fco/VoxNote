package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StudyServicesTest {

  private Database db;
  private BookmarkService bookmarks;
  private NoteService notes;
  private Segment segment;

  @BeforeEach
  void open() {
    db = Database.inMemory(Clock.systemUTC());
    long subject = new SqliteSubjectRepository(db).create("Física", "#F59E0B").id();
    long lesson =
        new SqliteLessonRepository(db).create(new NewLesson(subject, "Tiro", "/a.mp3", "es")).id();
    segment = new SqliteSegmentRepository(db).insert(Segment.of(lesson, 0, 4000, 9000, "Hola."));
    bookmarks = new BookmarkService(new SqliteBookmarkRepository(db));
    notes = new NoteService(new SqliteNoteRepository(db));
  }

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void markTogglesOnAndOff() {
    var mark = bookmarks.toggle(segment).orElseThrow();
    assertThat(mark.atMs()).isEqualTo(4000);
    assertThat(mark.tag()).isEqualTo(BookmarkTag.MARK);
    assertThat(bookmarks.toggle(segment)).isEmpty();
    assertThat(bookmarks.list(segment.lessonId())).isEmpty();
  }

  @Test
  void examMarkGoesMarkToExamAndBack() {
    assertThat(bookmarks.toggleExam(segment).orElseThrow().tag()).isEqualTo(BookmarkTag.EXAM);
    assertThat(bookmarks.toggleExam(segment).orElseThrow().tag()).isEqualTo(BookmarkTag.MARK);
    assertThat(bookmarks.toggleExam(segment).orElseThrow().tag()).isEqualTo(BookmarkTag.EXAM);
    assertThat(bookmarks.list(segment.lessonId())).hasSize(1);
  }

  @Test
  void notesAreTrimmedAndValidated() {
    var note = notes.add(segment.lessonId(), -5, "  Repasar  ");
    assertThat(note.text()).isEqualTo("Repasar");
    assertThat(note.atMs()).isZero();
    assertThatThrownBy(() -> notes.add(segment.lessonId(), 0, "   "))
        .hasMessage("La nota está vacía.");
    assertThatThrownBy(() -> notes.update(note.id(), "x".repeat(NoteService.MAX_LENGTH + 1)))
        .hasMessageContaining("máximo");
    assertThat(notes.update(note.id(), "Repasar 2FN").text()).isEqualTo("Repasar 2FN");
  }
}
