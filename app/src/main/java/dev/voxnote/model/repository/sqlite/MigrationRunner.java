package dev.voxnote.model.repository.sqlite;

import dev.voxnote.model.repository.DataAccessException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Applies the SQL files of {@code db/migrations} in order (ROADMAP §6.2). */
public final class MigrationRunner {

  /** Every migration, in order. Version N is the N-th entry. */
  static final List<String> MIGRATIONS =
      List.of(
          "V001__init.sql", "V002__enlaces_y_traduccion.sql", "V003__busqueda_en_traducciones.sql");

  private MigrationRunner() {}

  /** Applies the migrations newer than the database's schema_version. */
  static void migrate(Database db) {
    int current = currentVersion(db);
    for (int version = current + 1; version <= MIGRATIONS.size(); version++) {
      String script = load(MIGRATIONS.get(version - 1));
      int target = version;
      db.write(c -> {
        try (Statement st = c.createStatement()) {
          for (String sql : statements(script)) {
            st.execute(sql);
          }
          st.execute("UPDATE schema_version SET version = " + target);
        }
        return null;
      });
    }
  }

  /** Version of the schema, 0 for an empty database. */
  public static int currentVersion(Database db) {
    return db.read(c -> {
      try (Statement st = c.createStatement();
          ResultSet rs =
              st.executeQuery(
                  "SELECT count(*) FROM sqlite_master WHERE type = 'table'"
                      + " AND name = 'schema_version'")) {
        rs.next();
        if (rs.getInt(1) == 0) {
          return 0;
        }
      }
      try (Statement st = c.createStatement();
          ResultSet rs = st.executeQuery("SELECT max(version) FROM schema_version")) {
        return rs.next() ? rs.getInt(1) : 0;
      }
    });
  }

  /** Splits a script into statements; trigger bodies (BEGIN … END;) stay whole. */
  static List<String> statements(String script) {
    List<String> out = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean inTrigger = false;
    for (String raw : script.split("\n")) {
      String line = raw.replaceAll("--.*$", "").strip();
      if (line.isEmpty()) {
        continue;
      }
      current.append(line).append('\n');
      if (line.toUpperCase(Locale.ROOT).startsWith("CREATE TRIGGER")) {
        inTrigger = true;
      }
      boolean ends = inTrigger ? line.equalsIgnoreCase("END;") : line.endsWith(";");
      if (ends) {
        out.add(current.toString());
        current.setLength(0);
        inTrigger = false;
      }
    }
    if (!current.isEmpty()) {
      throw new IllegalArgumentException("Unterminated statement: " + current);
    }
    return out;
  }

  private static String load(String name) {
    String path = "/dev/voxnote/db/migrations/" + name;
    try (InputStream in = MigrationRunner.class.getResourceAsStream(path)) {
      if (in == null) {
        throw new IllegalStateException("Missing migration " + path);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new DataAccessException("Cannot read " + path, new SQLException(e));
    }
  }
}
