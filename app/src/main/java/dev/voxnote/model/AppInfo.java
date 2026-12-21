package dev.voxnote.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** What Configuración › Acerca de shows, and how much the data folder takes. */
public final class AppInfo {

  public static final String VERSION = "1.2.2";

  /** Third-party parts shipped with the app: name, license (THIRD_PARTY_NOTICES.md). */
  public static final List<String[]> LICENSES =
      List.of(
          new String[] {"whisper.cpp", "MIT"},
          new String[] {"llama.cpp", "MIT"},
          new String[] {"FFmpeg", "LGPL-2.1+"},
          new String[] {"yt-dlp (enlaces)", "Unlicense; sus componentes, en THIRD_PARTY_LICENSES"},
          new String[] {"Deno (JavaScript para YouTube)", "MIT"},
          new String[] {"Runtime de Java (OpenJDK) y OpenJFX", "GPL-2.0 con Classpath Exception"},
          new String[] {"Apache PDFBox", "Apache-2.0"},
          new String[] {"SQLite JDBC", "Apache-2.0"},
          new String[] {"Jackson", "Apache-2.0"},
          new String[] {"BootstrapFX y SLF4J", "MIT"},
          new String[] {"Logback", "LGPL-2.1"},
          new String[] {"Plus Jakarta Sans y JetBrains Mono", "SIL OFL 1.1"},
          new String[] {"Modelos Whisper (OpenAI) y Qwen3", "MIT y Apache-2.0"});

  private AppInfo() {}

  /** Bytes used by models and by the classes' audio. */
  public record Usage(long models, long media) {}

  public static Usage usage(AppPaths paths) {
    return new Usage(size(paths.root().resolve("models")), size(paths.root().resolve("media")));
  }

  static long size(Path dir) {
    if (!Files.isDirectory(dir)) {
      return 0;
    }
    try (Stream<Path> files = Files.walk(dir)) {
      return files
          .filter(Files::isRegularFile)
          .mapToLong(f -> {
            try {
              return Files.size(f);
            } catch (IOException e) {
              return 0;
            }
          })
          .sum();
    } catch (IOException | UncheckedIOException e) {
      return 0;
    }
  }
}
