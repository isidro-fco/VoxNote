package dev.voxnote.model.media;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Converts any audio or video file with the external {@code ffmpeg} binary (ADR-007): a 16 kHz mono
 * WAV for the engines and an AAC 64 kbps mono {@code .m4a} for playback.
 */
public final class FfmpegService {

  /** File extensions accepted by the importer (ROADMAP §2.1). */
  public static final List<String> SUPPORTED_EXTENSIONS =
      List.of(
          "mp3", "wav", "m4a", "aac", "flac", "ogg", "opus", "mp4", "mkv", "mov", "webm", "avi");

  private static final Pattern DURATION =
      Pattern.compile("Duration: (\\d+):(\\d{2}):(\\d{2})\\.(\\d+)");
  private static final Pattern INPUT_FORMAT =
      Pattern.compile("Input #0, ([^,]+(?:,[^,]+)*?), from");
  private static final int WAV_HEADER = 44;
  private static final int WAV_BYTES_PER_MS = 32; // 16 kHz × 16 bit × mono

  /** Result of {@link #prepare}. */
  public record Prepared(Path wav, Path playback, long durationMs) {}

  private final Path ffmpeg;

  public FfmpegService(Path ffmpeg) {
    this.ffmpeg = ffmpeg;
  }

  public Path binary() {
    return ffmpeg;
  }

  /**
   * Finds ffmpeg: the {@code voxnote.ffmpeg} system property, then {@code ffmpeg/} next to the app,
   * then the PATH.
   */
  public static Optional<Path> locate(Path appDir) {
    String exe = isWindows() ? "ffmpeg.exe" : "ffmpeg";
    String prop = System.getProperty("voxnote.ffmpeg");
    if (prop != null && Files.isExecutable(Path.of(prop))) {
      return Optional.of(Path.of(prop));
    }
    if (appDir != null) {
      for (Path candidate : List.of(appDir.resolve("ffmpeg").resolve(exe), appDir.resolve(exe))) {
        if (Files.isExecutable(candidate)) {
          return Optional.of(candidate);
        }
      }
    }
    String path = System.getenv("PATH");
    if (path != null) {
      for (String dir : path.split(java.io.File.pathSeparator)) {
        if (dir.isBlank()) {
          continue;
        }
        Path candidate = Path.of(dir).resolve(exe);
        if (Files.isExecutable(candidate)) {
          return Optional.of(candidate);
        }
      }
    }
    return Optional.empty();
  }

  public static boolean isSupported(Path file) {
    String name = file.getFileName().toString();
    int dot = name.lastIndexOf('.');
    return dot > 0
        && SUPPORTED_EXTENSIONS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
  }

