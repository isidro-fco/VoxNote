package dev.voxnote.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Moves the data folder (ROADMAP §6.3, ADR-019). Configuración only records the request; the move
 * happens at the next start, before the database is opened, so nothing is writing while files are
 * copied. The old folder is deleted only after every file was copied and checked.
 */
public final class DataFolder {

  private static final Logger LOG = LoggerFactory.getLogger(DataFolder.class);

  static final String MOVE_KEY = "data.move.to";
  static final String ERROR_KEY = "data.move.error";
  static final String DONE_KEY = "data.move.done";

  /** Written into the new folder while copying, so a half-copied folder can be recognised. */
  static final String MARKER = ".voxnote-moving";

  /** Free space kept on top of the data itself. */
  static final long MARGIN = 200L * 1024 * 1024;

  private DataFolder() {}

  /** Why a folder cannot be used. The message is for the user. */
  public static final class RejectedException extends Exception {
    public RejectedException(String message) {
      super(message);
    }
  }

  /** The result of {@link #applyPending}: where the data is now and what to tell the user. */
  public record Outcome(AppPaths paths, Optional<String> message) {}

  /**
   * Records that the data should move into {@code chosen} at the next start.
   *
   * @return the folder the data will live in: {@code chosen} itself when it is empty, otherwise a
   *     {@code voxnote} folder inside it
   */
  public static Path request(AppPaths paths, Path chosen) throws RejectedException, IOException {
    Path current = paths.root().toAbsolutePath().normalize();
    Path target = chosen.toAbsolutePath().normalize();
    if (target.equals(current)) {
      throw new RejectedException("Tus datos ya están en esa carpeta.");
    }
    if (Files.isDirectory(target) && !isEmpty(target) && !Files.exists(target.resolve(MARKER))) {
      target = target.resolve(isWindows() ? "VoxNote" : "voxnote");
    }
    if (target.equals(current)) {
      throw new RejectedException("Tus datos ya están en esa carpeta.");
    }
    if (target.startsWith(current) || current.startsWith(target)) {
      throw new RejectedException(
          "Elige una carpeta que no esté dentro de la carpeta de datos actual (ni la contenga).");
    }
    if (Files.isDirectory(target) && !isEmpty(target) && !Files.exists(target.resolve(MARKER))) {
      throw new RejectedException(
          "La carpeta " + target + " ya tiene archivos. Elige una carpeta vacía.");
    }
    Path existing = target;
    while (existing != null && !Files.exists(existing)) {
      existing = existing.getParent();
    }
    if (existing == null || !Files.isWritable(existing)) {
      throw new RejectedException("VoxNote no puede escribir en " + target + ".");
    }
    long needed = size(current, null) + MARGIN;
    long free = Files.getFileStore(existing).getUsableSpace();
    if (free < needed) {
      throw new RejectedException(
          "No hay espacio suficiente en "
              + target
              + ": hacen falta "
              + DiskSpace.human(needed - free)
              + " más.");
    }
    Properties p = paths.readSettings();
    p.setProperty(MOVE_KEY, target.toString());
    p.remove(ERROR_KEY);
    paths.writeSettings(p);
    return target;
  }

  /**
   * Before 1.1 the temporary WAVs lived in {@code <data>/tmp} on Linux too; now they are in the XDG
   * cache. Anything left there is a leftover and is removed.
   */
  public static void removeLegacyTemp(AppPaths paths) {
    if (!paths.cache().equals(paths.root())) {
      deleteTree(paths.root().resolve("tmp"));
    }
  }

  /** The folder a requested move will go to, if any. */
  public static Optional<Path> pending(AppPaths paths) {
    return Optional.ofNullable(paths.readSetting(MOVE_KEY));
  }

  public static void cancel(AppPaths paths) throws IOException {
    Properties p = paths.readSettings();
    if (p.remove(MOVE_KEY) != null) {
      paths.writeSettings(p);
    }
  }

