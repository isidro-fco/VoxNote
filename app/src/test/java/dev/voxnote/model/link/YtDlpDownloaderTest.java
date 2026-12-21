package dev.voxnote.model.link;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** yt-dlp's command line, its output and its errors, with a script standing in for it. */
class YtDlpDownloaderTest {

  @TempDir Path dir;

  @AfterEach
  void clear() {
    System.clearProperty("voxnote.ytdlp");
  }

  private YtDlpDownloader downloader() {
    return new YtDlpDownloader(
        null, () -> dir.resolve("tools"), () -> null, java.util.Optional::empty);
  }

  @Test
  void theJavaScriptRuntimeIsNamedForYouTube() {
    JsRuntime deno = new JsRuntime("deno", Path.of("/opt/voxnote/lib/yt-dlp/deno"), "2.9.9");
    YtDlpDownloader d =
        new YtDlpDownloader(
            null, () -> dir.resolve("tools"), () -> null, () -> java.util.Optional.of(deno));
    List<String> cmd = d.command(Path.of("yt-dlp"), "https://youtu.be/abc", dir.resolve("m"));
    int at = cmd.indexOf("--js-runtimes");
    assertThat(cmd.get(at - 1)).isEqualTo("--no-js-runtimes");
    assertThat(cmd.get(at + 1)).isEqualTo("deno:/opt/voxnote/lib/yt-dlp/deno");
    assertThat(at).isLessThan(cmd.indexOf("--"));
    assertThat(d.runtime()).contains("Deno 2.9.9");
    assertThat(downloader().command(Path.of("yt-dlp"), "https://youtu.be/abc", dir))
        .doesNotContain("--js-runtimes");
  }

  @Test
  void theLinkGoesAfterTheEndOfOptions() {
    List<String> cmd =
        downloader().command(Path.of("yt-dlp"), "https://youtu.be/abc", dir.resolve("media/1"));
    assertThat(cmd.subList(cmd.size() - 2, cmd.size()))
        .containsExactly("--", "https://youtu.be/abc");
    assertThat(cmd)
        .contains(
            "--ignore-config", "--no-playlist", "bestaudio[audio_channels<=?2]/bestaudio/best");
  }

  @Test
  void explainsTheCommonFailuresInSpanish() {
    assertThat(YtDlpDownloader.explain("ERROR: Unsupported URL: https://example.org"))
        .startsWith("Ese enlace no es de un sitio compatible");
    assertThat(YtDlpDownloader.explain("ERROR: [youtube] abc: Private video. Sign in"))
        .contains("privado");
    assertThat(
            YtDlpDownloader.explain(
                "ERROR: [youtube] abc: Unable to download webpage: <urlopen error [Errno -3]"
                    + " Temporary failure in name resolution>"))
        .startsWith("No hay conexión a internet");
    assertThat(YtDlpDownloader.explain("ERROR: unable to download video data: HTTP Error 403"))
        .contains("Actualiza el descargador");
    // What a user without Deno saw (real log of v1.2.0).
    assertThat(
            YtDlpDownloader.explain(
                "WARNING: [youtube] No supported JavaScript runtime could be found. Only deno is"
                    + " enabled by default\nERROR: unable to download video data: HTTP Error 403:"
                    + " Forbidden"))
        .startsWith("YouTube pide un componente (Deno)");
    assertThat(YtDlpDownloader.explain("ERROR: [youtube] abc: Video unavailable"))
        .contains("no existe");
    assertThat(YtDlpDownloader.explain("ERROR: [generic] x: something odd happened"))
        .isEqualTo("No se pudo descargar el enlace: something odd happened");
  }

  @Test
  void readsTitleSizeProgressAndFile() {
    List<Double> progress = new CopyOnWriteArrayList<>();
    AtomicReference<LinkDownloader.Info> info = new AtomicReference<>();
    YtDlpDownloader.Output out = new YtDlpDownloader.Output(info::set, progress::add);
    out.line("VXTITLE Me at the zoo");
    out.line("VXDUR 19");
    out.line("VXSIZE NA");
    out.line("VXPROG 1024 NA 4096");
    out.line("VXPROG 4096 4096 NA");
    out.line("VXFILE /data/media/1/download.webm");
    assertThat(info.get()).isEqualTo(new LinkDownloader.Info("Me at the zoo", 19_000, 0));
    assertThat(progress).containsExactly(0.25, 1.0);
    assertThat(out.file).isEqualTo(Path.of("/data/media/1/download.webm"));
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void downloadsWithTheRealProcessAndCleansUpOnFailure() throws Exception {
    Path script = dir.resolve("fake-yt-dlp");
    Files.writeString(
        script,
        """
        #!/bin/sh
        # Fake yt-dlp: the output folder comes after -o, the link is the last argument.
        out=""; prev=""; for a in "$@"; do [ "$prev" = "-o" ] && out="$a"; prev="$a"; url="$a"; done
        case "$url" in
          *fail*) echo "ERROR: [generic] fail: Video unavailable" >&2; exit 1 ;;
          *slow*) sleep 30 ;;
        esac
        file=$(echo "$out" | sed 's/%(ext)s/m4a/')
        echo "VXTITLE Clase de prueba"
        echo "VXDUR 61.5"
        echo "VXSIZE 2000"
        echo "VXPROG 1000 2000 NA"
        printf 'audio' > "$file"
        echo "VXPROG 2000 2000 NA"
        echo "VXFILE $file"
        """);
    script.toFile().setExecutable(true);
    System.setProperty("voxnote.ytdlp", script.toString());
    Path media = dir.resolve("media/1");

    List<Double> progress = new CopyOnWriteArrayList<>();
    LinkDownloader.Download d =
        downloader().download("https://example.org/ok", media, i -> {}, progress::add, () -> false);
    assertThat(d.title()).isEqualTo("Clase de prueba");
    assertThat(d.durationMs()).isEqualTo(61_500);
    assertThat(Files.readString(d.file())).isEqualTo("audio");
    assertThat(progress).contains(0.5, 1.0);

    Files.writeString(media.resolve("download.part"), "x");
    assertThatThrownBy(() ->
            downloader().download("https://example.org/fail", media, i -> {}, r -> {}, () -> false))
        .isInstanceOf(LinkException.class)
        .hasMessage("El video no existe o ya no está disponible.");
    try (var files = Files.list(media)) {
      assertThat(files.toList()).as("partial files are deleted").isEmpty();
    }

    long start = System.nanoTime();
    assertThatThrownBy(() ->
            downloader().download("https://example.org/slow", media, i -> {}, r -> {}, () -> true))
        .isInstanceOf(CancellationException.class);
    assertThat(System.nanoTime() - start).isLessThan(10_000_000_000L);
  }

  @Test
  void saysWhenItIsNotInstalled() {
    System.setProperty("voxnote.ytdlp", dir.resolve("missing").toString());
    assertThat(downloader().version()).isEmpty();
    assertThatThrownBy(() ->
            downloader().download("https://example.org/a", dir, i -> {}, r -> {}, () -> false))
        .isInstanceOf(LinkException.class)
        .hasMessageContaining("yt-dlp");
  }
}