  /**
   * Writes {@code wav} and {@code playback} from {@code source} in one ffmpeg run.
   *
   * @param progress receives 0..1 while converting
   * @param cancelled polled while converting; when true, ffmpeg is stopped, the outputs deleted and
   *     a {@link CancellationException} thrown
   */
  public Prepared prepare(
      Path source, Path wav, Path playback, DoubleConsumer progress, BooleanSupplier cancelled)
      throws MediaException {
    if (!Files.isRegularFile(source)) {
      throw new MediaException("No se encontró el archivo " + source.getFileName());
    }
    try {
      Files.createDirectories(wav.toAbsolutePath().getParent());
      Files.createDirectories(playback.toAbsolutePath().getParent());
    } catch (IOException e) {
      throw new MediaException("No se pudo crear la carpeta de trabajo", e);
    }
    List<String> cmd =
        List.of(
            ffmpeg.toString(),
            "-hide_banner",
            "-nostdin",
            "-y",
            "-i",
            source.toString(),
            "-map",
            "0:a:0",
            "-vn",
            "-ac",
            "1",
            "-ar",
            "16000",
            "-c:a",
            "pcm_s16le",
            "-f",
            "wav",
            wav.toString(),
            "-map",
            "0:a:0",
            "-vn",
            "-ac",
            "1",
            "-c:a",
            "aac",
            "-b:a",
            "64k",
            "-movflags",
            "+faststart",
            playback.toString(),
            "-progress",
            "pipe:1",
            "-nostats");
    Process process;
    try {
      process = new ProcessBuilder(cmd).start();
    } catch (IOException e) {
      throw new MediaException("No se pudo ejecutar FFmpeg (" + ffmpeg + ")", e);
    }
    StringBuilder log = new StringBuilder();
    long[] totalUs = {0};
    Thread stderr =
        Thread.ofVirtual()
            .start(() -> {
              try (BufferedReader r = reader(process.getErrorStream())) {
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                  synchronized (log) {
                    if (log.length() < 64_000) {
                      log.append(line).append('\n');
                    }
                  }
                  Matcher m = DURATION.matcher(line);
                  if (m.find() && totalUs[0] == 0) {
                    totalUs[0] = parseDurationUs(m);
                  }
                }
              } catch (IOException ignored) {
                // process ended
              }
            });
    Thread stdout =
        Thread.ofVirtual()
            .start(() -> {
              try (BufferedReader r = reader(process.getInputStream())) {
                for (String line = r.readLine(); line != null; line = r.readLine()) {
                  if (line.startsWith("out_time_us=") && totalUs[0] > 0) {
                    try {
                      long us = Long.parseLong(line.substring("out_time_us=".length()).trim());
                      progress.accept(Math.max(0, Math.min(1, (double) us / totalUs[0])));
                    } catch (NumberFormatException ignored) {
                      // "N/A" at the start
                    }
                  }
                }
              } catch (IOException ignored) {
                // process ended
              }
            });
    try {
      while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
        if (cancelled.getAsBoolean()) {
          process.destroyForcibly().waitFor();
          deleteQuietly(wav, playback);
          throw new CancellationException("Conversión cancelada");
        }
      }
      stderr.join();
      stdout.join();
    } catch (InterruptedException e) {
      process.destroyForcibly();
      deleteQuietly(wav, playback);
      Thread.currentThread().interrupt();
      throw new CancellationException("Conversión interrumpida");
    }
    if (process.exitValue() != 0) {
      deleteQuietly(wav, playback);
      throw new MediaException(explain(log.toString(), source));
    }
    long durationMs;
    try {
      durationMs = Math.max(0, (Files.size(wav) - WAV_HEADER) / WAV_BYTES_PER_MS);
    } catch (IOException e) {
      throw new MediaException("FFmpeg no produjo el audio esperado", e);
    }
    progress.accept(1.0);
    return new Prepared(wav, playback, durationMs);
  }

  /** A message for the user from ffmpeg's log, naming the detected format when known. */
  static String explain(String log, Path source) {
    String name = source.getFileName().toString();
    if (log.contains("matches no streams") || log.contains("does not contain any stream")) {
      return "“" + name + "” no tiene pista de audio.";
    }
    if (log.contains("Invalid data found when processing input")) {
      return "“" + name + "” no es un archivo de audio o video válido, o está dañado.";
    }
    Matcher format = INPUT_FORMAT.matcher(log);
    String detected = format.find() ? " (formato detectado: " + format.group(1) + ")" : "";
    String last = log.strip().lines().reduce((a, b) -> b).orElse("");
    return "No se pudo convertir “" + name + "”" + detected + ". " + last;
  }

  static long parseDurationUs(Matcher m) {
    long h = Long.parseLong(m.group(1));
    long min = Long.parseLong(m.group(2));
    long s = Long.parseLong(m.group(3));
    String frac = (m.group(4) + "000000").substring(0, 6);
    return ((h * 60 + min) * 60 + s) * 1_000_000 + Long.parseLong(frac);
  }

  private static BufferedReader reader(java.io.InputStream in) {
    return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
  }

  private static void deleteQuietly(Path... files) {
    for (Path f : files) {
      try {
        Files.deleteIfExists(f);
      } catch (IOException ignored) {
        // best effort
      }
    }
  }

  private static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }
}
