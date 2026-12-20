package dev.voxnote.model;

import java.nio.file.Path;

/**
 * The folder VoxNote is installed in, where {@code engines/} and {@code ffmpeg/} live. The
 * installer's launcher sets {@code voxnote.home} to the folder above its {@code $APPDIR}, where
 * jpackage puts the extra content (the image root on Windows, {@code lib/} on Linux); a shortcut
 * does not start the app there, so the working directory is only the fallback for development.
 */
public final class AppHome {

  private AppHome() {}

  public static Path dir() {
    String home = System.getProperty("voxnote.home");
    if (home != null && !home.isBlank()) {
      Path dir = Path.of(home).toAbsolutePath().normalize();
      // Some jpackage versions put the extra content inside app/ instead of next to it.
      if (!java.nio.file.Files.isDirectory(dir.resolve("engines"))
          && java.nio.file.Files.isDirectory(dir.resolve("app").resolve("engines"))) {
        return dir.resolve("app");
      }
      return dir;
    }
    return Path.of("").toAbsolutePath();
  }

  /** True when running from an installed copy rather than a development checkout. */
  public static boolean installed() {
    String home = System.getProperty("voxnote.home");
    return home != null && !home.isBlank();
  }
}
