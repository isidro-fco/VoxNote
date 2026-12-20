package dev.voxnote.model.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.ModelKind;
import dev.voxnote.model.domain.PrecisionTier;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Downloads against a local HTTP server that supports Range and can cut a transfer short. */
class ModelManagerTest {

  private static final int SIZE = 300_000;

  @TempDir Path dir;
  private final byte[] payload = new byte[SIZE];
  private HttpServer server;

  /** When > 0, the server stops after sending this many bytes of a response. */
  private final AtomicLong cutAfter = new AtomicLong();

  private final AtomicReference<String> lastRange = new AtomicReference<>();
  private final AtomicInteger requests = new AtomicInteger();
  private volatile boolean ignoreRange;

  @BeforeEach
  void startServer() throws IOException {
    new Random(7).nextBytes(payload);
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/m.bin",
        ex -> {
          requests.incrementAndGet();
          String range = ex.getRequestHeaders().getFirst("Range");
          lastRange.set(range);
          int from = 0;
          if (range != null && !ignoreRange) {
            from = Integer.parseInt(range.replace("bytes=", "").replace("-", ""));
          }
          int length = SIZE - from;
          ex.getResponseHeaders().add("Content-Length", Integer.toString(length));
          ex.sendResponseHeaders(from > 0 ? 206 : 200, length);
          long cut = cutAfter.getAndSet(0);
          try (OutputStream out = ex.getResponseBody()) {
            int limit = cut > 0 ? (int) Math.min(cut, length) : length;
            out.write(payload, from, limit);
            if (limit < length) {
              out.flush();
              ex.close(); // connection dropped mid-transfer
            }
          } catch (IOException ignored) {
            // the client went away
          }
        });
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private ModelInfo model(String sha) {
    URI url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/m.bin");
    return new ModelInfo(
        "whisper-test",
        ModelKind.ASR,
        PrecisionTier.FAST,
        "Whisper prueba",
        "ggml-test.bin",
        url,
        sha,
        SIZE,
        10,
        "MIT",
        URI.create("https://example.org/license"),
        List.of(Device.CPU),
        false);
  }

