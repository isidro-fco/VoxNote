package dev.voxnote.model.repository;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.domain.Translation;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import dev.voxnote.model.repository.sqlite.SqliteTranslationRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TranslationRepositoryTest {

  private final Database db = Database.inMemory(Clock.systemUTC());
  private final SqliteLessonRepository lessons = new SqliteLessonRepository(db);
  private final SqliteSegmentRepository segments = new SqliteSegmentRepository(db);
  private final SqliteTranslationRepository translations = new SqliteTranslationRepository(db);

  @AfterEach
  void close() {
    db.close();
  }

  @Test
  void storesTextsInOrderAndForgetsACorrectedParagraph() {
    long subject = new SqliteSubjectRepository(db).create("Inglés", "#34D399").id();
    long lesson =
        lessons
            .create(new NewLesson(subject, "Lecture", null, "en", "https://example.org/v", "es"))
            .id();
    assertThat(lessons.findById(lesson).orElseThrow().sourceUrl())
        .isEqualTo("https://example.org/v");
    assertThat(lessons.findById(lesson).orElseThrow().translateTo()).isEqualTo("es");
    segments.insert(Segment.of(lesson, 0, 0, 1000, "Hello"));
    segments.insert(Segment.of(lesson, 1, 1000, 2000, "Bye"));
    List<Segment> stored = segments.findByLesson(lesson);
    long first = stored.get(0).id();
    long second = stored.get(1).id();

    translations.saveTexts(lesson, Map.of(second, "Adiós", first, "Hola"));
    assertThat(translations.findTexts(lesson).values()).containsExactly("Hola", "Adiós");
    translations.saveTexts(lesson, Map.of(first, "¡Hola!"));
    assertThat(translations.findTexts(lesson)).containsEntry(first, "¡Hola!");

    segments.updateText(second, "Goodbye");
    assertThat(translations.findTexts(lesson)).containsOnlyKeys(first);

    translations.saveInfo(new Translation(lesson, "es", "en", "qwen3-4b", "translate.v1", null));
    assertThat(translations.find(lesson).orElseThrow().sourceLanguage()).isEqualTo("en");
    translations.delete(lesson);
    assertThat(translations.findTexts(lesson)).isEmpty();
    assertThat(translations.find(lesson)).isEmpty();
  }
}
