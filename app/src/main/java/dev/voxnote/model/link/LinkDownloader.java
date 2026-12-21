package dev.voxnote.model.link;

import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Downloads the audio of a link (YouTube, Vimeo, a direct file…) into a folder (ADR-020). The only
 * network use besides the model manager, and only when the user pastes a link.
 */
public interface LinkDownloader {

  /** What was downloaded. {@code durationMs} is 0 when the site did not say. */
  record Download(Path file, String title, long durationMs) {}

  /** Facts known before the download starts. {@code bytes} is 0 when unknown. */
  record Info(String title, long durationMs, long bytes) {}

  /**
   * Downloads the best audio of {@code url} as {@code dir/download.<ext>}.
   *
   * @param onInfo called once with the title and size before the bytes arrive
   * @param progress receives 0..1 while downloading
   * @param cancelled polled; when true the download stops, its files are deleted and a {@link
   *     java.util.concurrent.CancellationException} thrown
   * @throws LinkException with a message for the user
   */
  Download download(
      String url,
      Path dir,
      Consumer<Info> onInfo,
      DoubleConsumer progress,
      BooleanSupplier cancelled)
      throws LinkException;

  /** The downloader's version, or empty when it is not installed. */
  java.util.Optional<String> version();

  /**
   * The JavaScript runtime the downloader uses for YouTube ("Deno 2.9.9"), or empty when there is
   * none (ADR-020).
   */
  default java.util.Optional<String> runtime() {
    return java.util.Optional.empty();
  }

  /**
   * Updates the downloader (sites change often). Returns the new version.
   *
   * @throws LinkException when it cannot be updated, with the reason
   */
  String update() throws LinkException;
}
