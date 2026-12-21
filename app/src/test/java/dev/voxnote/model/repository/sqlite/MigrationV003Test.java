package dev.voxnote.model.repository.sqlite;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.domain.SearchHit;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Translations saved by schema 2 become searchable when the database moves to schema 3. */
class MigrationV003Test {

  @Test
  void indexesTheTranslationsAlreadySaved(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("voxnote.db");
    try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file);
        Statement st = c.createStatement()) {
      for (String name : new String[] {"V001__init.sql", "V002__enlaces_y_traduccion.sql"}) {
        for (String sql : MigrationRunner.statements(resource(name))) {
          st.execute(sql);
        }
      }
      st.execute("UPDATE schema_version SET version = 2");
      st.execute(
          "INSERT INTO subject(id, name, color, created_at) VALUES (1, 'Biología', '#84A98C',"
              + " '2026-12-20T00:00:00Z')");
      st.execute(
          "INSERT INTO lesson(id, subject_id, title, audio_path, duration_ms, status, created_at)"
              + " VALUES (1, 1, 'Lecture 3', 'a.m4a', 60000, 'READY', '2026-12-20T00:00:00Z')");
      st.execute(
          "INSERT INTO segment(id, lesson_id, idx, start_ms, end_ms, text) VALUES"
              + " (5, 1, 0, 7000, 9000, 'The cell divides.')");
      st.execute(
          "INSERT INTO segment_translation(segment_id, lesson_id, text) VALUES"
              + " (5, 1, 'La célula se divide.')");
    }

    try (Database db = Database.open(file, Clock.systemUTC())) {
      assertThat(MigrationRunner.currentVersion(db)).isEqualTo(3);
      assertThat(new SqliteSegmentRepository(db).searchAll("celula", 10))
          .singleElement()
          .satisfies(h -> {
            assertThat(h.kind()).isEqualTo(SearchHit.Kind.TRANSLATION);
            assertThat(h.id()).isEqualTo(5);
            assertThat(h.atMs()).isEqualTo(7000);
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
