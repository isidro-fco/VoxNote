package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.Lesson;
import dev.voxnote.model.domain.LessonStatus;
import dev.voxnote.model.repository.LessonRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** SQLite implementation of {@link LessonRepository}. */
public final class SqliteLessonRepository implements LessonRepository {

  private static final String COLUMNS =
      "id, subject_id, title, source_path, audio_path, peaks_path, duration_ms, language,"
          + " detected_language, model_id, device, status, last_position_ms, recorded_at,"
          + " created_at, source_url, translate_to";

  private final Database db;

  public SqliteLessonRepository(Database db) {
    this.db = db;
  }

  @Override
  public Lesson create(NewLesson lesson) {
    Instant now = db.now();
    long id =
        db.write(c ->
            Jdbc.insert(
                c,
                "INSERT INTO lesson(subject_id, title, source_path, audio_path, duration_ms,"
                    + " language, status, created_at, source_url, translate_to)"
                    + " VALUES (?, ?, ?, '', 0, ?, ?, ?, ?, ?)",
                lesson.subjectId(),
                lesson.title(),
                lesson.sourcePath(),
                lesson.language(),
                LessonStatus.QUEUED,
                now,
                lesson.sourceUrl(),
                lesson.translateTo()));
    return findById(id).orElseThrow();
  }

  @Override
  public Optional<Lesson> findById(long id) {
    return db.read(
        c -> Jdbc.one(c, "SELECT " + COLUMNS + " FROM lesson WHERE id = ?", this::map, id));
  }

  @Override
  public List<Lesson> findBySubject(long subjectId) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT " + COLUMNS + " FROM lesson WHERE subject_id = ? ORDER BY created_at, id",
            this::map,
            subjectId));
  }

  @Override
  public List<Lesson> findRecent(int limit) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT " + COLUMNS + " FROM lesson ORDER BY created_at DESC, id DESC LIMIT ?",
            this::map,
            limit));
  }

  @Override
  public void updateStatus(long id, LessonStatus status) {
    db.write(c -> Jdbc.update(c, "UPDATE lesson SET status = ? WHERE id = ?", status, id));
  }

  @Override
  public void updateSource(long id, String sourcePath, String title) {
    db.write(c ->
        Jdbc.update(
            c, "UPDATE lesson SET source_path = ?, title = ? WHERE id = ?", sourcePath, title, id));
  }

  @Override
  public void updateAudio(long id, String audioPath, String peaksPath, long durationMs) {
    db.write(c ->
        Jdbc.update(
            c,
            "UPDATE lesson SET audio_path = ?, peaks_path = ?, duration_ms = ? WHERE id = ?",
            audioPath,
            peaksPath,
            durationMs,
            id));
  }

  @Override
  public void updateTranscription(long id, String modelId, Device device, String detectedLanguage) {
    db.write(c ->
        Jdbc.update(
            c,
            "UPDATE lesson SET model_id = ?, device = ?, detected_language = ? WHERE id = ?",
            modelId,
            device,
            detectedLanguage,
            id));
  }

  @Override
  public void updateLastPosition(long id, long positionMs) {
    db.write(
        c -> Jdbc.update(c, "UPDATE lesson SET last_position_ms = ? WHERE id = ?", positionMs, id));
  }

  @Override
  public void delete(long id) {
    db.write(c -> Jdbc.update(c, "DELETE FROM lesson WHERE id = ?", id));
  }

  @Override
  public void rename(long id, String title) {
    db.write(c -> Jdbc.update(c, "UPDATE lesson SET title = ? WHERE id = ?", title, id));
  }

  @Override
  public void moveToSubject(long id, long subjectId) {
    db.write(c -> Jdbc.update(c, "UPDATE lesson SET subject_id = ? WHERE id = ?", subjectId, id));
  }

  @Override
  public java.util.Map<Long, Integer> countBySubject() {
    return db.read(c -> {
      java.util.Map<Long, Integer> counts = new java.util.HashMap<>();
      Jdbc.query(
          c,
          "SELECT subject_id, count(*) FROM lesson GROUP BY subject_id",
          rs -> counts.put(rs.getLong(1), rs.getInt(2)));
      return counts;
    });
  }

  private Lesson map(ResultSet rs) throws SQLException {
    String device = rs.getString("device");
    return new Lesson(
        rs.getLong("id"),
        rs.getLong("subject_id"),
        rs.getString("title"),
        rs.getString("source_path"),
        rs.getString("audio_path"),
        rs.getString("peaks_path"),
        rs.getLong("duration_ms"),
        rs.getString("language"),
        rs.getString("detected_language"),
        rs.getString("model_id"),
        device == null ? null : Device.valueOf(device),
        LessonStatus.valueOf(rs.getString("status")),
        rs.getLong("last_position_ms"),
        Jdbc.instant(rs, "recorded_at"),
        Jdbc.instant(rs, "created_at"),
        rs.getString("source_url"),
        rs.getString("translate_to"));
  }
}
