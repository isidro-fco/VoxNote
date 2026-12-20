package dev.voxnote.model.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.domain.ModelInfo;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Opt-in: downloads the smallest catalog model (Silero VAD, ~0.9 MB) from its real URL, pausing
 * halfway and resuming with a Range request. {@code -Dvoxnote.it.download=true}.
 */
class ModelDownloadIT {

  @TempDir Path dir;

  @Test
  void downloadsTheVadFromTheCatalogWithAResume() throws Exception {
    assumeTrue(Boolean.getBoolean("voxnote.it.download"), "set voxnote.it.download=true to run");
    ModelCatalog catalog = ModelCatalog.bundled();
    ModelInfo vad = catalog.vad().orElseThrow();
    ModelManager mm =
        new ModelManager(new AppPaths(dir), catalog, new HttpDownloader("VoxNote-test"));

    AtomicLong seen = new AtomicLong();
    assertThat(mm.download(vad, (d, t) -> seen.set(d), () -> seen.get() > vad.sizeBytes() / 2))
        .isEqualTo(ModelManager.Outcome.PAUSED);
    long partial = mm.partialBytes(vad);
    assertThat(partial).isBetween(1L, vad.sizeBytes() - 1);

    assertThat(mm.download(vad, (d, t) -> {}, () -> false))
        .isEqualTo(ModelManager.Outcome.INSTALLED);
    assertThat(mm.isInstalled(vad)).isTrue();
    System.out.printf(
        "Downloaded %s: paused at %d of %d bytes, resumed, SHA-256 ok%n",
        vad.id(), partial, vad.sizeBytes());
  }
}
