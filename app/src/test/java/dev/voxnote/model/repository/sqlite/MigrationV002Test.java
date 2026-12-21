package dev.voxnote.model.repository.sqlite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A database made by v1.1 (schema 1) is upgraded to schema 2 without losing its jobs. */
class MigrationV002Test {

  @Test
  void upgradesAVersionOneDatabase(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("voxnote.db");
    try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file);
        Statement st = c.createStatement()) {
      for (String sql : MigrationRunner.statements(resource("V001__init.sql"))) {
        st.execute(sql);
      }
      st.execute(
          "INSERT INTO subject(id, name, color, created_at) VALUES (1, 'Inglés', '#34D399',"
              + " '2026-12-19T00:00:00Z')");
      st.execute(
          "INSERT INTO lesson(id, subject_id, title, audio_path, duration_ms, status, created_at)"
              + " VALUES (1, 1, 'Lecture 3', 'a.m4a', 60000, 'READY', '2026-12-19T00:00:00Z')");
      st.execute(
          "INSERT INTO job(id, lesson_id, kind, status, progress, created_at, updated_at) VALUES"
              + " (7, 1, 'TRANSCRIBE', 'DONE', 1, '2026-12-19T00:00:00Z',"
              + " '2026-12-19T00:00:00Z')");
    }

    try (Database db = Database.open(file, Clock.systemUTC())) {
      assertThat(MigrationRunner.currentVersion(db)).isEqualTo(MigrationRunner.MIGRATIONS.size());
      db.write(c -> {
        try (Statement st = c.createStatement()) {
          ResultSet rs = st.executeQuery("SELECT id, kind, status FROM job");
          assertThat(rs.next()).isTrue();
          assertThat(rs.getLong(1)).isEqualTo(7);
          assertThat(rs.getString(2)).isEqualTo("TRANSCRIBE");
          assertThat(rs.getString(3)).isEqualTo("DONE");

          st.execute(
              "INSERT INTO job(lesson_id, kind, status, created_at, updated_at) VALUES"
                  + " (1, 'DOWNLOAD', 'QUEUED', 'x', 'x'), (1, 'TRANSLATE', 'QUEUED', 'x', 'x')");
          assertThatThrownBy(() ->
                  st.execute(
                      "INSERT INTO job(lesson_id, kind, status, created_at, updated_at) VALUES"
                          + " (1, 'UPLOAD', 'QUEUED', 'x', 'x')"))
              .isInstanceOf(SQLException.class);

          st.execute("UPDATE lesson SET source_url = 'https://example.org/v', translate_to = 'es'");
          st.execute(
              "INSERT INTO segment(id, lesson_id, idx, start_ms, end_ms, text) VALUES"
                  + " (1, 1, 0, 0, 1000, 'Hello')");
          st.execute(
              "INSERT INTO segment_translation(segment_id, lesson_id, text) VALUES (1, 1, 'Hola')");
          st.execute("DELETE FROM segment WHERE id = 1");
          ResultSet left = st.executeQuery("SELECT count(*) FROM segment_translation");
          left.next();
          assertThat(left.getInt(1)).as("translations follow their segment").isZero();
        }
        return null;
      });
    }
  }

  private static String resource(String name) throws Exception {
    try (InputStream in =
        MigrationRunner.class.getResourceAsStream("/dev/voxnote/db/migrations/" + name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