  /** Runs a requested move. Call before anything opens the database. Never throws. */
  public static Outcome applyPending(AppPaths paths) {
    Properties p = paths.readSettings();
    String to = p.getProperty(MOVE_KEY);
    if (to == null || to.isBlank()) {
      return new Outcome(paths, Optional.empty());
    }
    Path from = paths.root().toAbsolutePath().normalize();
    Path target = Path.of(to);
    // On Windows the logs live inside the data folder and are being written: they stay behind.
    Path logs = paths.logs().toAbsolutePath().normalize();
    Path skip = logs.startsWith(from) ? logs : null;
    try {
      move(from, target, skip);
      p.setProperty(AppPaths.DATA_KEY, target.toString());
      p.remove(MOVE_KEY);
      p.remove(ERROR_KEY);
      paths.writeSettings(p);
      LOG.info("Data folder moved from {} to {}", from, target);
      deleteOld(from, skip);
      return new Outcome(
          paths.withRoot(target), Optional.of("Tus datos ahora están en " + target + "."));
    } catch (IOException | UncheckedIOException e) {
      LOG.warn("Could not move the data folder to {}", target, e);
      p.remove(MOVE_KEY);
      String message =
          "No se pudo mover la carpeta de datos a " + target + ": " + e.getMessage() + ".";
      p.setProperty(ERROR_KEY, message);
      try {
        paths.writeSettings(p);
      } catch (IOException ignored) {
        // The move is retried at the next start; nothing else to do.
      }
      return new Outcome(paths, Optional.of(message + " Tus datos siguen en " + from + "."));
    }
  }

  /** Copies, checks and only then marks the copy complete. A failed copy is removed. */
  static void move(Path from, Path target, Path skip) throws IOException {
    boolean created = !Files.exists(target);
    Files.createDirectories(target);
    Path marker = target.resolve(MARKER);
    Files.writeString(marker, from.toString());
    try {
      if (Files.isDirectory(from)) {
        copyTree(from, target, skip);
        long expected = size(from, skip);
        long copied = size(target, null) - Files.size(marker);
        if (copied != expected) {
          throw new IOException(
              "se copiaron " + copied + " de " + expected + " bytes; revisa el espacio libre");
        }
      }
      Files.delete(marker);
    } catch (IOException | RuntimeException e) {
      if (created) {
        deleteTree(target);
      } else {
        clearDirectory(target);
      }
      throw e;
    }
  }

  private static void copyTree(Path from, Path to, Path skip) throws IOException {
    Files.walkFileTree(
        from,
        new SimpleFileVisitor<>() {
          @Override
          public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
              throws IOException {
            if (dir.equals(skip)) {
              return FileVisitResult.SKIP_SUBTREE;
            }
            Files.createDirectories(to.resolve(from.relativize(dir).toString()));
            return FileVisitResult.CONTINUE;
          }

          @Override
          public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
              throws IOException {
            Files.copy(
                file,
                to.resolve(from.relativize(file).toString()),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.COPY_ATTRIBUTES,
                LinkOption.NOFOLLOW_LINKS);
            return FileVisitResult.CONTINUE;
          }
        });
  }

  static long size(Path dir, Path skip) throws IOException {
    if (!Files.isDirectory(dir)) {
      return 0;
    }
    try (Stream<Path> files = Files.walk(dir)) {
      return files
          .filter(f -> skip == null || !f.startsWith(skip))
          .filter(f -> Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS))
          .mapToLong(f -> {
            try {
              return Files.size(f);
            } catch (IOException e) {
              throw new UncheckedIOException(e);
            }
          })
          .sum();
    }
  }

  /** Deletes the old folder, except the logs that are still being written. */
  private static void deleteOld(Path from, Path skip) {
    if (skip == null) {
      deleteTree(from);
      return;
    }
    try (Stream<Path> children = Files.list(from)) {
      for (Path c : children.toList()) {
        if (!skip.startsWith(c)) {
          deleteTree(c);
        }
      }
    } catch (IOException e) {
      LOG.warn("Could not clean {}", from, e);
    }
  }

  private static boolean isEmpty(Path dir) throws IOException {
    try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
      return !s.iterator().hasNext();
    }
  }

  private static void clearDirectory(Path dir) {
    try (Stream<Path> children = Files.list(dir)) {
      for (Path c : children.toList()) {
        deleteTree(c);
      }
    } catch (IOException e) {
      LOG.warn("Could not clean {}", dir, e);
    }
  }

  /** Best effort: what cannot be deleted stays and is logged. */
  static void deleteTree(Path dir) {
    if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
      return;
    }
    try (Stream<Path> files = Files.walk(dir)) {
      List<Path> all = files.sorted(java.util.Comparator.reverseOrder()).toList();
      for (Path f : all) {
        try {
          Files.deleteIfExists(f);
        } catch (IOException e) {
          LOG.warn("Could not delete {}", f);
        }
      }
    } catch (IOException e) {
      LOG.warn("Could not delete {}", dir, e);
    }
  }

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }
}
