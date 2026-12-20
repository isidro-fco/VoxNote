package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.repository.SettingRepository;
import java.util.Optional;

/** SQLite implementation of {@link SettingRepository}. */
public final class SqliteSettingRepository implements SettingRepository {

  private final Database db;

  public SqliteSettingRepository(Database db) {
    this.db = db;
  }

  @Override
  public Optional<String> get(String key) {
    return db.read(
        c -> Jdbc.one(c, "SELECT value FROM setting WHERE key = ?", rs -> rs.getString(1), key));
  }

  @Override
  public void put(String key, String value) {
    db.write(c ->
        Jdbc.update(
            c,
            "INSERT INTO setting(key, value) VALUES (?, ?)"
                + " ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            key,
            value));
  }

  @Override
  public void remove(String key) {
    db.write(c -> Jdbc.update(c, "DELETE FROM setting WHERE key = ?", key));
  }
}
