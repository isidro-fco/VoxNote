package dev.voxnote.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppPathsTest {

  @TempDir Path home;

  @Test
  void linuxFollowsTheXdgDefaults() {
    AppPaths p = AppPaths.detect("Linux", Map.<String, String>of()::get, home);
    assertThat(p.root()).isEqualTo(home.resolve(".local/share/voxnote"));
    assertThat(p.tmp()).isEqualTo(home.resolve(".cache/voxnote/tmp"));
    assertThat(p.logs()).isEqualTo(home.resolve(".local/state/voxnote/logs"));
    assertThat(p.settingsFile()).isEqualTo(home.resolve(".config/voxnote/voxnote.properties"));
    assertThat(p.database()).isEqualTo(home.resolve(".local/share/voxnote/voxnote.db"));
  }

  @Test
  void linuxHonoursXdgVariablesButIgnoresRelativeOnes() {
    Map<String, String> env =
        Map.of(
            "XDG_DATA_HOME", "/srv/data",
            "XDG_CACHE_HOME", "relative/cache",
            "XDG_STATE_HOME", "/srv/state",
            "XDG_CONFIG_HOME", "");
    AppPaths p = AppPaths.detect("Linux", env::get, home);
    assertThat(p.root()).isEqualTo(Path.of("/srv/data/voxnote"));
    assertThat(p.cache()).isEqualTo(home.resolve(".cache/voxnote"));
    assertThat(p.logs()).isEqualTo(Path.of("/srv/state/voxnote/logs"));
    assertThat(p.config()).isEqualTo(home.resolve(".config/voxnote"));
  }

  @Test
  void windowsKeepsEverythingInLocalAppDataAndTheSettingsInAppData() {
    Map<String, String> env =
        Map.of(
            "LOCALAPPDATA",
            home.resolve("Local").toString(),
            "APPDATA",
            home.resolve("Roaming").toString());
    AppPaths p = AppPaths.detect("Windows 11", env::get, home);
    assertThat(p.root()).isEqualTo(home.resolve("Local/VoxNote"));
    assertThat(p.tmp()).isEqualTo(home.resolve("Local/VoxNote/tmp"));
    assertThat(p.logs()).isEqualTo(home.resolve("Local/VoxNote/logs"));
    assertThat(p.config()).isEqualTo(home.resolve("Roaming/VoxNote"));
  }

  @Test
  void aMovedDataFolderIsReadFromTheSettingsFile() throws Exception {
    Path config = Files.createDirectories(home.resolve(".config/voxnote"));
    Properties props = new Properties();
    props.setProperty("data.dir", "/mnt/disco/voxnote");
    try (var out = Files.newOutputStream(config.resolve("voxnote.properties"))) {
      props.store(out, null);
    }
    AppPaths p = AppPaths.detect("Linux", Map.<String, String>of()::get, home);
    assertThat(p.root()).isEqualTo(Path.of("/mnt/disco/voxnote"));
    // Caches and logs stay where XDG puts them.
    assertThat(p.cache()).isEqualTo(home.resolve(".cache/voxnote"));
  }

  @Test
  void oneFolderForTestsKeepsTheOldLayout() {
    AppPaths p = new AppPaths(home);
    assertThat(p.tmp()).isEqualTo(home.resolve("tmp"));
    assertThat(p.logs()).isEqualTo(home.resolve("logs"));
    assertThat(p.npuCache()).isEqualTo(home.resolve("cache/npu"));
  }
}
