package dev.voxnote.model.link;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The JavaScript runtime yt-dlp needs to solve YouTube's challenges (ADR-020). Without one, YouTube
 * answers most downloads with HTTP 403. Order: the Deno that ships with VoxNote, Deno on the
 * computer, then Node 22 or newer (also from nvm, which a menu launcher's PATH misses).
 */
public record JsRuntime(String name, Path path, String version) {

  /** Minimum Node major version yt-dlp accepts. */
  static final int MIN_NODE = 22;

  /** {@code --js-runtimes} value, e.g. {@code deno:/opt/voxnote/lib/yt-dlp/deno}. */
  public String argument() {
    return name + ":" + path;
  }

  /** "Deno 2.9.9" or "Node 24.22.0", for logs and Configuración. */
  public String label() {
    return (name.equals("deno") ? "Deno" : "Node") + (version.isEmpty() ? "" : " " + version);
  }

  /** Finds a runtime; {@code versionOf} runs "--version" (replaceable in tests). */
  static Optional<JsRuntime> find(
      Path appDir, String pathEnv, Path home, Function<Path, Optional<String>> versionOf) {
    String deno = windows() ? "deno.exe" : "deno";
    String node = windows() ? "node.exe" : "node";
    List<Path> denos = new ArrayList<>();
    if (appDir != null) {
      denos.add(appDir.resolve("yt-dlp").resolve(deno));
    }
    denos.addAll(onPath(pathEnv, deno));
    if (home != null) {
      denos.add(home.resolve(".deno").resolve("bin").resolve(deno));
    }
    for (Path p : denos) {
      if (Files.isExecutable(p)) {
        Optional<String> v = versionOf.apply(p);
        if (v.isPresent()) {
          return Optional.of(new JsRuntime("deno", p, number(v.get(), "deno")));
        }
      }
    }
    List<Path> nodes = new ArrayList<>(onPath(pathEnv, node));
    if (home != null) {
      nodes.addAll(nvm(home.resolve(".nvm").resolve("versions").resolve("node"), node));
    }
    nodes.add(Path.of("/usr/local/bin/node"));
    nodes.add(Path.of("/usr/bin/node"));
    String programFiles = System.getenv("ProgramFiles");
    if (programFiles != null) {
      nodes.add(Path.of(programFiles, "nodejs", node));
    }
    for (Path p : nodes) {
      if (Files.isExecutable(p)) {
        Optional<String> v = versionOf.apply(p).map(s -> number(s, "v"));
        if (v.isPresent() && major(v.get()) >= MIN_NODE) {
          return Optional.of(new JsRuntime("node", p, v.get()));
        }
      }
    }
    return Optional.empty();
  }

  /** The real lookup, with this process' PATH and home folder. */
  public static Optional<JsRuntime> find(Path appDir) {
    return find(
        appDir,
        System.getenv("PATH"),
        Path.of(System.getProperty("user.home")),
        JsRuntime::runVersion);
  }

  private static List<Path> onPath(String pathEnv, String exe) {
    List<Path> found = new ArrayList<>();
    if (pathEnv == null) {
      return found;
    }
    for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
      if (!dir.isBlank()) {
        found.add(Path.of(dir).resolve(exe));
      }
    }
    return found;
  }

  /** nvm's installed Node versions, newest first. */
  private static List<Path> nvm(Path versions, String exe) {
    if (!Files.isDirectory(versions)) {
      return List.of();
    }
    try (Stream<Path> dirs = Files.list(versions)) {
      return dirs.sorted(
              Comparator.comparing((Path d) -> versionKey(d.getFileName().toString())).reversed())
          .map(d -> d.resolve("bin").resolve(exe))
          .toList();
    } catch (IOException e) {
      return List.of();
    }
  }

  /** "v24.22.0" → a key that sorts by number. */
  private static String versionKey(String name) {
    StringBuilder key = new StringBuilder();
    for (String part : name.replaceFirst("^v", "").split("\\.")) {
      key.append(String.format("%06d", digits(part)));
    }
    return key.toString();
  }

  static int major(String version) {
    return digits(version.split("\\.")[0]);
  }

  private static int digits(String s) {
    String d = s.replaceAll("\\D.*$", "");
    return d.isEmpty() ? 0 : Integer.parseInt(d.length() > 6 ? d.substring(0, 6) : d);
  }

  /** "deno 2.9.9 (stable, ...)" → "2.9.9"; "v24.22.0" → "24.22.0". */
  static String number(String output, String prefix) {
    String first = output.strip().lines().findFirst().orElse("").strip();
    if (first.startsWith(prefix)) {
      first = first.substring(prefix.length()).strip();
    }
    int space = first.indexOf(' ');
    return space < 0 ? first : first.substring(0, space);
  }

  private static Optional<String> runVersion(Path binary) {
    try {
      Process p =
          new ProcessBuilder(binary.toString(), "--version").redirectErrorStream(true).start();
      String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      if (!p.waitFor(20, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        return Optional.empty();
      }
      return p.exitValue() == 0 && !text.isBlank() ? Optional.of(text) : Optional.empty();
    } catch (IOException e) {
      return Optional.empty();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
  }

  private static boolean windows() {
    return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
  }
}
