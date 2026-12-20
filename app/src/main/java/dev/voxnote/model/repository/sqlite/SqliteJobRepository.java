package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Job;
import dev.voxnote.model.domain.JobKind;
import dev.voxnote.model.domain.JobStatus;
import dev.voxnote.model.repository.JobRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** SQLite implementation of {@link JobRepository}. */
public final class SqliteJobRepository implements JobRepository {

  private static final String COLUMNS =
      "id, lesson_id, kind, status, progress, error, created_at, updated_at";

  private final Database db;

  public SqliteJobRepository(Database db) {
    this.db = db;
  }

  @Override
  public Job create(long lessonId, JobKind kind) {
    Instant now = db.now();
    long id =
        db.write(c ->
            Jdbc.insert(
                c,
                "INSERT INTO job(lesson_id, kind, status, progress, created_at, updated_at)"
                    + " VALUES (?, ?, ?, 0, ?, ?)",
                lessonId,
                kind,
                JobStatus.QUEUED,
                now,
                now));
    return new Job(id, lessonId, kind, JobStatus.QUEUED, 0, null, now, now);
  }

  @Override
  public Optional<Job> findById(long id) {
    return db.read(c -> Jdbc.one(c, "SELECT " + COLUMNS + " FROM job WHERE id = ?", this::map, id));
  }

  @Override
  public List<Job> findUnfinished() {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT "
                + COLUMNS
                + " FROM job WHERE status IN ('QUEUED', 'RUNNING')"
                + " ORDER BY created_at, id",
            this::map));
  }

  @Override
  public List<Job> findByLesson(long lessonId) {
    return db.read(c ->
        Jdbc.query(
            c,
            "SELECT " + COLUMNS + " FROM job WHERE lesson_id = ? ORDER BY created_at, id",
            this::map,
            lessonId));
  }

  @Override
  public void updateStatus(long id, JobStatus status, String error) {
    db.write(c ->
        Jdbc.update(
            c,
            "UPDATE job SET status = ?, error = ?, updated_at = ? WHERE id = ?",
            status,
            error,
            db.now(),
            id));
  }

  @Override
  public void updateProgress(long id, double progress) {
    double clamped = Math.max(0, Math.min(1, progress));
    db.write(c ->
        Jdbc.update(
            c, "UPDATE job SET progress = ?, updated_at = ? WHERE id = ?", clamped, db.now(), id));
  }

  private Job map(ResultSet rs) throws SQLException {
    return new Job(
        rs.getLong("id"),
        Jdbc.nullableLong(rs, "lesson_id"),
        JobKind.valueOf(rs.getString("kind")),
        JobStatus.valueOf(rs.getString("status")),
        rs.getDouble("progress"),
        rs.getString("error"),
        Jdbc.instant(rs, "created_at"),
        Jdbc.instant(rs, "updated_at"));
  }
}
