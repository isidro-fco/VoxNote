package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.SearchHit;
import dev.voxnote.model.domain.Segment;
import dev.voxnote.model.repository.SegmentRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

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

  @Override
  public void updateText(long id, String text) {
    db.write(c -> Jdbc.update(c, "UPDATE segment SET text = ?, edited = 1 WHERE id = ?", text, id));
  }

  /** Far above any real index: moving rows there first keeps UNIQUE(lesson_id, idx) happy. */
  private static final int SHIFT = 1_000_000;

  @Override
  public Segment insertAfter(long lessonId, int afterIdx, long startMs, long endMs, String text) {
    return db.write(c -> {
      Jdbc.update(
          c,
          "UPDATE segment SET idx = idx + ? WHERE lesson_id = ? AND idx > ?",
          SHIFT,
          lessonId,
          afterIdx);
      Jdbc.update(
          c,
          "UPDATE segment SET idx = idx - ? + 1 WHERE lesson_id = ? AND idx >= ?",
          SHIFT,
          lessonId,
          SHIFT);
      long id =
          Jdbc.insert(
              c,
              "INSERT INTO segment(lesson_id, idx, start_ms, end_ms, text, edited)"
                  + " VALUES (?, ?, ?, ?, ?, 1)",
              lessonId,
              afterIdx + 1,
              startMs,
              endMs,
              text);
      return new Segment(id, lessonId, afterIdx + 1, startMs, endMs, text, true);
    });
  }

  @Override
  public void delete(long id) {
    db.write(c -> {
      Optional<long[]> row =
          Jdbc.one(
              c,
              "SELECT lesson_id, idx FROM segment WHERE id = ?",
              rs -> new long[] {rs.getLong(1), rs.getLong(2)},
              id);
      if (row.isEmpty()) {
        return null;
      }
      Jdbc.update(c, "DELETE FROM segment WHERE id = ?", id);
      closeGap(c, row.get()[0], (int) row.get()[1]);
      return null;
    });
  }

  @Override
  public Segment mergeWithNext(long id) {
    return db.write(c -> {
      Segment first =
          Jdbc.one(c, "SELECT * FROM segment WHERE id = ?", this::map, id)
              .orElseThrow(() -> new IllegalArgumentException("No existe el párrafo"));
      Segment second =
          Jdbc.one(
                  c,
                  "SELECT * FROM segment WHERE lesson_id = ? AND idx = ?",
                  this::map,
                  first.lessonId(),
                  first.idx() + 1)
              .orElseThrow(() -> new IllegalArgumentException("Es el último párrafo"));
      String text = (first.text().strip() + " " + second.text().strip()).strip();
      long end = Math.max(first.endMs(), second.endMs());
      Jdbc.update(
          c,
          "UPDATE bookmark SET segment_id = ? WHERE segment_id = ?"
              + " AND NOT EXISTS (SELECT 1 FROM bookmark WHERE segment_id = ?)",
          first.id(),
          second.id(),
          first.id());
      Jdbc.update(c, "DELETE FROM segment WHERE id = ?", second.id());
      Jdbc.update(
          c, "UPDATE segment SET text = ?, end_ms = ?, edited = 1 WHERE id = ?", text, end, id);
      closeGap(c, first.lessonId(), second.idx());
      return new Segment(id, first.lessonId(), first.idx(), first.startMs(), end, text, true);
    });
  }

  /** After the paragraph at {@code idx} left, the following ones move up one place. */
  private static void closeGap(java.sql.Connection c, long lessonId, int idx) throws SQLException {
    Jdbc.update(
        c,
        "UPDATE segment SET idx = idx + ? WHERE lesson_id = ? AND idx > ?",
        SHIFT,
        lessonId,
        idx);
    Jdbc.update(
        c,
        "UPDATE segment SET idx = idx - ? - 1 WHERE lesson_id = ? AND idx >= ?",
        SHIFT,
        lessonId,
        SHIFT);
  }

  @Override
  public List<Long> searchInLesson(long lessonId, String query) {
    String match = Fts.matchExpression(query);
    if (match.isEmpty()) {
      return List.of();
    }
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT s.id FROM segment s WHERE s.lesson_id = ? AND (s.id IN"
                + " (SELECT rowid FROM segment_fts WHERE segment_fts MATCH ?) OR s.id IN"
                + " (SELECT rowid FROM segment_translation_fts"
                + " WHERE segment_translation_fts MATCH ?)) ORDER BY s.idx",
            rs -> rs.getLong(1),
            lessonId,
            match,
            match));
  }

  @Override
  public List<SearchHit> searchAll(String query, int limit) {
    String match = Fts.matchExpression(query);
    if (match.isEmpty()) {
      return List.of();
    }
    String marks = "'" + SearchHit.MARK_START + "', '" + SearchHit.MARK_END + "', '…', 14";
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT h.kind, h.id, h.lesson_id, h.at_ms, h.snip, l.title, l.subject_id, su.name,"
                + " su.color FROM ("
                + " SELECT 'SEGMENT' AS kind, s.id, s.lesson_id, s.start_ms AS at_ms,"
                + "  snippet(segment_fts, 0, "
                + marks
                + ") AS snip, bm25(segment_fts) AS score"
                + "  FROM segment_fts JOIN segment s ON s.id = segment_fts.rowid"
                + "  WHERE segment_fts MATCH ?"
                + " UNION ALL"
                + " SELECT 'NOTE', n.id, n.lesson_id, n.at_ms,"
                + "  snippet(note_fts, 0, "
                + marks
                + "), bm25(note_fts)"
                + "  FROM note_fts JOIN note n ON n.id = note_fts.rowid"
                + "  WHERE note_fts MATCH ?"
                + " UNION ALL"
                + " SELECT 'TRANSLATION', s.id, s.lesson_id, s.start_ms,"
                + "  snippet(segment_translation_fts, 0, "
                + marks
                + "), bm25(segment_translation_fts)"
                + "  FROM segment_translation_fts"
                + "  JOIN segment s ON s.id = segment_translation_fts.rowid"
                + "  WHERE segment_translation_fts MATCH ?"
                + ") h JOIN lesson l ON l.id = h.lesson_id JOIN subject su ON su.id = l.subject_id"
                + " ORDER BY h.score, l.created_at DESC, h.at_ms LIMIT ?",
            rs ->
                new SearchHit(
                    SearchHit.Kind.valueOf(rs.getString("kind")),
                    rs.getLong("id"),
                    rs.getLong("lesson_id"),
                    rs.getString("title"),
                    rs.getLong("subject_id"),
                    rs.getString("name"),
                    rs.getString("color"),
                    rs.getLong("at_ms"),
                    rs.getString("snip")),
            match,
            match,
            match,
            limit));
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
