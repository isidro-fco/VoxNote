package dev.voxnote.model;

import static org.assertj.core.api.Assertions.assertThat;

import dev.voxnote.model.engine.EngineLocator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppHomeTest {

  @TempDir Path dir;

  @AfterEach
  void clear() {
    System.clearProperty("voxnote.home");
  }

  @Test
  void withoutTheLauncherPropertyItIsTheWorkingDirectory() {
    assertThat(AppHome.installed()).isFalse();
    assertThat(AppHome.dir()).isEqualTo(Path.of("").toAbsolutePath());
  }

  @Test
  void theInstalledEnginesAreFoundFromAnyWorkingDirectory() throws Exception {
    String exe =
        System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")
            ? "voxnote-asr.exe"
            : "voxnote-asr";
    Path engines = Files.createDirectories(dir.resolve("lib").resolve("engines"));
    Path asr = Files.createFile(engines.resolve(exe));
    asr.toFile().setExecutable(true);
    // The launcher passes $APPDIR/.. (lib/app/.. on Linux).
    System.setProperty("voxnote.home", dir.resolve("lib").resolve("app").resolve("..").toString());
    assertThat(AppHome.installed()).isTrue();
    assertThat(AppHome.dir()).isEqualTo(dir.resolve("lib"));
    assertThat(EngineLocator.find("voxnote-asr")).contains(asr);
  }

  @Test
  void contentInsideTheAppFolderIsAlsoFound() throws Exception {
    Files.createDirectories(dir.resolve("app").resolve("engines"));
    System.setProperty("voxnote.home", dir.toString());
    assertThat(AppHome.dir()).isEqualTo(dir.resolve("app"));
  }
}
