package dev.voxnote.model.link;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link LinkDownloader} with yt-dlp (Unlicense), shipped next to the app (ADR-020). Only the audio
 * is downloaded: {@code -f bestaudio/best}, one item even for a playlist link.
 *
 * <p>yt-dlp is looked for in this order: {@code -Dvoxnote.ytdlp}; the updated copy in {@code
 * <data>/tools/}; the install folder; the PATH. "Actualizar" copies the shipped binary to {@code
 * <data>/tools/} (the install folder may be read-only) and runs {@code yt-dlp -U} there.
 */
public final class YtDlpDownloader implements LinkDownloader {

  private static final Logger LOG = LoggerFactory.getLogger(YtDlpDownloader.class);
  private static final String TAG_TITLE = "VXTITLE ";
  private static final String TAG_DURATION = "VXDUR ";
  private static final String TAG_SIZE = "VXSIZE ";
  private static final String TAG_FILE = "VXFILE ";
  private static final String TAG_PROGRESS = "VXPROG ";

  private final Path appDir;
  private final Supplier<Path> toolsDir;
  private final Supplier<Path> ffmpeg;
  private final Supplier<Optional<JsRuntime>> runtime;

  /**
   * @param appDir the install folder (may be null)
   * @param toolsDir where the updated copy lives, inside the data folder
   * @param ffmpeg the ffmpeg binary, for sites that need joining or converting
   */
  public YtDlpDownloader(Path appDir, Supplier<Path> toolsDir, Supplier<Path> ffmpeg) {
    this(appDir, toolsDir, ffmpeg, () -> JsRuntime.find(appDir));
  }

  /** With a given JavaScript runtime lookup (tests). */
  YtDlpDownloader(
      Path appDir,
      Supplier<Path> toolsDir,
      Supplier<Path> ffmpeg,
      Supplier<Optional<JsRuntime>> runtime) {
    this.appDir = appDir;
    this.toolsDir = toolsDir;
    this.ffmpeg = ffmpeg;
    this.runtime = runtime;
  }

  @Override
  public Optional<String> runtime() {
    return runtime.get().map(JsRuntime::label);
  }

  static String exeName() {
    return isWindows() ? "yt-dlp.exe" : "yt-dlp";
  }

  /** The yt-dlp to run, if any. */
  public Optional<Path> locate() {
    String prop = System.getProperty("voxnote.ytdlp");
    if (prop != null && !prop.isBlank()) {
      return Optional.of(Path.of(prop)).filter(Files::isExecutable);
    }
    Path updated = toolsDir.get().resolve(exeName());
    if (Files.isExecutable(updated)) {
      return Optional.of(updated);
    }
    return shipped().or(YtDlpDownloader::onPath);
  }

  /** The binary that came with the app. */
  private Optional<Path> shipped() {
    if (appDir == null) {
      return Optional.empty();
    }
    for (Path p : List.of(appDir.resolve("yt-dlp").resolve(exeName()), appDir.resolve(exeName()))) {
      if (Files.isExecutable(p)) {
        return Optional.of(p);
      }
    }
    return Optional.empty();
  }

  private static Optional<Path> onPath() {
    String path = System.getenv("PATH");
    if (path == null) {
      return Optional.empty();
    }
    for (String dir : path.split(java.io.File.pathSeparator)) {
      if (!dir.isBlank() && Files.isExecutable(Path.of(dir).resolve(exeName()))) {
        return Optional.of(Path.of(dir).resolve(exeName()));
      }
    }
    return Optional.empty();
  }

  /** The command line for a download; package-private for tests. */
  List<String> command(Path binary, String url, Path dir) {
    List<String> cmd = new ArrayList<>();
    cmd.add(binary.toString());
    cmd.addAll(
        List.of(
            "--ignore-config",
            "--no-playlist",
            "--playlist-items",
            "1",
            "--no-simulate",
            "--newline",
            "--progress",
            "--no-mtime",
            "--no-part",
            "--restrict-filenames",
            // Voice needs no surround: a 6-channel track triples the download for nothing. Unknown
            // channel counts still pass, and any audio is better than failing.
            "-f",
            "bestaudio[audio_channels<=?2]/bestaudio/best",
            "--print",
            "before_dl:" + TAG_TITLE + "%(title)s",
            "--print",
            "before_dl:" + TAG_DURATION + "%(duration)s",
            "--print",
            "before_dl:" + TAG_SIZE + "%(filesize,filesize_approx)s",
            "--print",
            "after_move:" + TAG_FILE + "%(filepath)s",
            "--progress-template",
            "download:"
                + TAG_PROGRESS
                + "%(progress.downloaded_bytes)s %(progress.total_bytes)s"
                + " %(progress.total_bytes_estimate)s",
            "-o",
            dir.resolve("download.%(ext)s").toString()));
    Path ff = ffmpeg.get();
    if (ff != null && ff.isAbsolute() && Files.isExecutable(ff)) {
      cmd.add("--ffmpeg-location");
      cmd.add(ff.toString());
    }
    // YouTube's challenges need a JavaScript runtime; yt-dlp only looks for Deno on the PATH by
    // itself, so the one found is named explicitly (and the defaults dropped).
    runtime
        .get()
        .ifPresent(rt -> {
          cmd.add("--no-js-runtimes");
          cmd.add("--js-runtimes");
          cmd.add(rt.argument());
        });
    cmd.add("--");
    cmd.add(url);
    return cmd;
  }

