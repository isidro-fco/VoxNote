package dev.voxnote.model.repository;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteStudyRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tables summary and quiz_item (ROADMAP §9.3, §10.5). */
class SummaryRepositoryTest {

  private Database db;
  private LessonRepository lessons;
  private StudyRepository study;
  private long lesson;
  private long other;

  @BeforeEach
  void open() {
    db = Database.inMemory(Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC));
    long subject = new SqliteSubjectRepository(db).create("Bases de datos", "#F59E0B").id();
    lessons = new SqliteLessonRepository(db);
    study = new SqliteStudyRepository(db);
    lesson = lessons.create(new NewLesson(subject, "Clase 12", "/x.mp4", "es")).id();
    other = lessons.create(new NewLesson(subject, "Clase 13", "/y.mp4", "es")).id();
  }

  @AfterEach
  void close() {
    db.close();
  }

  private List<QuizItem> cards(long id, String... questions) {
    return java.util.Arrays.stream(questions).map(q -> QuizItem.of(id, q, "R " + q, 1000)).toList();
  }

  @Test
  void savesAndReplacesTheSummaryAndItsCards() {
    study.save(
        lesson,
        "{\"points\":[]}",
        "qwen",
        "extract.v1+summary.v1+quiz.v1",
        cards(lesson, "a", "b", "c"));
    study.save(other, "{\"points\":[1]}", "qwen", "v1", cards(other, "x"));

    var stored = study.findSummary(lesson).orElseThrow();
    assertThat(stored.json()).isEqualTo("{\"points\":[]}");
    assertThat(stored.modelId()).isEqualTo("qwen");
    assertThat(stored.promptVersion()).isEqualTo("extract.v1+summary.v1+quiz.v1");
    assertThat(stored.createdAt()).isEqualTo(Instant.parse("2026-12-20T10:00:00Z"));
    assertThat(study.findQuiz(lesson))
        .extracting(QuizItem::question)
        .containsExactly("a", "b", "c");
    assertThat(study.findQuiz(lesson)).allSatisfy(q -> assertThat(q.id()).isPositive());

    study.save(lesson, "{\"points\":[2]}", "qwen", "v2", cards(lesson, "d", "e", "f", "g"));
    assertThat(study.findSummary(lesson).orElseThrow().promptVersion()).isEqualTo("v2");
    assertThat(study.findQuiz(lesson))
        .extracting(QuizItem::question)
        .containsExactly("d", "e", "f", "g");
    assertThat(study.findQuiz(other)).hasSize(1);
  }

  @Test
  void countsReviewAnswers() {
    study.save(lesson, "{}", "qwen", "v1", cards(lesson, "a", "b", "c"));
    QuizItem a = study.findQuiz(lesson).getFirst();
    study.recordAnswer(a.id(), true);
    study.recordAnswer(a.id(), true);
    study.recordAnswer(a.id(), false);
    QuizItem after = study.findQuiz(lesson).getFirst();
    assertThat(after.timesKnown()).isEqualTo(2);
    assertThat(after.timesAgain()).isEqualTo(1);
  }

  @Test
  void deletingTheLessonOrTheMaterialRemovesBoth() {
    study.save(lesson, "{}", "qwen", "v1", cards(lesson, "a", "b", "c"));
    study.save(other, "{}", "qwen", "v1", cards(other, "x", "y", "z"));
    study.delete(lesson);
    assertThat(study.findSummary(lesson)).isEmpty();
    assertThat(study.findQuiz(lesson)).isEmpty();

    lessons.delete(other);
    assertThat(study.findSummary(other)).isEmpty();
    assertThat(study.findQuiz(other)).isEmpty();
  }
}
