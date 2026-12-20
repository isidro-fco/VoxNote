package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.repository.DataAccessException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * The single SQLite connection of the app. Access is serialised: SQLite allows one writer, and the
 * app's load (one user) does not need a pool.
 */
public final class Database implements AutoCloseable {

  /** Work done with the connection. */
  @FunctionalInterface
  public interface SqlWork<T> {
    T run(Connection connection) throws SQLException;
  }

  private final Connection connection;
  private final Clock clock;

  private Database(Connection connection, Clock clock) {
    this.connection = connection;
    this.clock = clock;
  }

  /** Opens (creating if needed) the database file and applies pending migrations. */
  public static Database open(Path file, Clock clock) {
    try {
      Files.createDirectories(file.toAbsolutePath().getParent());
      Database db = connect("jdbc:sqlite:" + file.toAbsolutePath(), clock);
      db.pragma("PRAGMA journal_mode = WAL");
      return db;
    } catch (java.io.IOException e) {
      throw new DataAccessException("Cannot create " + file.getParent(), e);
    }
  }

  /** A private in-memory database, for tests. */
  public static Database inMemory(Clock clock) {
    return connect("jdbc:sqlite::memory:", clock);
  }

  private static Database connect(String url, Clock clock) {
    try {
      Database db = new Database(DriverManager.getConnection(url), clock);
      db.pragma("PRAGMA foreign_keys = ON");
      db.pragma("PRAGMA busy_timeout = 5000");
      MigrationRunner.migrate(db);
      return db;
    } catch (SQLException e) {
      throw new DataAccessException("Cannot open database " + url, e);
    }
  }

  /** Runs read-only work. */
  public synchronized <T> T read(SqlWork<T> work) {
    try {
      return work.run(connection);
    } catch (SQLException e) {
      throw new DataAccessException(e.getMessage(), e);
    }
  }

  /** Runs work in a transaction, rolled back if it fails. */
  public synchronized <T> T write(SqlWork<T> work) {
    try {
      connection.setAutoCommit(false);
      try {
        T result = work.run(connection);
        connection.commit();
        return result;
      } catch (SQLException | RuntimeException e) {
        connection.rollback();
        throw e;
      } finally {
        connection.setAutoCommit(true);
      }
    } catch (SQLException e) {
      throw new DataAccessException(e.getMessage(), e);
    }
  }

  /** Current time, truncated to milliseconds, from the injected clock. */
  public Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }

  private void pragma(String sql) {
    read(c -> {
      try (Statement st = c.createStatement()) {
        st.execute(sql);
      }
      return null;
    });
  }

  @Override
  public synchronized void close() {
    try {
      connection.close();
    } catch (SQLException e) {
      throw new DataAccessException("Cannot close database", e);
    }
  }
}
