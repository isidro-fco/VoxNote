package dev.voxnote.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** V001__init.sql runs on SQLite and its FTS5 search behaves as ROADMAP §6.2 and §9.5 require. */
class MigrationV001Test {

  private Connection db;

  @BeforeEach
  void migrate() throws Exception {
    db = DriverManager.getConnection("jdbc:sqlite::memory:");
    try (Statement st = db.createStatement()) {
      st.execute("PRAGMA foreign_keys = ON");
      for (String sql : statements(load("V001__init.sql"))) {
        st.execute(sql);
      }
      st.execute(
          "INSERT INTO subject(id, name, color, created_at) VALUES (1, 'Bases de datos',"
              + " '#F59E0B', '2026-12-19T00:00:00Z')");
      st.execute(
          "INSERT INTO lesson(id, subject_id, title, audio_path, duration_ms, status, created_at)"
              + " VALUES (1, 1, 'Clase 12 · Normalización', 'a.m4a', 3600000, 'READY',"
              + " '2026-12-19T00:00:00Z')");
    }
  }

  @AfterEach
  void close() throws SQLException {
    db.close();
  }

  @Test
  void createsEveryTableAndRecordsTheVersion() throws SQLException {
    List<String> tables =
        strings(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE '%fts%'"
                + " AND name NOT LIKE 'sqlite_%' ORDER BY name");
    assertThat(tables)
        .containsExactly(
            "bookmark",
            "job",
            "lesson",
            "note",
            "quiz_item",
            "schema_version",
            "segment",
            "setting",
            "subject",
            "summary");
    assertThat(strings("SELECT version FROM schema_version")).containsExactly("1");
  }

  @Test
  void searchIgnoresAccentsAndFollowsEdits() throws SQLException {
    exec(
        "INSERT INTO segment(id, lesson_id, idx, start_ms, end_ms, text) VALUES"
            + " (1, 1, 0, 0, 5000, 'Hoy vemos la normalización de tablas'),"
            + " (2, 1, 1, 5000, 9000, 'La segunda forma normal')");

    assertThat(search("normalizacion")).containsExactly("1");
    assertThat(search("NORMAL*")).containsExactlyInAnyOrder("1", "2");

    exec("UPDATE segment SET text = 'Hoy vemos índices', edited = 1 WHERE id = 1");
    assertThat(search("normalizacion")).isEmpty();
    assertThat(search("indices")).containsExactly("1");

    exec("DELETE FROM segment WHERE id = 2");
    assertThat(search("segunda")).isEmpty();
  }

  @Test
  void notesAreSearchableToo() throws SQLException {
    exec(
        "INSERT INTO note(id, lesson_id, at_ms, text, created_at, updated_at) VALUES"
            + " (1, 1, 60000, 'Repasar la 3FN para el examen', 'x', 'x')");
    assertThat(strings("SELECT rowid FROM note_fts WHERE note_fts MATCH 'examen'"))
        .containsExactly("1");
  }

  @Test
  void deletingASubjectCascadesToItsLessons() throws SQLException {
    exec("INSERT INTO segment(lesson_id, idx, start_ms, end_ms, text) VALUES (1, 0, 0, 1, 'x')");
    exec("DELETE FROM subject WHERE id = 1");
    assertThat(strings("SELECT count(*) FROM lesson")).containsExactly("0");
    assertThat(strings("SELECT count(*) FROM segment")).containsExactly("0");
  }

  @Test
  void rejectsUnknownStatusesAndTags() {
    assertThatThrownBy(() -> exec("UPDATE lesson SET status = 'DONE' WHERE id = 1"))
        .isInstanceOf(SQLException.class);
    assertThatThrownBy(() ->
            exec(
                "INSERT INTO bookmark(lesson_id, at_ms, tag, created_at)"
                    + " VALUES (1, 0, 'STAR', 'x')"))
        .isInstanceOf(SQLException.class);
  }

  private List<String> search(String query) throws SQLException {
    return strings(
        "SELECT rowid FROM segment_fts WHERE segment_fts MATCH '" + query + "' ORDER BY rowid");
  }

  private void exec(String sql) throws SQLException {
    try (Statement st = db.createStatement()) {
      st.execute(sql);
    }
  }

  private List<String> strings(String sql) throws SQLException {
    List<String> out = new ArrayList<>();
    try (Statement st = db.createStatement();
        ResultSet rs = st.executeQuery(sql)) {
      while (rs.next()) {
        out.add(rs.getString(1));
      }
    }
    return out;
  }

  private static String load(String name) throws IOException {
    try (InputStream in =
        MigrationV001Test.class.getResourceAsStream("/dev/voxnote/db/migrations/" + name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  /** Splits a migration into statements; trigger bodies (BEGIN … END;) stay whole. */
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
      if (line.toUpperCase(java.util.Locale.ROOT).startsWith("CREATE TRIGGER")) {
        inTrigger = true;
      }
      boolean ends = inTrigger ? line.equalsIgnoreCase("END;") : line.endsWith(";");
      if (ends) {
        out.add(current.toString());
        current.setLength(0);
        inTrigger = false;
      }
    }
    return out;
  }
}
