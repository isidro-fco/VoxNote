package dev.voxnote.model.service;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Device;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Finds the installed speech model until the model manager arrives (Phase 3): the first ggml {@code
 * .bin} under {@code models/asr/}, and a Silero VAD model if there is one.
 */
public final class AsrModelFinder {

  private AsrModelFinder() {}

  /** Settings for the installed model, or a message that tells the user what to install. */
  public static AsrSettings find(AppPaths paths) {
    Path dir = paths.asrModels();
    List<Path> bins = list(dir);
    Optional<Path> vad = bins.stream().filter(AsrModelFinder::isVad).findFirst();
    Path model =
        bins.stream()
            .filter(p -> !isVad(p))
            .findFirst()
            .orElseThrow(() ->
                new IllegalStateException(
                    "No hay un modelo de transcripción instalado. Copia un modelo ggml de"
                        + " whisper.cpp (por ejemplo ggml-base-q5_1.bin) en "
                        + dir));
    String id =
        model.getParent().equals(dir) ? stem(model) : model.getParent().getFileName().toString();
    int threads = Math.clamp(Runtime.getRuntime().availableProcessors(), 1, 6);
    return new AsrSettings(id, model, List.of(Device.CPU), threads, vad.orElse(null), 5);
  }

  private static boolean isVad(Path p) {
    String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
    return name.contains("silero") || name.contains("vad");
  }

  private static String stem(Path p) {
    String n = p.getFileName().toString();
    return n.endsWith(".bin") ? n.substring(0, n.length() - 4) : n;
  }

  private static List<Path> list(Path dir) {
    if (!Files.isDirectory(dir)) {
      return List.of();
    }
    try (Stream<Path> files = Files.walk(dir, 3)) {
      return files
          .filter(Files::isRegularFile)
          .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bin"))
          .sorted(Comparator.comparing(Path::toString))
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
