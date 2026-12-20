package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Note;
import dev.voxnote.model.repository.NoteRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** SQLite implementation of {@link NoteRepository}. Writes also feed note_fts. */
public final class SqliteNoteRepository implements NoteRepository {

  private static final String COLUMNS = "id, lesson_id, at_ms, text, created_at, updated_at";

  private final Database db;

  public SqliteNoteRepository(Database db) {
    this.db = db;
  }

  @Override
  public Note insert(long lessonId, long atMs, String text) {
    Instant now = db.now();
    long id =
        db.write(c ->
            Jdbc.insert(
                c,
                "INSERT INTO note(lesson_id, at_ms, text, created_at, updated_at)"
                    + " VALUES (?, ?, ?, ?, ?)",
                lessonId,
                atMs,
                text,
                now,
                now));
    return findById(id).orElseThrow();
  }

  @Override
  public Optional<Note> findById(long id) {
    return db.read(
        c -> Jdbc.one(c, "SELECT " + COLUMNS + " FROM note WHERE id = ?", this::map, id));
  }

  @Override
  public List<Note> findByLesson(long lessonId) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT " + COLUMNS + " FROM note WHERE lesson_id = ? ORDER BY at_ms, id",
            this::map,
            lessonId));
  }

  @Override
  public void updateText(long id, String text) {
    db.write(c ->
        Jdbc.update(
            c, "UPDATE note SET text = ?, updated_at = ? WHERE id = ?", text, db.now(), id));
  }

  @Override
  public void delete(long id) {
    db.write(c -> Jdbc.update(c, "DELETE FROM note WHERE id = ?", id));
  }

  private Note map(ResultSet rs) throws SQLException {
    return new Note(
        rs.getLong("id"),
        rs.getLong("lesson_id"),
        rs.getLong("at_ms"),
        rs.getString("text"),
        Jdbc.instant(rs, "created_at"),
        Jdbc.instant(rs, "updated_at"));
  }
}
