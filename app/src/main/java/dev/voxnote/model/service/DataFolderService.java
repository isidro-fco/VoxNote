package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.DataFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/** Configuración › Tus datos: open the data folder and ask to move it (ADR-019). */
public final class DataFolderService {

  private final AppPaths paths;

  public DataFolderService(AppPaths paths) {
    this.paths = paths;
  }

  public Path current() {
    return paths.root().toAbsolutePath();
  }

  /** Where the data will move at the next start, if a move was asked for. */
  public Optional<Path> pending() {
    return DataFolder.pending(paths);
  }

  /**
   * Asks for the data to move into {@code chosen} at the next start.
   *
   * @return the exact folder the data will be in
   * @throws DataFolder.RejectedException with a message for the user
   */
  public Path requestMove(Path chosen) throws DataFolder.RejectedException {
    try {
      return DataFolder.request(paths, chosen);
    } catch (IOException e) {
      throw new DataFolder.RejectedException("No se pudo guardar el cambio: " + e.getMessage());
    }
  }

  /** Bytes used by models and by the classes' audio. */
  public dev.voxnote.model.AppInfo.Usage usage() {
    return dev.voxnote.model.AppInfo.usage(paths);
  }

  public void cancelMove() throws IOException {
    DataFolder.cancel(paths);
  }

  /**
   * Opens the data folder in the file manager. On Linux {@code xdg-open} works in every desktop
   * (AWT's Desktop needs GTK bits that a jlink runtime and Wayland sessions may lack).
   */
  public void openInFileManager() throws IOException {
    Path folder = current();
    Files.createDirectories(folder);
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    if (os.contains("linux")) {
      new ProcessBuilder("xdg-open", folder.toString())
          .redirectErrorStream(true)
          .redirectOutput(ProcessBuilder.Redirect.DISCARD)
          .start();
    } else if (os.contains("win")) {
      new ProcessBuilder("explorer.exe", folder.toString()).start();
    } else {
      java.awt.Desktop.getDesktop().open(folder.toFile());
    }
  }
}
