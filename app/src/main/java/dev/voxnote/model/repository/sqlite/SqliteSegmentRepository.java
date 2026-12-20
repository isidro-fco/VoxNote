package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.repository.SegmentRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

/** SQLite implementation of {@link SegmentRepository}. Inserts also feed segment_fts. */
public final class SqliteSegmentRepository implements SegmentRepository {

  private final Database db;

  public SqliteSegmentRepository(Database db) {
    this.db = db;
  }

  @Override
  public Segment insert(Segment s) {
    long id =
        db.write(c ->
            Jdbc.insert(
                c,
                "INSERT INTO segment(lesson_id, idx, start_ms, end_ms, text, edited)"
                    + " VALUES (?, ?, ?, ?, ?, ?)",
                s.lessonId(),
                s.idx(),
                s.startMs(),
                s.endMs(),
                s.text(),
                s.edited()));
    return new Segment(id, s.lessonId(), s.idx(), s.startMs(), s.endMs(), s.text(), s.edited());
  }

  @Override
  public List<Segment> findByLesson(long lessonId) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT id, lesson_id, idx, start_ms, end_ms, text, edited FROM segment"
                + " WHERE lesson_id = ? ORDER BY idx",
            this::map,
            lessonId));
  }

  @Override
  public int countByLesson(long lessonId) {
    return db.read(c ->
        Jdbc.one(
                c, "SELECT count(*) FROM segment WHERE lesson_id = ?", rs -> rs.getInt(1), lessonId)
            .orElse(0));
  }

  @Override
  public void deleteByLesson(long lessonId) {
    db.write(c -> Jdbc.update(c, "DELETE FROM segment WHERE lesson_id = ?", lessonId));
  }

  private Segment map(ResultSet rs) throws SQLException {
    return new Segment(
        rs.getLong("id"),
        rs.getLong("lesson_id"),
        rs.getInt("idx"),
        rs.getLong("start_ms"),
        rs.getLong("end_ms"),
        rs.getString("text"),
        rs.getInt("edited") != 0);
  }
}
