package dev.voxnote.model;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

/**
 * Where VoxNote keeps its files (ROADMAP §6.3, ADR-019).
 *
 * <ul>
 *   <li>Windows: everything in {@code %LOCALAPPDATA%\VoxNote}; the settings file in {@code
 *       %APPDATA%\VoxNote}.
 *   <li>Linux (XDG Base Directory): data in {@code $XDG_DATA_HOME/voxnote} ({@code
 *       ~/.local/share/voxnote}), temporary audio and caches in {@code $XDG_CACHE_HOME/voxnote},
 *       logs in {@code $XDG_STATE_HOME/voxnote} and the settings file in {@code
 *       $XDG_CONFIG_HOME/voxnote}.
 * </ul>
 *
 * <p>The data folder can be moved from Configuración ({@link DataFolder}); the new place is kept in
 * {@code voxnote.properties} in the config folder. The {@code voxnote.data} system property
 * overrides everything (tests and development).
 *
 * @param root lessons database, audio and models
 * @param cache temporary WAV files and engine caches; safe to delete
 * @param state logs
 * @param config the settings file that says where {@code root} is
 */
public record AppPaths(Path root, Path cache, Path state, Path config) {

  static final String DATA_KEY = "data.dir";

  public AppPaths {
    Objects.requireNonNull(root, "root");
    Objects.requireNonNull(cache, "cache");
    Objects.requireNonNull(state, "state");
    Objects.requireNonNull(config, "config");
  }

  /** Everything under one folder: tests and the {@code voxnote.data} override. */
  public AppPaths(Path root) {
    this(root, root, root, root);
  }

  /** The default locations for this operating system, honouring a moved data folder. */
  public static AppPaths detect() {
    String override = System.getProperty("voxnote.data");
    if (override != null && !override.isBlank()) {
      return new AppPaths(Path.of(override));
    }
    return detect(
        System.getProperty("os.name", ""),
        System::getenv,
        Path.of(System.getProperty("user.home")));
  }

  /** {@link #detect()} with the environment passed in, for tests. */
  static AppPaths detect(
      String osName, java.util.function.Function<String, String> env, Path home) {
    AppPaths defaults;
    if (osName.toLowerCase(Locale.ROOT).contains("win")) {
      Path local = dir(env.apply("LOCALAPPDATA"), home.resolve("AppData").resolve("Local"));
      Path roaming = dir(env.apply("APPDATA"), home.resolve("AppData").resolve("Roaming"));
      Path root = local.resolve("VoxNote");
      defaults = new AppPaths(root, root, root, roaming.resolve("VoxNote"));
    } else {
      defaults =
          new AppPaths(
              dir(env.apply("XDG_DATA_HOME"), home.resolve(".local").resolve("share"))
                  .resolve("voxnote"),
              dir(env.apply("XDG_CACHE_HOME"), home.resolve(".cache")).resolve("voxnote"),
              dir(env.apply("XDG_STATE_HOME"), home.resolve(".local").resolve("state"))
                  .resolve("voxnote"),
              dir(env.apply("XDG_CONFIG_HOME"), home.resolve(".config")).resolve("voxnote"));
    }
    Path chosen = defaults.readSetting(DATA_KEY);
    return chosen == null ? defaults : defaults.withRoot(chosen);
  }

  /** XDG: a relative or empty value means "not set". */
  private static Path dir(String value, Path fallback) {
    if (value == null || value.isBlank() || !Path.of(value).isAbsolute()) {
      return fallback;
    }
    return Path.of(value);
  }

  public AppPaths withRoot(Path newRoot) {
    // When everything lived together (Windows), the caches follow the data.
    return cache.equals(root)
        ? new AppPaths(newRoot, newRoot, state, config)
        : new AppPaths(newRoot, cache, state, config);
  }

  public Path settingsFile() {
    return config.resolve("voxnote.properties");
  }

  /** A value of {@code voxnote.properties}, or null. */
  Path readSetting(String key) {
    Properties p = readSettings();
    String value = p.getProperty(key);
    return value == null || value.isBlank() ? null : Path.of(value);
  }

  Properties readSettings() {
    Properties p = new Properties();
    if (Files.isRegularFile(settingsFile())) {
      try (InputStream in = Files.newInputStream(settingsFile())) {
        p.load(in);
      } catch (IOException e) {
        // An unreadable file means the defaults.
      }
    }
    return p;
  }

  void writeSettings(Properties p) throws IOException {
    Files.createDirectories(config);
    Path tmp = config.resolve("voxnote.properties.tmp");
    try (OutputStream out = Files.newOutputStream(tmp)) {
      p.store(out, "VoxNote");
    }
    Files.move(
        tmp,
        settingsFile(),
        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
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
    return cache.resolve("tmp");
  }

  public Path asrModels() {
    return root.resolve("models").resolve("asr");
  }

  public Path llmModels() {
    return root.resolve("models").resolve("llm");
  }

  public Path npuCache() {
    return cache.equals(root) ? root.resolve("cache").resolve("npu") : cache.resolve("npu");
  }

  public Path logs() {
    return state.resolve("logs");
  }
}
