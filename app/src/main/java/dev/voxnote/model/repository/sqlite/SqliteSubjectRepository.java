package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.domain.Subject;
import dev.voxnote.model.repository.SubjectRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** SQLite implementation of {@link SubjectRepository}. */
public final class SqliteSubjectRepository implements SubjectRepository {

  private static final String COLUMNS = "id, name, color, created_at";

  private final Database db;

  public SqliteSubjectRepository(Database db) {
    this.db = db;
  }

  @Override
  public Subject create(String name, String color) {
    Instant now = db.now();
    long id =
        db.write(c ->
            Jdbc.insert(
                c,
                "INSERT INTO subject(name, color, created_at) VALUES (?, ?, ?)",
                name.strip(),
                color,
                now));
    return new Subject(id, name.strip(), color, now);
  }

  @Override
  public Optional<Subject> findById(long id) {
    return db.read(
        c -> Jdbc.one(c, "SELECT " + COLUMNS + " FROM subject WHERE id = ?", this::map, id));
  }

  @Override
  public Optional<Subject> findByName(String name) {
    return db.read(c ->
        Jdbc.one(
            c,
            "SELECT " + COLUMNS + " FROM subject WHERE name = ? COLLATE NOCASE",
            this::map,
            name.strip()));
  }

  @Override
  public List<Subject> findAll() {
    return db.read(c ->
        Jdbc.query(
            c, "SELECT " + COLUMNS + " FROM subject ORDER BY name COLLATE NOCASE", this::map));
  }

  @Override
  public void rename(long id, String name) {
    db.write(c -> Jdbc.update(c, "UPDATE subject SET name = ? WHERE id = ?", name.strip(), id));
  }

  @Override
  public void recolor(long id, String color) {
    db.write(c -> Jdbc.update(c, "UPDATE subject SET color = ? WHERE id = ?", color, id));
  }

  @Override
  public void delete(long id) {
    db.write(c -> Jdbc.update(c, "DELETE FROM subject WHERE id = ?", id));
  }

  private Subject map(ResultSet rs) throws SQLException {
    return new Subject(
        rs.getLong("id"),
        rs.getString("name"),
        rs.getString("color"),
        Jdbc.instant(rs, "created_at"));
  }
}
