package dev.voxnote.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataFolderTest {

  @TempDir Path tmp;
  AppPaths paths;

  @BeforeEach
  void data() throws Exception {
    paths =
        new AppPaths(
            tmp.resolve("share/voxnote"),
            tmp.resolve("cache"),
            tmp.resolve("state"),
            tmp.resolve("config"));
    Files.createDirectories(paths.media(1));
    Files.writeString(paths.database(), "base de datos");
    Files.write(paths.media(1).resolve("audio.m4a"), new byte[64_000]);
    Files.createDirectories(paths.asrModels());
    Files.write(paths.asrModels().resolve("modelo.bin"), new byte[10_000]);
  }

  @Test
  void aMoveIsOnlyRecordedThenHappensAtTheNextStart() throws Exception {
    Path target = DataFolder.request(paths, tmp.resolve("disco/voxnote"));
    assertThat(target).isEqualTo(tmp.resolve("disco/voxnote"));
    assertThat(DataFolder.pending(paths)).contains(target);
    assertThat(paths.database()).exists();

    DataFolder.Outcome out = DataFolder.applyPending(paths);

    assertThat(out.paths().root()).isEqualTo(target);
    assertThat(out.message()).hasValueSatisfying(m -> assertThat(m).contains(target.toString()));
    assertThat(target.resolve("voxnote.db")).hasContent("base de datos");
    assertThat(target.resolve("media/1/audio.m4a")).hasSize(64_000);
    assertThat(target.resolve("models/asr/modelo.bin")).exists();
    assertThat(target.resolve(DataFolder.MARKER)).doesNotExist();
    assertThat(paths.root()).doesNotExist();
    assertThat(DataFolder.pending(paths)).isEmpty();
    // The next start finds the data in its new place.
    assertThat(paths.readSetting(AppPaths.DATA_KEY)).isEqualTo(target);
  }

  @Test
  void aFolderWithFilesGetsAVoxnoteFolderInside() throws Exception {
    Path disk = Files.createDirectories(tmp.resolve("Almacenamiento"));
    Files.writeString(disk.resolve("otra cosa.txt"), "hola");
    assertThat(DataFolder.request(paths, disk)).isEqualTo(disk.resolve("voxnote"));
  }

  @Test
  void foldersThatCannotWorkAreRejectedWithAClearMessage() throws Exception {
    assertThatThrownBy(() -> DataFolder.request(paths, paths.root()))
        .isInstanceOf(DataFolder.RejectedException.class)
        .hasMessageContaining("ya están");
    assertThatThrownBy(() -> DataFolder.request(paths, paths.root().resolve("media/adentro")))
        .hasMessageContaining("no esté dentro");
    Path full = Files.createDirectories(tmp.resolve("llena/voxnote"));
    Files.writeString(full.resolve("x"), "x");
    assertThatThrownBy(() -> DataFolder.request(paths, tmp.resolve("llena")))
        .hasMessageContaining("ya tiene archivos");
    assertThat(DataFolder.pending(paths)).isEmpty();
  }

  @Test
  void aFailedMoveKeepsTheDataWhereItWas() throws Exception {
    // A file where the new folder's parent should be: creating it fails.
    Path blocker = Files.writeString(tmp.resolve("bloqueo"), "x");
    DataFolder.request(paths, tmp.resolve("otra"));
    java.util.Properties p = paths.readSettings();
    p.setProperty("data.move.to", blocker.resolve("voxnote").toString());
    paths.writeSettings(p);

    DataFolder.Outcome out = DataFolder.applyPending(paths);

    assertThat(out.paths().root()).isEqualTo(paths.root());
    assertThat(out.message()).hasValueSatisfying(m -> assertThat(m).contains("No se pudo mover"));
    assertThat(paths.database()).hasContent("base de datos");
    assertThat(DataFolder.pending(paths)).isEmpty();
  }

  @Test
  void cancellingForgetsTheRequest() throws Exception {
    DataFolder.request(paths, tmp.resolve("disco"));
    DataFolder.cancel(paths);
    assertThat(DataFolder.pending(paths)).isEmpty();
    assertThat(DataFolder.applyPending(paths).paths()).isEqualTo(paths);
  }

  @Test
  void logsInsideTheDataFolderStayBehind() throws Exception {
    AppPaths windows = new AppPaths(tmp.resolve("Local/VoxNote"));
    Files.createDirectories(windows.logs());
    Files.writeString(windows.logs().resolve("voxnote.log"), "abierto");
    Files.writeString(windows.database(), "db");
    DataFolder.request(windows, tmp.resolve("D/VoxNote"));
    DataFolder.Outcome out = DataFolder.applyPending(windows);
    assertThat(out.paths().root()).isEqualTo(tmp.resolve("D/VoxNote"));
    assertThat(tmp.resolve("D/VoxNote/voxnote.db")).exists();
    assertThat(tmp.resolve("D/VoxNote/logs")).doesNotExist();
    assertThat(windows.logs().resolve("voxnote.log")).exists();
    assertThat(windows.database()).doesNotExist();
  }

  @Test
  void leftoverTempFilesFromBeforeXdgAreRemoved() throws Exception {
    Path old = Files.createDirectories(paths.root().resolve("tmp"));
    Files.writeString(old.resolve("lesson-1.wav"), "x");
    DataFolder.removeLegacyTemp(paths);
    assertThat(old).doesNotExist();
    assertThat(paths.database()).exists();
    // With everything in one folder (Windows, tests) tmp is the real temp folder.
    AppPaths single = new AppPaths(tmp.resolve("uno"));
    Files.createDirectories(single.tmp());
    DataFolder.removeLegacyTemp(single);
    assertThat(single.tmp()).exists();
  }
}
