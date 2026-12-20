package dev.voxnote.model.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.voxnote.model.AppPaths;
import dev.voxnote.model.catalog.Downloader;
import dev.voxnote.model.catalog.ModelCatalog;
import dev.voxnote.model.catalog.ModelManager;
import dev.voxnote.model.domain.ComputeDevice;
import dev.voxnote.model.domain.Device;
import dev.voxnote.model.domain.DeviceMode;
import dev.voxnote.model.domain.ModelInfo;
import dev.voxnote.model.domain.ModelKind;
import dev.voxnote.model.domain.PrecisionTier;
import dev.voxnote.model.repository.MemorySettingRepository;
import dev.voxnote.model.state.FxDispatcher;
import dev.voxnote.model.state.ModelsState;
import dev.voxnote.model.state.ModelsState.Phase;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs synchronously: downloads and probes execute on the calling thread. */
class ModelServiceTest {

  @TempDir Path dir;
  private final Map<String, byte[]> files = new HashMap<>();
  private final List<ModelInfo> models = new ArrayList<>();
  private final List<String> toasts = new ArrayList<>();
  private final MemorySettingRepository settings = new MemorySettingRepository();
  private final ModelsState state = new ModelsState(FxDispatcher.direct());

  /** Called after each block the fake server sends; lets a test pause mid-download. */
  private Runnable afterBlock = () -> {};

  private ModelManager manager;
  private Supplier<List<ComputeDevice>> probe = List::of;

