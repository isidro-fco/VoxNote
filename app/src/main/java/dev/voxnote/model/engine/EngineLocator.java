package dev.voxnote.model.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Finds an engine binary: the {@code voxnote.engines} system property, then {@code engines/} next
 * to the app, then the CMake build trees of a development checkout.
 */
public final class EngineLocator {

  private static final List<String> DEV_PRESETS =
      List.of(
          "windows-vulkan-release",
          "windows-cpu-release",
          "linux-vulkan-release",
          "linux-cpu-release",
          "linux-cpu-debug");

  private EngineLocator() {}

  /**
   * @param name {@code voxnote-asr} or {@code voxnote-llm}
   */
  public static Optional<Path> find(String name) {
    String exe = isWindows() ? name + ".exe" : name;
    String sub = name.substring(name.indexOf('-') + 1); // asr, llm
    List<Path> candidates = new ArrayList<>();
    String prop = System.getProperty("voxnote.engines");
    if (prop != null && !prop.isBlank()) {
      candidates.add(Path.of(prop).resolve(exe));
    }
    Path cwd = Path.of("").toAbsolutePath();
    candidates.add(cwd.resolve("engines").resolve(exe));
    // Development: walk up to the repo root and look in the build trees.
    for (Path dir = cwd; dir != null; dir = dir.getParent()) {
      Path build = dir.resolve("engines").resolve("build");
      if (Files.isDirectory(build)) {
        for (String preset : DEV_PRESETS) {
          candidates.add(build.resolve(preset).resolve(sub).resolve(exe));
        }
        break;
      }
    }
    return candidates.stream().filter(Files::isExecutable).findFirst();
  }

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }
}
