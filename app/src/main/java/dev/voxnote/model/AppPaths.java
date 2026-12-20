package dev.voxnote.model;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

/**
 * Where VoxNote keeps its files (ROADMAP §6.3): {@code %LOCALAPPDATA%\VoxNote} on Windows, {@code
 * $XDG_DATA_HOME/voxnote} (default {@code ~/.local/share/voxnote}) elsewhere. The {@code
 * voxnote.data} system property overrides it.
 */
public record AppPaths(Path root) {

  public AppPaths {
    Objects.requireNonNull(root, "root");
  }

  /** The default location for this operating system. */
  public static AppPaths detect() {
    String override = System.getProperty("voxnote.data");
    if (override != null && !override.isBlank()) {
      return new AppPaths(Path.of(override));
    }
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    if (os.contains("win")) {
      String local = System.getenv("LOCALAPPDATA");
      Path base =
          local != null
              ? Path.of(local)
              : Path.of(System.getProperty("user.home"), "AppData", "Local");
      return new AppPaths(base.resolve("VoxNote"));
    }
    String xdg = System.getenv("XDG_DATA_HOME");
    Path base =
        xdg != null && !xdg.isBlank()
            ? Path.of(xdg)
            : Path.of(System.getProperty("user.home"), ".local", "share");
    return new AppPaths(base.resolve("voxnote"));
  }

  public Path database() {
    return root.resolve("voxnote.db");
  }

  /** Playback audio and waveform peaks of a lesson. */
  public Path media(long lessonId) {
    return root.resolve("media").resolve(Long.toString(lessonId));
  }

  /** Temporary 16 kHz WAV files, deleted when a job ends. */
  public Path tmp() {
    return root.resolve("tmp");
  }

  public Path asrModels() {
    return root.resolve("models").resolve("asr");
  }

  public Path llmModels() {
    return root.resolve("models").resolve("llm");
  }

  public Path npuCache() {
    return root.resolve("cache").resolve("npu");
  }

  public Path logs() {
    return root.resolve("logs");
  }
}
