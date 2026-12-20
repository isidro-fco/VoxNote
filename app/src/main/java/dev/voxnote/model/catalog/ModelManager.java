package dev.voxnote.model.catalog;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.ModelInfo;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Installs the models of the catalog (ROADMAP §8.4, §9.1):
 *
 * <ul>
 *   <li>Download with resume: bytes go to {@code <file>.part}; a later download continues from
 *       there with an HTTP Range request.
 *   <li>Every file is checked against the catalog's SHA-256 before it is used. A verified file gets
 *       a {@code .verified} marker with its hash, so the check runs once.
 *   <li>"Instalar desde archivo": a file copied from elsewhere (no internet) is identified by its
 *       hash.
 * </ul>
 *
 * Layout: {@code models/<kind>/<id>/<file>}. Blocking; callers run it off the UI thread.
 */
public final class ModelManager {

  /** Bytes done out of the total. Called often; cheap listeners only. */
  @FunctionalInterface
  public interface Progress {
    void update(long done, long total);
  }

  /** How a download ended. */
  public enum Outcome {
    INSTALLED,
    /** Stopped by the caller; the partial file is kept to resume later. */
    PAUSED
  }

  private static final String MARKER = ".verified";
  private static final int BUFFER = 1 << 16;

  private final AppPaths paths;
  private final ModelCatalog catalog;
  private final Downloader downloader;

  public ModelManager(AppPaths paths, ModelCatalog catalog, Downloader downloader) {
    this.paths = paths;
    this.catalog = catalog;
    this.downloader = downloader;
  }

  public ModelCatalog catalog() {
    return catalog;
  }

  /** Where the model's file lives once installed. */
  public Path pathOf(ModelInfo m) {
    return folderOf(m).resolve(m.file());
  }

  private Path folderOf(ModelInfo m) {
    return paths.root().resolve("models").resolve(m.kind().folder()).resolve(m.id());
  }

  private Path partOf(ModelInfo m) {
    return folderOf(m).resolve(m.file() + ".part");
  }

  private Path markerOf(ModelInfo m) {
    return folderOf(m).resolve(MARKER);
  }

  /** Installed and verified. Cheap: checks the size and the marker, not the hash. */
  public boolean isInstalled(ModelInfo m) {
    Path file = pathOf(m);
    try {
      return Files.isRegularFile(file)
          && Files.size(file) == m.sizeBytes()
          && Files.isRegularFile(markerOf(m))
          && Files.readString(markerOf(m), StandardCharsets.US_ASCII).strip().equals(m.sha256());
    } catch (IOException e) {
      return false;
    }
  }

  /** A file with the right size but not yet verified, e.g. copied by hand into its folder. */
  public boolean needsVerification(ModelInfo m) {
    Path file = pathOf(m);
    try {
      return !isInstalled(m) && Files.isRegularFile(file) && Files.size(file) == m.sizeBytes();
    } catch (IOException e) {
      return false;
    }
  }

  /** Hashes a file found in place and marks it verified; a wrong file is left untouched. */
  public void verify(ModelInfo m, Progress progress) throws IOException {
    String hash = sha256(pathOf(m), progress);
    if (!hash.equals(m.sha256())) {
      throw new ModelException(
          "El archivo de " + m.name() + " no coincide con su huella SHA-256. Descárgalo de nuevo.");
    }
    writeMarker(m);
  }

  /** Bytes of an interrupted download, 0 when there is none. */
  public long partialBytes(ModelInfo m) {
    try {
      Path part = partOf(m);
      return Files.isRegularFile(part) ? Files.size(part) : 0;
    } catch (IOException e) {
      return 0;
    }
  }