  private String realSha() throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
  }

  /** Plain HTTP is only allowed against the local test server. */
  private ModelManager manager(ModelInfo m) {
    return new ModelManager(
        new AppPaths(dir), new ModelCatalog(1, List.of(m)), new TestDownloader());
  }

  @Test
  void downloadsVerifiesAndInstalls() throws Exception {
    ModelInfo m = model(realSha());
    ModelManager mm = manager(m);
    AtomicLong last = new AtomicLong();
    assertThat(mm.isInstalled(m)).isFalse();

    assertThat(mm.download(m, (done, total) -> last.set(done), () -> false))
        .isEqualTo(ModelManager.Outcome.INSTALLED);

    assertThat(mm.isInstalled(m)).isTrue();
    assertThat(last.get()).isEqualTo(SIZE);
    assertThat(mm.pathOf(m)).isEqualTo(dir.resolve("models/asr/whisper-test/ggml-test.bin"));
    assertThat(Files.readAllBytes(mm.pathOf(m))).isEqualTo(payload);
    assertThat(mm.partialBytes(m)).isZero();
  }

  @Test
  void resumesACutDownloadWithARangeRequest() throws Exception {
    ModelInfo m = model(realSha());
    ModelManager mm = manager(m);
    cutAfter.set(100_000);

    assertThatThrownBy(() -> mm.download(m, (d, t) -> {}, () -> false))
        .isInstanceOf(ModelException.class)
        .hasMessageContaining("reanúdala");
    long partial = mm.partialBytes(m);
    assertThat(partial).isBetween(1L, (long) SIZE - 1);
    assertThat(mm.isInstalled(m)).isFalse();

    assertThat(mm.download(m, (d, t) -> {}, () -> false)).isEqualTo(ModelManager.Outcome.INSTALLED);
    assertThat(lastRange.get()).isEqualTo("bytes=" + partial + "-");
    assertThat(Files.readAllBytes(mm.pathOf(m))).isEqualTo(payload);
  }

  @Test
  void pauseKeepsThePartialFileAndAServerWithoutRangeStartsOver() throws Exception {
    ModelInfo m = model(realSha());
    ModelManager mm = manager(m);
    AtomicLong seen = new AtomicLong();

    assertThat(mm.download(m, (d, t) -> seen.set(d), () -> seen.get() >= 65_536))
        .isEqualTo(ModelManager.Outcome.PAUSED);
    assertThat(mm.partialBytes(m)).isPositive();

    ignoreRange = true; // answers 200 with the whole file
    assertThat(mm.download(m, (d, t) -> {}, () -> false)).isEqualTo(ModelManager.Outcome.INSTALLED);
    assertThat(Files.readAllBytes(mm.pathOf(m))).isEqualTo(payload);
  }

  @Test
  void aWrongHashDeletesTheDownload() throws Exception {
    ModelInfo m = model("0".repeat(64));
    ModelManager mm = manager(m);

    assertThatThrownBy(() -> mm.download(m, (d, t) -> {}, () -> false))
        .isInstanceOf(ModelException.class)
        .hasMessageContaining("SHA-256");
    assertThat(mm.partialBytes(m)).isZero();
    assertThat(Files.exists(mm.pathOf(m))).isFalse();
  }

  @Test
  void installsFromAFileFoundByItsHash() throws Exception {
    ModelInfo m = model(realSha());
    ModelManager mm = manager(m);
    Path usb = dir.resolve("usb/cualquier-nombre.bin");
    Files.createDirectories(usb.getParent());
    Files.write(usb, payload);

    assertThat(mm.installFromFile(usb, (d, t) -> {})).isEqualTo(m);
    assertThat(mm.isInstalled(m)).isTrue();
    assertThat(Files.exists(usb)).as("the source is copied, not moved").isTrue();
    assertThat(requests.get()).isZero();

    Path other = dir.resolve("usb/otro.bin");
    Files.write(other, new byte[] {1, 2, 3});
    assertThatThrownBy(() -> mm.installFromFile(other, (d, t) -> {}))
        .isInstanceOf(ModelException.class)
        .hasMessageContaining("no es un modelo del catálogo");
  }

  @Test
  void aFileCopiedByHandIsVerifiedOnce() throws Exception {
    ModelInfo m = model(realSha());
    ModelManager mm = manager(m);
    Files.createDirectories(mm.pathOf(m).getParent());
    Files.write(mm.pathOf(m), payload);

    assertThat(mm.isInstalled(m)).isFalse();
    assertThat(mm.needsVerification(m)).isTrue();
    mm.verify(m, (d, t) -> {});
    assertThat(mm.isInstalled(m)).isTrue();

    mm.remove(m);
    assertThat(mm.isInstalled(m)).isFalse();
    assertThat(Files.exists(mm.pathOf(m))).isFalse();
  }

  @Test
  void theRealDownloaderRefusesPlainHttp() {
    assertThatThrownBy(
            () -> new HttpDownloader("VoxNote-test").open(URI.create("http://example.org/x"), 0))
        .isInstanceOf(ModelException.class)
        .hasMessageContaining("HTTPS");
  }

  /** The JDK client without the HTTPS check, for the local server. */
  private static final class TestDownloader implements Downloader {
    private final java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();

    @Override
    public Response open(URI url, long fromByte) throws IOException {
      var request = java.net.http.HttpRequest.newBuilder(url).GET();
      if (fromByte > 0) {
        request.header("Range", "bytes=" + fromByte + "-");
      }
      try {
        var r =
            client.send(request.build(), java.net.http.HttpResponse.BodyHandlers.ofInputStream());
        return new Response(r.statusCode(), -1, r.body());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IOException(e);
      }
    }
  }
}
