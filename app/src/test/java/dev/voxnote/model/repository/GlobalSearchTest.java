package dev.voxnote.model.repository;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.BookmarkEntry;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.domain.SearchGroup;
import dev.voxnote.model.domain.SearchHit;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.repository.sqlite.SqliteTranslationRepository;
import dev.voxnote.model.service.BookmarkService;
import dev.voxnote.model.service.SearchService;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Global search over transcripts and notes, and the bookmarks list (ROADMAP §9.7, §10.5). */
class GlobalSearchTest {

  private Database db;
  private SqliteSegmentRepository segments;
  private SqliteBookmarkRepository bookmarks;
  private long db1;
  private long calc;
  private long s2;

  @BeforeEach
  void fill() {
    db = Database.inMemory(Clock.systemUTC());
    var subjects = new SqliteSubjectRepository(db);
    var lessons = new SqliteLessonRepository(db);
    segments = new SqliteSegmentRepository(db);
    bookmarks = new SqliteBookmarkRepository(db);
    long bases = subjects.create("Bases de datos", "#F59E0B").id();
    long calculo = subjects.create("Cálculo", "#84A98C").id();
    db1 = lessons.create(new NewLesson(bases, "Normalización", null, "es")).id();
    calc = lessons.create(new NewLesson(calculo, "Derivadas", null, "es")).id();
    segments.insert(Segment.of(db1, 0, 0, 5_000, "Hoy vemos la primera forma normal."));
    s2 =
        segments
            .insert(
                Segment.of(db1, 1, 60_000, 65_000, "La segunda forma normal quita dependencias."))
            .id();
    segments.insert(Segment.of(db1, 2, 120_000, 125_000, "Esto viene en el examen."));
    segments.insert(Segment.of(calc, 0, 30_000, 35_000, "La derivada es una razón de cambio."));
    new SqliteNoteRepository(db).insert(calc, 31_000, "Repasar la FORMA de Leibniz");
    bookmarks.insert(db1, s2, 60_000, BookmarkTag.EXAM);
    bookmarks.insert(calc, null, 33_000, BookmarkTag.MARK);
  }

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void findsParagraphsAndNotesWithoutAccentsAndMarksTheWords() {
    List<SearchHit> hits = segments.searchAll("FORMA", 50);
    assertThat(hits).hasSize(3);
    assertThat(hits).extracting(SearchHit::kind).contains(SearchHit.Kind.NOTE);
    SearchHit note = hits.stream().filter(h -> h.kind() == SearchHit.Kind.NOTE).findFirst().get();
    assertThat(note.lessonTitle()).isEqualTo("Derivadas");
    assertThat(note.subjectName()).isEqualTo("Cálculo");
    assertThat(note.atMs()).isEqualTo(31_000);
    assertThat(note.snippet()).contains(SearchHit.MARK_START + "FORMA" + SearchHit.MARK_END);

    assertThat(segments.searchAll("razon", 50))
        .singleElement()
        .satisfies(h -> assertThat(h.snippet()).contains("raz" + "ón"));
    assertThat(segments.searchAll("deriv", 50)).hasSize(1); // the last word is a prefix
    assertThat(segments.searchAll("\"*)(", 50)).isEmpty(); // never a syntax error
    assertThat(segments.searchAll("forma", 1)).hasSize(1);
  }

  @Test
  void resultsAreGroupedByClassInTheOrderOfTheClass() {
    List<SearchGroup> groups = new SearchService(segments).searchAll("forma normal");
    assertThat(groups)
        .singleElement()
        .satisfies(g -> {
          assertThat(g.lessonTitle()).isEqualTo("Normalización");
          assertThat(g.subjectColor()).isEqualTo("#F59E0B");
          assertThat(g.hits()).extracting(SearchHit::atMs).containsExactly(0L, 60_000L);
        });
    assertThat(new SearchService(segments).searchAll("  ")).isEmpty();
  }

  @Test
  void translatedParagraphsAreFoundByTheirSpanishText() {
    long en =
        new SqliteLessonRepository(db)
            .create(
                new NewLesson(
                    new SqliteSubjectRepository(db).create("Biología", "#84A98C").id(),
                    "Lecture 3",
                    null,
                    "en",
                    "https://example.org/v",
                    "es"))
            .id();
    long hello = segments.insert(Segment.of(en, 0, 0, 4_000, "The cell divides.")).id();
    long bye = segments.insert(Segment.of(en, 1, 9_000, 12_000, "Mitosis is a process.")).id();
    var translations = new SqliteTranslationRepository(db);
    translations.saveTexts(
        en, java.util.Map.of(hello, "La célula se divide.", bye, "La mitosis es un proceso."));

    // Without accents, by prefix, with the words marked, at the paragraph's minute.
    assertThat(segments.searchAll("celula", 50))
        .singleElement()
        .satisfies(h -> {
          assertThat(h.kind()).isEqualTo(SearchHit.Kind.TRANSLATION);
          assertThat(h.id()).isEqualTo(hello);
          assertThat(h.lessonTitle()).isEqualTo("Lecture 3");
          assertThat(h.atMs()).isZero();
          assertThat(h.snippet()).contains(SearchHit.MARK_START + "célula" + SearchHit.MARK_END);
        });
    assertThat(segments.searchInLesson(en, "proces")).containsExactly(bye);
    assertThat(segments.searchInLesson(en, "cell")).containsExactly(hello); // the original too

    // Text and translation both match: one row in the results.
    assertThat(segments.searchAll("mitosis", 50)).hasSize(2);
    assertThat(new SearchService(segments).searchAll("mitosis"))
        .singleElement()
        .satisfies(
            g -> assertThat(g.hits()).singleElement().extracting(SearchHit::id).isEqualTo(bye));

    // A new translation replaces the old one in the index; a corrected paragraph drops its
    // translation (V002 trigger), and so does a deleted lesson.
    translations.saveTexts(en, java.util.Map.of(hello, "La celda se divide."));
    assertThat(segments.searchAll("celula", 50)).isEmpty();
    assertThat(segments.searchAll("celda", 50)).hasSize(1);
    segments.updateText(hello, "The cell splits.");
    assertThat(segments.searchAll("celda", 50)).isEmpty();
    new SqliteLessonRepository(db).delete(en);
    assertThat(segments.searchAll("proceso", 50)).isEmpty();
  }

  @Test
  void bookmarksComeWithTheirClassAndParagraph() {
    List<BookmarkEntry> all = new BookmarkService(bookmarks).all(false);
    assertThat(all)
        .extracting(BookmarkEntry::subjectName)
        .containsExactly("Bases de datos", "Cálculo");
    assertThat(all.get(0).text()).isEqualTo("La segunda forma normal quita dependencias.");
    // No paragraph id: the one playing at that minute.
    assertThat(all.get(1).text()).isEqualTo("La derivada es una razón de cambio.");
    assertThat(new BookmarkService(bookmarks).all(true))
        .singleElement()
        .satisfies(e -> assertThat(e.lessonTitle()).isEqualTo("Normalización"));
  }
}