  @BeforeEach
  void catalog() throws Exception {
    add("w-fast", ModelKind.ASR, PrecisionTier.FAST, 40_000, false);
    add("w-balanced", ModelKind.ASR, PrecisionTier.BALANCED, 90_000, true);
    add("w-max", ModelKind.ASR, PrecisionTier.MAX, 120_000, false);
    add("vad", ModelKind.VAD, null, 5_000, true);
    Downloader fake =
        (url, from) -> {
          byte[] all = files.get(url.getPath().substring(1));
          InputStream body =
              new FilterInputStream(new ByteArrayInputStream(all, (int) from, all.length)) {
                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                  int n = super.read(b, off, Math.min(len, 8_192));
                  afterBlock.run();
                  return n;
                }
              };
          return new Downloader.Response(from > 0 ? 206 : 200, all.length - from, body);
        };
    manager = new ModelManager(new AppPaths(dir), new ModelCatalog(1, models), fake);
  }

  private void add(String id, ModelKind kind, PrecisionTier tier, int size, boolean recommended)
      throws Exception {
    byte[] bytes = new byte[size];
    for (int i = 0; i < size; i++) {
      bytes[i] = (byte) (i * 31 + id.hashCode());
    }
    files.put(id + ".bin", bytes);
    String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    models.add(
        new ModelInfo(
            id,
            kind,
            tier,
            "Modelo " + id,
            id + ".bin",
            URI.create("https://models.test/" + id + ".bin"),
            sha,
            size,
            10,
            "MIT",
            URI.create("https://models.test/license"),
            List.of(Device.CPU, Device.VULKAN),
            recommended));
  }

  private ModelService service() {
    return new ModelService(
        manager, settings, state, () -> probe.get(), Runnable::run, Runnable::run, toasts::add);
  }

  private ModelInfo model(String id) {
    return manager.catalog().byId(id).orElseThrow();
  }

  @Test
  void withNothingInstalledTheRecommendedLevelIsShownAndTranscribingExplainsWhatToDo() {
    ModelService s = service();
    s.refresh();

    assertThat(s.tier()).isEqualTo(PrecisionTier.BALANCED);
    assertThat(state.entries().get("w-balanced").phase()).isEqualTo(Phase.NOT_INSTALLED);
    assertThatThrownBy(s::asrSettings)
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Configuración");
    assertThat(s.downloadPlan(PrecisionTier.BALANCED))
        .extracting(ModelInfo::id)
        .containsExactly("vad", "w-balanced");
  }

  @Test
  void downloadingALevelBringsTheVadAndBecomesTheLevelInUse() {
    ModelService s = service();
    s.download(PrecisionTier.FAST);

    assertThat(state.entries().get("w-fast").phase()).isEqualTo(Phase.INSTALLED);
    assertThat(state.entries().get("vad").phase()).isEqualTo(Phase.INSTALLED);
    assertThat(toasts).containsExactly("Modelo w-fast quedó instalado.");
    assertThat(s.tier()).isEqualTo(PrecisionTier.FAST);
    assertThat(state.tierProperty().get()).isEqualTo(PrecisionTier.FAST);

    AsrSettings a = s.asrSettings();
    assertThat(a.modelId()).isEqualTo("w-fast");
    assertThat(a.model()).isEqualTo(manager.pathOf(model("w-fast")));
    assertThat(a.vadModel()).isEqualTo(manager.pathOf(model("vad")));
    assertThat(a.devices()).containsExactly(Device.VULKAN, Device.CPU);
    assertThat(a.threads()).isZero();
    assertThat(s.downloadPlan(PrecisionTier.BALANCED))
        .extracting(ModelInfo::id)
        .containsExactly("w-balanced");
  }

  @Test
  void aMissingPreferredLevelFallsBackToAnInstalledOne() {
    ModelService s = service();
    s.download(PrecisionTier.MAX);
    s.download(PrecisionTier.FAST);
    s.selectTier(PrecisionTier.MAX);
    assertThat(s.asrSettings().modelId()).isEqualTo("w-max");

    assertThatThrownBy(() -> s.selectTier(PrecisionTier.BALANCED))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("Balanceada");
    try {
      s.remove(PrecisionTier.MAX);
    } catch (IOException e) {
      throw new AssertionError(e);
    }
    assertThat(s.tier()).isEqualTo(PrecisionTier.FAST); // best installed
    assertThat(s.asrSettings().modelId()).isEqualTo("w-fast");
  }

  @Test
  void pauseKeepsTheProgressAndAResumeFinishesTheDownload() {
    ModelService s = service();
    s.download(PrecisionTier.FAST); // vad + fast, so the next level only needs its model
    afterBlock =
        () -> {
          if (manager.partialBytes(model("w-balanced")) > 20_000) {
            s.pause(PrecisionTier.BALANCED);
          }
        };
    s.download(PrecisionTier.BALANCED);

    ModelsState.Entry paused = state.entries().get("w-balanced");
    assertThat(paused.phase()).isEqualTo(Phase.PAUSED);
    assertThat(paused.progress()).isBetween(0.2, 0.99);

    afterBlock = () -> {};
    s.download(PrecisionTier.BALANCED);
    assertThat(state.entries().get("w-balanced").phase()).isEqualTo(Phase.INSTALLED);
    assertThat(s.tier()).as("the first installed level stays in use").isEqualTo(PrecisionTier.FAST);
  }

  @Test
  void cancelDeletesWhatWasDownloaded() {
    ModelService s = service();
    afterBlock =
        () -> {
          if (manager.partialBytes(model("w-max")) > 30_000) {
            s.cancel(PrecisionTier.MAX);
          }
        };
    s.download(PrecisionTier.MAX);

    assertThat(manager.partialBytes(model("w-max"))).isZero();
    assertThat(state.entries().get("w-max").phase()).isEqualTo(Phase.NOT_INSTALLED);
  }

  @Test
  void aModelCopiedByHandIsVerifiedOnRefresh() throws Exception {
    Path target = manager.pathOf(model("w-balanced"));
    Files.createDirectories(target.getParent());
    Files.write(target, files.get("w-balanced.bin"));

    ModelService s = service();
    s.refresh();

    assertThat(state.entries().get("w-balanced").phase()).isEqualTo(Phase.INSTALLED);
    assertThat(s.tier()).isEqualTo(PrecisionTier.BALANCED);
  }

  @Test
  void devicePreferenceAndThreadsArePersisted() {
    ModelService s = service();
    s.download(PrecisionTier.FAST);
    s.setDeviceMode(DeviceMode.CPU);
    s.setThreads(3);

    ModelService again = service();
    assertThat(again.deviceMode()).isEqualTo(DeviceMode.CPU);
    assertThat(again.threads()).isEqualTo(3);
    assertThat(again.asrSettings().devices()).containsExactly(Device.CPU);
    assertThat(again.asrSettings().threads()).isEqualTo(3);
    assertThat(state.threadsProperty().get()).isEqualTo(3);

    again.setThreads(0);
    assertThat(again.threads()).isZero();
  }

  @Test
  void probePublishesDevicesOrExplainsTheFailure() {
    ModelService s = service();
    probe = () -> List.of(new ComputeDevice(Device.CPU, "CPU de prueba", null, null));
    s.probeDevices();
    assertThat(state.devices()).extracting(ComputeDevice::name).containsExactly("CPU de prueba");
    assertThat(state.devicesMessageProperty().get()).isEmpty();

    probe =
        () -> {
          throw new IllegalStateException("No se encontró el motor voxnote-asr");
        };
    s.probeDevices();
    assertThat(state.devices()).isEmpty();
    assertThat(state.devicesMessageProperty().get()).contains("No se encontró el motor");
    assertThat(state.probingProperty().get()).isFalse();
  }

  @Test
  void installFromFileUsesTheHash() throws Exception {
    Path usb = dir.resolve("descargado.bin");
    Files.write(usb, files.get("w-max.bin"));
    ModelService s = service();

    assertThat(s.installFromFile(usb).get().id()).isEqualTo("w-max");
    assertThat(state.entries().get("w-max").phase()).isEqualTo(Phase.INSTALLED);
    assertThat(s.tier()).isEqualTo(PrecisionTier.MAX);
  }
}
