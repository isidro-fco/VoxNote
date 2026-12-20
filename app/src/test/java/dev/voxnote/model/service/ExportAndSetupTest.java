package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.DiskSpace;
import dev.voxnote.model.export.ExportFormat;
import dev.voxnote.model.jobs.JobQueue;
import dev.voxnote.model.media.FfmpegService;
import dev.voxnote.model.repository.LessonRepository.NewLesson;
import dev.voxnote.model.repository.MemorySettingRepository;
import dev.voxnote.model.repository.sqlite.Database;
import dev.voxnote.model.repository.sqlite.SqliteBookmarkRepository;
import dev.voxnote.model.repository.sqlite.SqliteJobRepository;
import dev.voxnote.model.repository.sqlite.SqliteLessonRepository;
import dev.voxnote.model.repository.sqlite.SqliteNoteRepository;
import dev.voxnote.model.repository.sqlite.SqliteSegmentRepository;
import dev.voxnote.model.repository.sqlite.SqliteStudyRepository;
import dev.voxnote.model.repository.sqlite.SqliteSubjectRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Export edge cases, free-space checks and when Primer arranque shows (ROADMAP §9.1, §9.6). */
class ExportAndSetupTest {

  @TempDir Path dir;

  @AfterEach
  void realDisk() {
    DiskSpace.simulate(null);
  }

  @Test
  void fileNamesAreSafeEverywhere() {
    assertThat(ExportService.fileSafe("Cálculo - Clase 3: límites/continuidad · ¿qué?"))
        .isEqualTo("Calculo - Clase 3 limites continuidad ¿que");
    assertThat(ExportService.fileSafe("***")).isEqualTo("clase");
    assertThat(ExportService.fileSafe("a".repeat(300))).hasSize(100);
  }

  @Test
  void aLessonWithoutTextIsNotExportedAndNothingIsLeftBehind() {
    try (Database db = Database.inMemory(Clock.systemUTC())) {
      var lessons = new SqliteLessonRepository(db);
      var subjects = new SqliteSubjectRepository(db);
      long s = subjects.create("Física", "#F59E0B").id();
      long id = lessons.create(new NewLesson(s, "Vacía", null, "es")).id();
      ExportService exports =
          new ExportService(
              lessons,
              subjects,
              new SqliteSegmentRepository(db),
              new SqliteNoteRepository(db),
              new SqliteBookmarkRepository(db),
              new SqliteStudyRepository(db),
              ZoneId.of("UTC"));
      assertThatThrownBy(() -> exports.export(id, ExportFormat.PDF, dir.resolve("x.pdf")))
          .hasMessage("Esta clase todavía no tiene texto para exportar.");
      assertThat(dir.resolve("x.pdf")).doesNotExist();
      assertThat(exports.suggestedName(id, ExportFormat.SRT)).isEqualTo("Fisica - Vacia.srt");
    }
  }

  @Test
  void importsAreSkippedWhenTheDiskIsFull() throws Exception {
    Path audio = Files.write(dir.resolve("clase.mp3"), new byte[1000]);
    DiskSpace.simulate(p -> 150_000_000L);
    try (Database db = Database.inMemory(Clock.systemUTC());
        JobQueue queue = new JobQueue(new SqliteJobRepository(db))) {
      var lessons = new SqliteLessonRepository(db);
      long s = new SqliteSubjectRepository(db).create("Física", "#F59E0B").id();
      ImportService imports =
          new ImportService(
              lessons,
              queue,
              new FfmpegService(Path.of("ffmpeg")),
              new AppPaths(dir),
              LessonEvents.NONE);
      ImportService.Result r =
          imports.importFiles(List.of(audio), s, new ImportService.Options("es"));
      assertThat(r.queued()).isEmpty();
      assertThat(r.skipped())
          .singleElement()
          .satisfies(m -> assertThat(m).contains("No hay espacio suficiente").contains("150 MB"));
    }
    assertThatThrownBy(() -> DiskSpace.require(dir, 2_000_000_000L, "descargar Small"))
        .hasMessageContaining("hacen falta 2.1 GB más");
    DiskSpace.simulate(p -> -1L); // unknown: never blocks
    DiskSpace.require(dir, Long.MAX_VALUE / 2, "x");
  }

  @Test
  void firstLaunchShowsOnlyOnAFreshInstall() {
    try (Database db = Database.inMemory(Clock.systemUTC())) {
      var lessons = new SqliteLessonRepository(db);
      MemorySettingRepository settings = new MemorySettingRepository();
      OnboardingService onboarding = new OnboardingService(settings, lessons, null);
      assertThat(onboarding.needed()).isTrue();
      onboarding.finish();
      assertThat(onboarding.needed()).isFalse();

      OnboardingService upgraded =
          new OnboardingService(new MemorySettingRepository(), lessons, null);
      long s = new SqliteSubjectRepository(db).create("Física", "#F59E0B").id();
      lessons.create(new NewLesson(s, "Clase", null, "es"));
      assertThat(upgraded.needed()).as("someone who already has classes").isFalse();
      assertThat(OnboardingService.size(2_480_000_000L)).isEqualTo("2.5 GB");
      assertThat(OnboardingService.size(488_000_000L)).isEqualTo("488 MB");
    }
  }
}
