package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.QuizItem;
import dev.voxnote.model.repository.StudyRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** SQLite implementation of {@link StudyRepository}. */
public final class SqliteStudyRepository implements StudyRepository {

  private final Database db;

  public SqliteStudyRepository(Database db) {
    this.db = db;
  }

  @Override
  public void save(
      long lessonId,
      String summaryJson,
      String modelId,
      String promptVersion,
      List<QuizItem> quiz) {
    var now = db.now();
    db.write(c -> {
      Jdbc.update(
          c,
          "INSERT INTO summary(lesson_id, json, model_id, prompt_version, created_at)"
              + " VALUES (?, ?, ?, ?, ?) ON CONFLICT(lesson_id) DO UPDATE SET json = excluded.json,"
              + " model_id = excluded.model_id, prompt_version = excluded.prompt_version,"
              + " created_at = excluded.created_at",
          lessonId,
          summaryJson,
          modelId,
          promptVersion,
          now);
      Jdbc.update(c, "DELETE FROM quiz_item WHERE lesson_id = ?", lessonId);
      for (QuizItem q : quiz) {
        Jdbc.insert(
            c,
            "INSERT INTO quiz_item(lesson_id, question, answer, at_ms) VALUES (?, ?, ?, ?)",
            lessonId,
            q.question(),
            q.answer(),
            q.atMs());
      }
      return null;
    });
  }

  @Override
  public Optional<StoredSummary> findSummary(long lessonId) {
    return db.read(c ->
        Jdbc.one(
            c,
            "SELECT lesson_id, json, model_id, prompt_version, created_at FROM summary"
                + " WHERE lesson_id = ?",
            rs ->
                new StoredSummary(
                    rs.getLong("lesson_id"),
                    rs.getString("json"),
                    rs.getString("model_id"),
                    rs.getString("prompt_version"),
                    Jdbc.instant(rs, "created_at")),
            lessonId));
  }

  @Override
  public List<QuizItem> findQuiz(long lessonId) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT id, lesson_id, question, answer, at_ms, times_known, times_again"
                + " FROM quiz_item WHERE lesson_id = ? ORDER BY id",
            this::map,
            lessonId));
  }

  @Override
  public void recordAnswer(long quizItemId, boolean known) {
    db.write(c ->
        Jdbc.update(
            c,
            known
                ? "UPDATE quiz_item SET times_known = times_known + 1 WHERE id = ?"
                : "UPDATE quiz_item SET times_again = times_again + 1 WHERE id = ?",
            quizItemId));
  }

  @Override
  public void delete(long lessonId) {
    db.write(c -> {
      Jdbc.update(c, "DELETE FROM quiz_item WHERE lesson_id = ?", lessonId);
      return Jdbc.update(c, "DELETE FROM summary WHERE lesson_id = ?", lessonId);
    });
  }

  private QuizItem map(ResultSet rs) throws SQLException {
    return new QuizItem(
        rs.getLong("id"),
        rs.getLong("lesson_id"),
        rs.getString("question"),
        rs.getString("answer"),
        rs.getLong("at_ms"),
        rs.getInt("times_known"),
        rs.getInt("times_again"));
  }
}
