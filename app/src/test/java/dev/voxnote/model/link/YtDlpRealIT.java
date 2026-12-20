package dev.voxnote.model.link;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * Downloads a real link with the real yt-dlp (uses the network). Opt-in: {@code
 * -Dvoxnote.it.link=<url>} and, if yt-dlp is not on the PATH, {@code -Dvoxnote.ytdlp=<bin>}.
 */
@EnabledIfSystemProperty(named = "voxnote.it.link", matches = ".+")
class YtDlpRealIT {

  @TempDir Path dir;

  @Test
  void downloadsTheAudioOfARealLink() throws Exception {
    YtDlpDownloader downloader = new YtDlpDownloader(null, () -> dir.resolve("tools"), () -> null);
    assertThat(downloader.version()).as("yt-dlp is installed").isPresent();
    List<Double> progress = new CopyOnWriteArrayList<>();
    List<LinkDownloader.Info> infos = new CopyOnWriteArrayList<>();
    LinkDownloader.Download d =
        downloader.download(
            System.getProperty("voxnote.it.link"),
            dir.resolve("media/1"),
            infos::add,
            progress::add,
            () -> false);
    assertThat(Files.size(d.file())).isPositive();
    assertThat(d.file().getFileName().toString()).startsWith("download.");
    assertThat(d.title()).isNotBlank();
    assertThat(infos).hasSize(1);
    assertThat(progress).isNotEmpty();
    System.out.printf(
        "yt-dlp %s: \"%s\", %d ms, %d bytes, %s%n",
        downloader.version().orElse("?"),
        d.title(),
        d.durationMs(),
        Files.size(d.file()),
        d.file().getFileName());
  }
}