  /**
   * Downloads, verifies and installs a model, resuming a previous partial download.
   *
   * @param stop polled between blocks; when true the download pauses and keeps its partial file
   */
  public Outcome download(ModelInfo m, Progress progress, BooleanSupplier stop) throws IOException {
    Files.createDirectories(folderOf(m));
    Path part = partOf(m);
    long have = partialBytes(m);
    if (have > m.sizeBytes()) {
      Files.delete(part);
      have = 0;
    }
    MessageDigest digest = newDigest();
    if (have > 0) {
      hashInto(part, digest, (d, t) -> {}); // resume: the hash covers the whole file
    }
    if (have < m.sizeBytes()) {
      dev.voxnote.model.DiskSpace.require(
          folderOf(m), m.sizeBytes() - have, "descargar " + m.name());
      Downloader.Response r = downloader.open(m.url(), have);
      boolean append;
      if (r.status() == 206 && have > 0) {
        append = true;
      } else if (r.status() == 200) {
        append = false; // the server ignored the range: start over
        have = 0;
        digest.reset();
      } else {
        r.body().close();
        throw new ModelException(
            "No se pudo descargar " + m.name() + " (el servidor respondió " + r.status() + ").");
      }
      try (InputStream in = r.body();
          OutputStream out =
              Files.newOutputStream(
                  part,
                  StandardOpenOption.CREATE,
                  StandardOpenOption.WRITE,
                  append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING)) {
        byte[] buffer = new byte[BUFFER];
        progress.update(have, m.sizeBytes());
        int n;
        while ((n = in.read(buffer)) != -1) {
          if (have + n > m.sizeBytes()) {
            throw new ModelException(
                "La descarga de " + m.name() + " es más grande de lo esperado.");
          }
          out.write(buffer, 0, n);
          digest.update(buffer, 0, n);
          have += n;
          progress.update(have, m.sizeBytes());
          if (stop.getAsBoolean()) {
            return Outcome.PAUSED;
          }
        }
      } catch (ModelException e) {
        Files.deleteIfExists(part);
        throw e;
      } catch (IOException e) {
        // The partial file stays: the next try resumes from it.
        throw new ModelException(
            "Se cortó la descarga de " + m.name() + ". Revisa tu conexión y reanúdala.", e);
      }
      if (have < m.sizeBytes()) {
        throw new ModelException(
            "La descarga de " + m.name() + " quedó incompleta. Revisa tu conexión y reanúdala.");
      }
    }
    String hash = HexFormat.of().formatHex(digest.digest());
    if (!hash.equals(m.sha256())) {
      Files.deleteIfExists(part);
      throw new ModelException(
          "El archivo descargado de "
              + m.name()
              + " no coincide con su huella SHA-256 y se borró. Intenta de nuevo.");
    }
    move(part, pathOf(m));
    writeMarker(m);
    return Outcome.INSTALLED;
  }

  /** Deletes an interrupted download. */
  public void discardPartial(ModelInfo m) throws IOException {
    Files.deleteIfExists(partOf(m));
  }

  /**
   * Installs a model file the user already has (no internet). The catalog entry is found by the
   * file's SHA-256, so any file name works.
   */
  public ModelInfo installFromFile(Path source, Progress progress) throws IOException {
    if (!Files.isRegularFile(source)) {
      throw new ModelException("No se encontró el archivo " + source.getFileName() + ".");
    }
    long size = Files.size(source);
    Optional<ModelInfo> bySize =
        catalog.all().stream().filter(m -> m.sizeBytes() == size).findAny();
    if (bySize.isEmpty()) {
      throw notInCatalog();
    }
    String hash = sha256(source, progress);
    ModelInfo m =
        catalog.all().stream()
            .filter(c -> c.sha256().equals(hash) && c.sizeBytes() == size)
            .findFirst()
            .orElseThrow(ModelManager::notInCatalog);
    Files.createDirectories(folderOf(m));
    Path tmp = folderOf(m).resolve(m.file() + ".copy");
    Files.copy(source, tmp, StandardCopyOption.REPLACE_EXISTING);
    move(tmp, pathOf(m));
    writeMarker(m);
    return m;
  }

  /** Removes an installed model and any partial download. */
  public void remove(ModelInfo m) throws IOException {
    Files.deleteIfExists(markerOf(m));
    Files.deleteIfExists(pathOf(m));
    Files.deleteIfExists(partOf(m));
  }

  private static ModelException notInCatalog() {
    return new ModelException(
        "Ese archivo no es un modelo del catálogo de VoxNote (su huella SHA-256 no coincide con"
            + " ninguno).");
  }

  private void writeMarker(ModelInfo m) throws IOException {
    Files.writeString(markerOf(m), m.sha256() + "\n", StandardCharsets.US_ASCII);
  }

  private static void move(Path from, Path to) throws IOException {
    try {
      Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (AtomicMoveNotSupportedException e) {
      Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
    }
  }

  static String sha256(Path file, Progress progress) throws IOException {
    MessageDigest digest = newDigest();
    hashInto(file, digest, progress);
    return HexFormat.of().formatHex(digest.digest());
  }

  private static void hashInto(Path file, MessageDigest digest, Progress progress)
      throws IOException {
    long total = Files.size(file);
    long done = 0;
    byte[] buffer = new byte[BUFFER];
    try (InputStream in = Files.newInputStream(file)) {
      int n;
      while ((n = in.read(buffer)) != -1) {
        digest.update(buffer, 0, n);
        done += n;
        progress.update(done, total);
      }
    }
  }

  private static MessageDigest newDigest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