  @Override
  public Download download(
      String url,
      Path dir,
      Consumer<Info> onInfo,
      DoubleConsumer progress,
      BooleanSupplier cancelled)
      throws LinkException {
    Path binary =
        locate()
            .orElseThrow(() ->
                new LinkException(
                    "No se encontró el descargador de enlaces (yt-dlp). Vuelve a instalar VoxNote."));
    try {
      Files.createDirectories(dir);
    } catch (IOException e) {
      throw new LinkException("No se pudo crear la carpeta de la clase", e);
    }
    Process process;
    try {
      ProcessBuilder pb = new ProcessBuilder(command(binary, url, dir));
      pb.environment().put("PYTHONIOENCODING", "utf-8");
      process = pb.start();
    } catch (IOException e) {
      throw new LinkException("No se pudo ejecutar el descargador de enlaces (" + binary + ")", e);
    }
    Output out = new Output(onInfo, progress);
    StringBuilder errors = new StringBuilder();
    Thread stdout = Thread.ofVirtual().start(() -> readLines(process.getInputStream(), out::line));
    Thread stderr =
        Thread.ofVirtual()
            .start(() ->
                readLines(
                    process.getErrorStream(),
                    line -> {
                      synchronized (errors) {
                        if (errors.length() < 32_000) {
                          errors.append(line).append('\n');
                        }
                      }
                    }));
    try {
      while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
        if (cancelled.getAsBoolean()) {
          stop(process);
          cleanUp(dir);
          throw new CancellationException("Descarga cancelada");
        }
      }
      stdout.join();
      stderr.join();
    } catch (InterruptedException e) {
      stop(process);
      cleanUp(dir);
      Thread.currentThread().interrupt();
      throw new CancellationException("Descarga interrumpida");
    }
    String log;
    synchronized (errors) {
      log = errors.toString();
    }
    if (process.exitValue() != 0 || out.file == null || !Files.isRegularFile(out.file)) {
      LOG.info("yt-dlp failed ({}): {}", process.exitValue(), log.strip());
      cleanUp(dir);
      throw new LinkException(explain(log));
    }
    progress.accept(1);
    return new Download(out.file, out.title, out.durationMs);
  }

  /** Parses yt-dlp's tagged lines. */
  static final class Output {
    private final Consumer<Info> onInfo;
    private final DoubleConsumer progress;
    String title = "";
    long durationMs;
    Path file;
    private boolean infoSent;

    Output(Consumer<Info> onInfo, DoubleConsumer progress) {
      this.onInfo = onInfo;
      this.progress = progress;
    }

    void line(String line) {
      if (line.startsWith(TAG_TITLE)) {
        title = line.substring(TAG_TITLE.length()).strip();
      } else if (line.startsWith(TAG_DURATION)) {
        durationMs = Math.round(number(line.substring(TAG_DURATION.length())) * 1000);
      } else if (line.startsWith(TAG_SIZE)) {
        long bytes = (long) number(line.substring(TAG_SIZE.length()));
        if (!infoSent) {
          infoSent = true;
          onInfo.accept(new Info(title, durationMs, bytes));
        }
      } else if (line.startsWith(TAG_FILE)) {
        file = Path.of(line.substring(TAG_FILE.length()).strip());
      } else if (line.startsWith(TAG_PROGRESS)) {
        String[] p = line.substring(TAG_PROGRESS.length()).strip().split("\\s+");
        double done = p.length > 0 ? number(p[0]) : 0;
        double total = p.length > 1 ? number(p[1]) : 0;
        if (total <= 0 && p.length > 2) {
          total = number(p[2]);
        }
        if (total > 0) {
          progress.accept(Math.max(0, Math.min(1, done / total)));
        }
      }
    }

    /** yt-dlp prints "NA" for unknown values. */
    private static double number(String text) {
      try {
        return Double.parseDouble(text.strip());
      } catch (NumberFormatException e) {
        return 0;
      }
    }
  }

  /** A message for the user from yt-dlp's errors. Package-private for tests. */
  static String explain(String log) {
    String error =
        log.lines()
            .filter(l -> l.startsWith("ERROR:"))
            .reduce((a, b) -> b)
            .orElse(log.strip().lines().reduce((a, b) -> b).orElse(""));
    String lower = error.toLowerCase(Locale.ROOT);
    if (log.toLowerCase(Locale.ROOT).contains("no supported javascript runtime")
        && !lower.contains("unsupported url")) {
      return "YouTube pide un componente (Deno) que VoxNote no encontró. Vuelve a instalar"
          + " VoxNote, o instala Deno o Node 22 o más nuevo, y vuelve a intentarlo.";
    }
    if (lower.contains("unsupported url")) {
      return "Ese enlace no es de un sitio compatible ni lleva directo a un audio o video.";
    }
    if (lower.contains("private video")
        || lower.contains("sign in")
        || lower.contains("login")
        || lower.contains("members-only")
        || lower.contains("members only")) {
      return "El video es privado o pide iniciar sesión, y VoxNote no puede bajarlo.";
    }
    if (lower.contains("country") || lower.contains("geo")) {
      return "El video no está disponible en tu país.";
    }
    if (lower.contains("getaddrinfo")
        || lower.contains("name or service not known")
        || lower.contains("temporary failure in name resolution")
        || lower.contains("network is unreachable")
        || lower.contains("timed out")
        || lower.contains("connection refused")) {
      return "No hay conexión a internet o el sitio no responde. Revisa tu conexión y vuelve a"
          + " intentarlo.";
    }
    if (lower.contains("http error 403") || lower.contains("http error 429")) {
      return "El sitio rechazó la descarga. Actualiza el descargador en Configuración y vuelve a"
          + " intentarlo.";
    }
    if (lower.contains("video unavailable")
        || lower.contains("http error 404")
        || lower.contains("has been removed")) {
      return "El video no existe o ya no está disponible.";
    }
    if (lower.contains("no space left")) {
      return "No hay espacio suficiente en el disco para descargar el enlace.";
    }
    String detail =
        error.replaceFirst("^ERROR:\\s*", "").replaceFirst("^\\[[^]]+]\\s*[^:]*:\\s*", "");
    return detail.isBlank()
        ? "No se pudo descargar el enlace."
        : "No se pudo descargar el enlace: " + detail;
  }

  @Override
  public Optional<String> version() {
    return locate().flatMap(YtDlpDownloader::versionOf);
  }

  private static Optional<String> versionOf(Path binary) {
    try {
      Process p =
          new ProcessBuilder(binary.toString(), "--version").redirectErrorStream(true).start();
      String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
      if (!p.waitFor(30, TimeUnit.SECONDS)) {
        p.destroyForcibly();
        return Optional.empty();
      }
      return p.exitValue() == 0 && !text.isEmpty()
          ? Optional.of(text.lines().reduce((a, b) -> b).orElse(text))
          : Optional.empty();
    } catch (IOException e) {
      return Optional.empty();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
  }

  @Override
  public String update() throws LinkException {
    Path target = toolsDir.get().resolve(exeName());
    if (!Files.isExecutable(target)) {
      Path source =
          shipped()
              .orElseThrow(() ->
                  new LinkException(
                      "Este yt-dlp no vino con VoxNote: actualízalo con el administrador de"
                          + " paquetes de tu sistema."));
      try {
        Files.createDirectories(target.getParent());
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        target.toFile().setExecutable(true, true);
      } catch (IOException e) {
        throw new LinkException("No se pudo preparar la copia del descargador", e);
      }
    }
    try {
      Process p = new ProcessBuilder(target.toString(), "-U").redirectErrorStream(true).start();
      String text = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      if (!p.waitFor(5, TimeUnit.MINUTES)) {
        p.destroyForcibly();
        throw new LinkException("La actualización tardó demasiado. Vuelve a intentarlo.");
      }
      LOG.info("yt-dlp -U: {}", text.strip());
      if (p.exitValue() != 0) {
        throw new LinkException(
            "No se pudo actualizar el descargador. Revisa tu conexión a internet.");
      }
    } catch (IOException e) {
      throw new LinkException("No se pudo ejecutar el descargador", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new LinkException("Se interrumpió la actualización", e);
    }
    return versionOf(target).orElse("?");
  }

  private static void readLines(java.io.InputStream in, Consumer<String> sink) {
    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      for (String line = r.readLine(); line != null; line = r.readLine()) {
        sink.accept(line);
      }
    } catch (IOException ignored) {
      // process ended
    }
  }

  /** Stops yt-dlp and whatever it started (ffmpeg). */
  private static void stop(Process process) {
    process.descendants().forEach(ProcessHandle::destroyForcibly);
    process.destroyForcibly();
    try {
      process.waitFor(5, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** Deletes the partial download files of a failed or cancelled run. */
  private static void cleanUp(Path dir) {
    try (var files = Files.list(dir)) {
      for (Path f : files.toList()) {
        if (f.getFileName().toString().startsWith("download.")) {
          Files.deleteIfExists(f);
        }
      }
    } catch (IOException ignored) {
      // best effort
    }
  }

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }
}
