package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Translation;
import dev.voxnote.model.repository.TranslationRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** SQLite implementation of {@link TranslationRepository}. */
public final class SqliteTranslationRepository implements TranslationRepository {

  private final Database db;

  public SqliteTranslationRepository(Database db) {
    this.db = db;
  }

  @Override
  public Map<Long, String> findTexts(long lessonId) {
    return db.read(c -> {
      Map<Long, String> texts = new LinkedHashMap<>();
      Jdbc.query(
          c,
          "SELECT t.segment_id, t.text FROM segment_translation t"
              + " JOIN segment s ON s.id = t.segment_id WHERE t.lesson_id = ? ORDER BY s.idx",
          rs -> texts.put(rs.getLong(1), rs.getString(2)),
          lessonId);
      return texts;
    });
  }

  @Override
  public void saveTexts(long lessonId, Map<Long, String> textsBySegment) {
    db.write(c -> {
      for (Map.Entry<Long, String> e : textsBySegment.entrySet()) {
        Jdbc.update(
            c,
            "INSERT INTO segment_translation(segment_id, lesson_id, text) VALUES (?, ?, ?)"
                + " ON CONFLICT(segment_id) DO UPDATE SET text = excluded.text",
            e.getKey(),
            lessonId,
            e.getValue());
      }
      return null;
    });
  }

  @Override
  public Optional<Translation> find(long lessonId) {
    return db.read(c ->
        Jdbc.one(
            c,
            "SELECT lesson_id, language, source_language, model_id, prompt_version, created_at"
                + " FROM translation WHERE lesson_id = ?",
            rs ->
                new Translation(
                    rs.getLong("lesson_id"),
                    rs.getString("language"),
                    rs.getString("source_language"),
                    rs.getString("model_id"),
                    rs.getString("prompt_version"),
                    Jdbc.instant(rs, "created_at")),
            lessonId));
  }

  @Override
  public void saveInfo(Translation t) {
    db.write(c ->
        Jdbc.update(
            c,
            "INSERT INTO translation(lesson_id, language, source_language, model_id,"
                + " prompt_version, created_at) VALUES (?, ?, ?, ?, ?, ?)"
                + " ON CONFLICT(lesson_id) DO UPDATE SET language = excluded.language,"
                + " source_language = excluded.source_language, model_id = excluded.model_id,"
                + " prompt_version = excluded.prompt_version, created_at = excluded.created_at",
            t.lessonId(),
            t.language(),
            t.sourceLanguage(),
            t.modelId(),
            t.promptVersion(),
            t.createdAt() == null ? db.now() : t.createdAt()));
  }

  @Override
  public void delete(long lessonId) {
    db.write(c -> {
      Jdbc.update(c, "DELETE FROM segment_translation WHERE lesson_id = ?", lessonId);
      Jdbc.update(c, "DELETE FROM translation WHERE lesson_id = ?", lessonId);
      return null;
    });
  }
}
