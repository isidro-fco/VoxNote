package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Bookmark;
import dev.voxnote.model.domain.BookmarkTag;
import dev.voxnote.model.repository.BookmarkRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** SQLite implementation of {@link BookmarkRepository}. */
public final class SqliteBookmarkRepository implements BookmarkRepository {

  private static final String COLUMNS = "id, lesson_id, segment_id, at_ms, tag, created_at";

  private final Database db;

  public SqliteBookmarkRepository(Database db) {
    this.db = db;
  }

  @Override
  public Bookmark insert(long lessonId, Long segmentId, long atMs, BookmarkTag tag) {
    long id =
        db.write(c ->
            Jdbc.insert(
                c,
                "INSERT INTO bookmark(lesson_id, segment_id, at_ms, tag, created_at)"
                    + " VALUES (?, ?, ?, ?, ?)",
                lessonId,
                segmentId,
                atMs,
                tag,
                db.now()));
    return findById(id).orElseThrow();
  }

  @Override
  public Optional<Bookmark> findById(long id) {
    return db.read(
        c -> Jdbc.one(c, "SELECT " + COLUMNS + " FROM bookmark WHERE id = ?", this::map, id));
  }

  @Override
  public List<Bookmark> findByLesson(long lessonId) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT " + COLUMNS + " FROM bookmark WHERE lesson_id = ? ORDER BY at_ms, id",
            this::map,
            lessonId));
  }

  @Override
  public java.util.LinkedHashMap<Long, Integer> countExamMarksByLesson() {
    java.util.LinkedHashMap<Long, Integer> out = new java.util.LinkedHashMap<>();
    db.read(c ->
            Jdbc.query(
                c,
                "SELECT lesson_id, COUNT(*) AS marks FROM bookmark WHERE tag = 'EXAM'"
                    + " GROUP BY lesson_id ORDER BY MAX(created_at) DESC, MAX(id) DESC",
                rs -> new long[] {rs.getLong("lesson_id"), rs.getLong("marks")}))
        .forEach(r -> out.put(r[0], (int) r[1]));
    return out;
  }

  @Override
  public void updateTag(long id, BookmarkTag tag) {
    db.write(c -> Jdbc.update(c, "UPDATE bookmark SET tag = ? WHERE id = ?", tag, id));
  }

  @Override
  public void delete(long id) {
    db.write(c -> Jdbc.update(c, "DELETE FROM bookmark WHERE id = ?", id));
  }

  @Override
  public List<dev.voxnote.model.domain.BookmarkEntry> findAllWithContext() {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT b.id, b.lesson_id, b.segment_id, b.at_ms, b.tag, b.created_at,"
                + " l.title, l.subject_id, su.name, su.color,"
                + " COALESCE((SELECT s.text FROM segment s WHERE s.id = b.segment_id),"
                + "  (SELECT s.text FROM segment s WHERE s.lesson_id = b.lesson_id"
                + "   AND s.start_ms <= b.at_ms ORDER BY s.start_ms DESC LIMIT 1), '') AS text"
                + " FROM bookmark b JOIN lesson l ON l.id = b.lesson_id"
                + " JOIN subject su ON su.id = l.subject_id"
                + " ORDER BY su.name COLLATE NOCASE, l.created_at DESC, l.id DESC, b.at_ms, b.id",
            rs ->
                new dev.voxnote.model.domain.BookmarkEntry(
                    map(rs),
                    rs.getString("title"),
                    rs.getLong("subject_id"),
                    rs.getString("name"),
                    rs.getString("color"),
                    rs.getString("text"))));
  }

  private Bookmark map(ResultSet rs) throws SQLException {
    return new Bookmark(
        rs.getLong("id"),
        rs.getLong("lesson_id"),
        Jdbc.nullableLong(rs, "segment_id"),
        rs.getLong("at_ms"),
        BookmarkTag.valueOf(rs.getString("tag")),
        Jdbc.instant(rs, "created_at"));
  }
}
