package dev.voxnote.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.engine.AsrClient;
import dev.voxnote.model.engine.EngineLocator;
import dev.voxnote.model.engine.EngineSupervisor;
import dev.voxnote.model.engine.OsEngineProcess;
import dev.voxnote.model.service.AsrSettings;
import dev.voxnote.model.service.ModelService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Measures WER on tools/fixtures with the real engine and writes {@code build/reports/wer.md}.
 * Opt-in: run {@code tools/fixtures/fetch.py} first, then pass {@code -Dvoxnote.it.fixtures=true}.
 */
class FixturesWerIT {

  private static final Path CACHE = Path.of("../tools/fixtures/cache");

  @Test
  void measuresWordErrorRate() throws Exception {
    assumeTrue(Boolean.getBoolean("voxnote.it.fixtures"), "set voxnote.it.fixtures=true to run");
    List<Path> wavs;
    try (Stream<Path> files = Files.list(CACHE)) {
      wavs = files.filter(p -> p.toString().endsWith(".wav")).sorted().toList();
    }
    assumeTrue(!wavs.isEmpty(), "run tools/fixtures/fetch.py first");

    AsrSettings settings = ModelService.installed(AppPaths.detect());
    StringBuilder report = new StringBuilder();
    report.append("# WER · ").append(settings.modelId()).append(" · CPU\n\n");
    report.append(
        "| Fixture | Palabras | Sust. | Borr. | Ins. | WER |\n|---|---|---|---|---|---|\n");
    Wer.Result total = new Wer.Result(0, 0, 0, 0);
    try (EngineSupervisor sup =
        EngineSupervisor.withDefaults(
            "voxnote-asr",
            OsEngineProcess.launcher(EngineLocator.find("voxnote-asr").orElseThrow()),
            s -> {})) {
      AsrClient asr = new AsrClient(sup);
      asr.load(settings.model(), settings.devices(), settings.threads());
      for (Path wav : wavs) {
        List<String> texts = new ArrayList<>();
        AsrClient.Result result =
            asr.transcribe(
                    wav,
                    new AsrClient.Options("es", false, null, settings.beamSize()),
                    new AsrClient.Listener() {
                      @Override
                      public void onProgress(double ratio) {}

                      @Override
                      public void onSegment(int idx, long startMs, long endMs, String text) {
                        texts.add(text);
                      }
                    })
                .result()
                .get();
        assertThat(result.canceled()).isFalse();
        String id = wav.getFileName().toString().replace(".wav", "");
        String reference = Files.readString(CACHE.resolve(id + ".txt"));
        Wer.Result r = Wer.compute(reference, String.join(" ", texts));
        total = total.plus(r);
        report.append(row(id, r));
        System.out.printf("%s  WER %.1f%%%n  %s%n", id, r.rate() * 100, String.join(" ", texts));
      }
    }
    report.append(row("**Total**", total));
    Path out = Path.of("build/reports/wer.md");
    Files.createDirectories(out.getParent());
    Files.writeString(out, report);
    System.out.print(report);
    // Sanity only: the ≤ 15% goal is for the "Balanceada" model on the GPU (ROADMAP §11.3).
    assertThat(total.rate()).isLessThan(0.5);
  }

  private static String row(String id, Wer.Result r) {
    return String.format(
        Locale.ROOT,
        "| %s | %d | %d | %d | %d | %.1f%% |%n",
        id,
        r.referenceWords(),
        r.substitutions(),
        r.deletions(),
        r.insertions(),
        r.rate() * 100);
  }
}
